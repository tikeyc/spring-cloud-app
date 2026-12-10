package com.tikeyc.product.service.impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.aggregations.StatsAggregate;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.IndexResponse;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import co.elastic.clients.json.JsonData;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tikeyc.common.utils.CacheClient;
import com.tikeyc.product.domain.dto.BrandPriceStatsBucket;
import com.tikeyc.product.domain.dto.CategoryBucket;
import com.tikeyc.product.domain.dto.ItemSearchResult;
import com.tikeyc.product.domain.entity.ItemEntity;
import com.tikeyc.product.exception.CustomException;
import com.tikeyc.product.mapper.ItemMapper;
import com.tikeyc.product.service.ItemService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.Serializable;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
* @author tikeyc
* @description 针对表【item(商品表)】的数据库操作Service实现
* @createDate 2026-12-08 20:51:47
*/
@Slf4j
@Service
public class ItemServiceImpl extends ServiceImpl<ItemMapper, ItemEntity>
    implements ItemService{

    /** ES 索引库名称，对应 MySQL 中的 item 商品表 */
    public static final String ITEM_INDEX = "items";

    /** 商品状态：1-正常（在售），2-下架，3-删除 */
    private static final int STATUS_ON_SALE = 1;

    /** bulk 单批写入的文档数，避免一次性把全表数据读进内存与单次请求体过大 */
    private static final int BULK_BATCH_SIZE = 500;

    /** 单次查询的 from + size 上限，与 index.max_result_window 的默认值一致 */
    private static final int MAX_RESULT_WINDOW = 10000;

    /** 未指定 size 时的默认返回条数，与 ES 默认值保持一致 */
    private static final int DEFAULT_PAGE_SIZE = 10;

    /** terms 聚合未指定桶数时的默认值 */
    private static final int DEFAULT_AGG_SIZE = 20;

    /** 单次 terms 聚合最多返回的桶数，避免一次拉取过多分组 */
    private static final int MAX_AGG_SIZE = 1000;

    /** 商品缓存 key 前缀，完整 key 为 cache:item:{id} */
    private static final String ITEM_CACHE_KEY_PREFIX = "cache:item:";

    /** 商品缓存物理过期时间（分钟） */
    private static final long ITEM_CACHE_TTL_MINUTES = 30L;

    @Resource
    private ElasticsearchClient elasticsearchClient;
    @Resource
    private CacheClient cacheClient;
    @Override
    public String esVersion() throws IOException {
        return elasticsearchClient.info().version().number();
    }

    @Override
    public boolean createItemIndex() throws IOException {
        // 索引已存在时直接返回，避免 resource_already_exists_exception
        if (elasticsearchClient.indices().exists(e -> e.index(ITEM_INDEX)).value()) {
            return false;
        }
        elasticsearchClient.indices().create(c -> c
                .index(ITEM_INDEX)
                // 单机环境一个分片零副本，否则副本无法分配导致索引状态一直为 yellow
                .settings(s -> s.numberOfShards("1").numberOfReplicas("0"))
                .mappings(m -> m
                        // 商品 id：精确匹配与范围查询
                        .properties("id", p -> p.long_(v -> v))
                        // 商品名称：分词全文检索，同时保留 keyword 子字段用于排序/精确匹配
                        .properties("name", p -> p.text(t -> t
                                .analyzer("ik_smart")
                                .fields("keyword", f -> f.keyword(k -> k.ignoreAbove(256)))))
                        // 价格（分）、库存、销量、评论数
                        .properties("price", p -> p.integer(v -> v))
                        .properties("stock", p -> p.long_(v -> v))
                        .properties("sold", p -> p.integer(v -> v))
                        .properties("commentCount", p -> p.integer(v -> v))
                        // 图片地址较长且不需要分词
                        .properties("image", p -> p.keyword(k -> k.ignoreAbove(512)))
                        // 类目、品牌：聚合与精确过滤用 keyword
                        .properties("category", p -> p.keyword(k -> k))
                        .properties("brand", p -> p.keyword(k -> k))
                        // 规格：可能包含中文描述，按全文检索处理
                        .properties("spec", p -> p.text(t -> t))
                        // 是否广告位、商品状态：tinyint 对应 integer
                        .properties("isad", p -> p.integer(v -> v))
                        .properties("status", p -> p.integer(v -> v))
                        // 时间字段：默认支持 ISO 日期与 epoch_millis（Jackson 序列化 Date 为时间戳）
                        .properties("createTime", p -> p.date(d -> d))
                        .properties("updateTime", p -> p.date(d -> d))
                        // 创建人、修改人
                        .properties("creater", p -> p.long_(v -> v))
                        .properties("updater", p -> p.long_(v -> v))
                ));
        return true;
    }

    @Override
    public String createItemDocument(Long itemId) throws IOException {
        ItemEntity item = getById(itemId);
        if (item == null) {
            throw new CustomException("商品不存在: " + itemId);
        }
        // 用商品 id 作为文档 _id，后续按 id 查询/更新/删除文档更方便；refresh 让文档立即可被搜索到
        IndexResponse response = elasticsearchClient.index(i -> i
                .index(ITEM_INDEX)
                .id(String.valueOf(item.getId()))
                .document(item)
                .refresh(Refresh.WaitFor));
        return response.id();
    }

    @Override
    public int importActiveItemDocuments() throws IOException {
        int total = 0;
        // 按主键游标分页：比 from/size 深分页更稳定，也不会把全表数据一次读进内存
        long lastId = 0L;
        while (true) {
            List<ItemEntity> items = lambdaQuery()
                    .eq(ItemEntity::getStatus, STATUS_ON_SALE)
                    .gt(ItemEntity::getId, lastId)
                    .orderByAsc(ItemEntity::getId)
                    .last("limit " + BULK_BATCH_SIZE)
                    .list();
            if (items.isEmpty()) {
                break;
            }
            bulkIndex(items);
            lastId = items.get(items.size() - 1).getId();
            total += items.size();
        }
        return total;
    }

    /**
     * 把一批商品用 bulk 写入 ES，_id 使用商品 id，已存在的文档会被覆盖（天然幂等，可重复导入）
     */
    private void bulkIndex(List<ItemEntity> items) throws IOException {
        List<BulkOperation> operations = items.stream()
                .map(item -> BulkOperation.of(b -> b.index(i -> i
                        .index(ITEM_INDEX)
                        .id(String.valueOf(item.getId()))
                        .document(item))))
                .toList();
        BulkResponse response = elasticsearchClient.bulk(b -> b
                .operations(operations));
                // 每批写完即刷新，导入过程中也能搜到数据
//                .refresh(Refresh.WaitFor))
        // bulk 接口即使部分文档失败也返回 200，必须显式检查 errors 标记
        if (response.errors()) {
            String reason = response.items().stream()
                    .filter(i -> i.error() != null)
                    .map(i -> i.id() + " -> " + i.error().reason())
                    .findFirst()
                    .orElse("未知错误");
            throw new CustomException("ES 批量写入失败: " + reason);
        }
    }

    @Override
    public ItemEntity getItemById(Long itemId) {
        return cacheClient.queryWithMutex(
                ITEM_CACHE_KEY_PREFIX, itemId, ItemEntity.class,
                super::getById, ITEM_CACHE_TTL_MINUTES, TimeUnit.MINUTES);
    }

    @Override
    public boolean updateById(ItemEntity entity) {
        boolean updated = super.updateById(entity);
        if (updated) {
            evictItemCache(entity.getId());
        }
        return updated;
    }

    @Override
    public boolean removeById(Serializable id) {
        boolean removed = super.removeById(id);
        if (removed) {
            evictItemCache(id);
        }
        return removed;
    }

    private void evictItemCache(Object id) {
        if (id == null) {
            return;
        }
        try {
            cacheClient.delete(ITEM_CACHE_KEY_PREFIX + id);
        } catch (Exception e) {
            // 缓存删除失败不影响已经提交的数据库操作，留有 TTL 兜底
            log.warn("删除商品缓存失败: id={}", id, e);
        }
    }

    // ---------------------------------- 各类 Query DSL 的 Java 实现 ----------------------------------

    /**
     * match_all：查询索引下所有文档，对应 DSL {"query":{"match_all":{}}}，
     * 不传 size 时 ES 只返回 10 条，不传 from 时从第 0 条开始
     */
    @Override
    public ItemSearchResult searchAll(int from, int size) throws IOException {
        return search(r -> r
                .query(q -> q.matchAll(m -> m))
                .from(normalizeFrom(from))
                .size(normalizeSize(size)));
    }

    /**
     * match：对单个字段分词匹配。name 使用 ik_smart 分词器，
     * “智能手机”会被拆成“智能”“手机”去倒排索引里查，等价于 DSL 中的 match 查询
     */
    @Override
    public ItemSearchResult searchByMatch(String name, int from, int size) throws IOException {
        if (name == null || name.isBlank()) {
            throw new CustomException("match 查询的关键字不能为空");
        }
        return search(r -> r
                .query(q -> q.match(m -> m.field("name").query(name)))
                .from(normalizeFrom(from))
                .size(normalizeSize(size)));
    }

    /**
     * multi_match：同一个关键字在多个字段上检索，任一字段命中即召回，
     * 命中字段越多、字段越短，_score 越高
     */
    @Override
    public ItemSearchResult searchByMultiMatch(String keyword, List<String> fields, int from, int size)
            throws IOException {
        if (keyword == null || keyword.isBlank() || fields == null || fields.isEmpty()) {
            throw new CustomException("multi_match 查询的关键字与字段列表不能为空");
        }
        return search(r -> r
                .query(q -> q.multiMatch(m -> m.query(keyword).fields(fields)))
                .from(normalizeFrom(from))
                .size(normalizeSize(size)));
    }

    /**
     * term：不对查询词分词，直接拿原值去倒排索引里精确匹配，
     * 只适合 keyword（brand、category）与数值/布尔字段（sold、status）；用在 text 字段上通常查不到
     */
    @Override
    public ItemSearchResult searchByTerm(String field, Object value, int from, int size) throws IOException {
        if (field == null || field.isBlank() || value == null) {
            throw new CustomException("term 查询的字段与值不能为空");
        }
        FieldValue fieldValue = toFieldValue(value);
        return search(r -> r
                .query(q -> q.term(t -> t.field(field).value(fieldValue)))
                .from(normalizeFrom(from))
                .size(normalizeSize(size)));
    }

    /**
     * range：范围查询，gte/lte 至少给一个；指定 sortField 时按该字段排序（此时 _score 为 null），
     * from/size 控制分页。from + size 不能超过 10000，深翻页要用 search_after
     */
    @Override
    public ItemSearchResult searchByRange(String field, Number gte, Number lte, String sortField,
                                          boolean desc, int from, int size) throws IOException {
        if (field == null || field.isBlank()) {
            throw new CustomException("range 查询的字段不能为空");
        }
        if (gte == null && lte == null) {
            throw new CustomException("range 查询至少需要 gte 或 lte 其中一个边界值");
        }
        return search(r -> {
            // 8.15 的 RangeQuery 是 tagged union，需要明确选 untyped/number/date 中的一个分支；
            // 这里用 untyped + JsonData，既能查 price 这类数值字段，也能查 updateTime 这类日期字段
            r.query(q -> q.range(rg -> rg.untyped(u -> {
                u.field(field);
                if (gte != null) {
                    u.gte(toJsonData(gte));
                }
                if (lte != null) {
                    u.lte(toJsonData(lte));
                }
                return u;
            })))
                    .from(normalizeFrom(from))
                    .size(normalizeSize(size));
            // 不排序时按 _score 倒序；按字段排序后不再计算相关性打分，命中速度更快
            if (sortField != null && !sortField.isBlank()) {
                r.sort(s -> s.field(f -> f
                        .field(sortField)
                        .order(desc ? SortOrder.Desc : SortOrder.Asc)));
            }
        });
    }

    /**
     * ids：按文档 _id 批量精确查询。写入时 _id 用的就是商品 id，所以这里直接传商品 id 列表；
     * 默认 size=10，必须显式把 size 调到 id 个数，否则多出的 id 不会返回
     */
    @Override
    public ItemSearchResult searchByIds(List<Long> ids) throws IOException {
        if (ids == null || ids.isEmpty()) {
            throw new CustomException("ids 查询的 id 列表不能为空");
        }
        List<String> documentIds = ids.stream().map(String::valueOf).toList();
        return search(r -> r
                .query(q -> q.ids(i -> i.values(documentIds)))
                .size(documentIds.size()));
    }

    /**
     * bool：must（参与算分，条件间是 AND）、should（命中加分）、must_not（排除）、
     * filter（只过滤不算分，且结果可被 ES 缓存）。
     * 等价于 DSL：name 分词命中 + brand=华为 + 900 &lt;= price &lt;= 10000
     */
    @Override
    public ItemSearchResult searchByBool(String name, String brand, Integer minPrice, Integer maxPrice,
                                         int from, int size) throws IOException {
        return search(r -> r
                .query(q -> q.bool(b -> {
                    if (name != null && !name.isBlank()) {
                        b.must(m -> m.match(t -> t.field("name").query(name)));
                    }
                    if (brand != null && !brand.isBlank()) {
                        b.filter(f -> f.term(t -> t.field("brand").value(FieldValue.of(brand))));
                    }
                    if (minPrice != null || maxPrice != null) {
                        b.filter(f -> f.range(rg -> rg.untyped(u -> {
                            u.field("price");
                            if (minPrice != null) {
                                u.gte(toJsonData(minPrice));
                            }
                            if (maxPrice != null) {
                                u.lte(toJsonData(maxPrice));
                            }
                            return u;
                        })));
                    }
                    // should（命中加分，不命中也能返回）与 must_not（排除条件）需要时按下面写法补充：
                    // b.should(s -> s.match(m -> m.field("spec").query("5G")));
                    // b.mustNot(mn -> mn.term(t -> t.field("status").value(FieldValue.of(3))));
                    return b;
                }))
                .from(normalizeFrom(from))
                .size(normalizeSize(size)));
    }

    /**
     * match + highlight：返回结果里额外给出带高亮标签的片段，
     * 高亮字段必须是 text 类型（brand/category 为 keyword，无法高亮分词片段）
     */
    @Override
    public ItemSearchResult searchWithHighlight(String name, String field, String preTag, String postTag,
                                                int from, int size) throws IOException {
        if (name == null || name.isBlank()) {
            throw new CustomException("高亮查询的关键字不能为空");
        }
        String highlightField = (field == null || field.isBlank()) ? "name" : field;
        String pre = (preTag == null || preTag.isBlank()) ? "<em>" : preTag;
        String post = (postTag == null || postTag.isBlank()) ? "</em>" : postTag;
        return search(r -> r
                .query(q -> q.match(m -> m.field(highlightField).query(name)))
                .highlight(h -> h.fields(highlightField, f -> f
                        .preTags(pre)
                        .postTags(post)))
                .from(normalizeFrom(from))
                .size(normalizeSize(size)));
    }

    /**
     * terms 聚合：按 category 分桶统计文档数，等价于 DSL
     * {"size":0,"aggs":{"cateAgg":{"terms":{"field":"category","size":20}}}}
     * 聚合字段必须是 keyword 或开启 fielddata 的类型，text 字段直接聚合会报 fielddata 错误
     */
    @Override
    public List<CategoryBucket> aggregateByCategory(int size) throws IOException {
        SearchResponse<ItemEntity> response = elasticsearchClient.search(s -> s
                        .index(ITEM_INDEX)
                        // 只要聚合结果，不返回任何文档
                        .size(0)
                        .query(q -> q.matchAll(m -> m))
                        .aggregations("cateAgg", a -> a.terms(t -> t
                                .field("category")
                                .size(normalizeAggSize(size)))),
                ItemEntity.class);
        // 按聚合名取结果，terms 聚合在 Java 客户端中对应 sterms（string terms）
        return response.aggregations()
                .get("cateAgg")
                .sterms()
                .buckets()
                .array()
                .stream()
                .map(bucket -> new CategoryBucket(bucket.key().stringValue(), bucket.docCount()))
                .toList();
    }

    /**
     * 嵌套聚合：先按 brand 分桶，再在每个桶内对 price 做 stats，等价于 DSL
     * {"size":0,"aggs":{"cateAgg":{"terms":{"field":"brand","size":20},
     * "aggs":{"price_stats":{"stats":{"field":"price"}}}}}}
     * 子聚合的结果要从每个桶自己的 aggregations 里取，而不是响应顶层的 aggregations
     */
    @Override
    public List<BrandPriceStatsBucket> aggregateBrandPriceStats(int size) throws IOException {
        SearchResponse<ItemEntity> response = elasticsearchClient.search(s -> s
                        .index(ITEM_INDEX)
                        .size(0)
                        .query(q -> q.matchAll(m -> m))
                        .aggregations("cateAgg", a -> a
                                .terms(t -> t
                                        .field("brand")
                                        .size(normalizeAggSize(size)))
                                // 子聚合挂在 terms 聚合下：每个品牌桶内部再统计 price
                                .aggregations("price_stats", sa -> sa.stats(st -> st.field("price")))),
                ItemEntity.class);
        return response.aggregations()
                .get("cateAgg")
                .sterms()
                .buckets()
                .array()
                .stream()
                .map(bucket -> {
                    StatsAggregate stats = bucket.aggregations().get("price_stats").stats();
                    BrandPriceStatsBucket.PriceStats priceStats = new BrandPriceStatsBucket.PriceStats();
                    priceStats.setCount(stats.count());
                    priceStats.setMin(stats.min());
                    priceStats.setMax(stats.max());
                    priceStats.setAvg(stats.avg());
                    priceStats.setSum(stats.sum());

                    BrandPriceStatsBucket result = new BrandPriceStatsBucket();
                    result.setBrand(bucket.key().stringValue());
                    result.setCount(bucket.docCount());
                    result.setPriceStats(priceStats);
                    return result;
                })
                .toList();
    }

    /**
     * 统一的搜索执行入口：索引名等公共参数在这里拼，查询条件由调用方通过 consumer 写入，
     * 避免每个方法重复 new SearchRequest.Builder() 与 SearchResponse 的解析逻辑
     */
    private ItemSearchResult search(Consumer<SearchRequest.Builder> customizer) throws IOException {
        SearchRequest.Builder builder = new SearchRequest.Builder().index(ITEM_INDEX);
        customizer.accept(builder);
        SearchResponse<ItemEntity> response = elasticsearchClient.search(builder.build(), ItemEntity.class);
        return toSearchResult(response);
    }

    private ItemSearchResult toSearchResult(SearchResponse<ItemEntity> response) {
        List<ItemSearchResult.Hit> hits = response.hits().hits().stream()
                .map(hit -> {
                    ItemSearchResult.Hit result = new ItemSearchResult.Hit();
                    result.setId(hit.id());
                    result.setScore(hit.score());
                    result.setSource(hit.source());
                    result.setHighlight(hit.highlight());
                    return result;
                })
                .toList();
        // total 默认最多统计到 10000 条，真实命中超过时这里拿到的是 10000
        long total = response.hits().total() == null ? hits.size() : response.hits().total().value();
        return new ItemSearchResult(total, hits);
    }

    private int normalizeFrom(int from) {
        return Math.max(from, 0);
    }

    private int normalizeSize(int size) {
        if (size <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_RESULT_WINDOW);
    }

    private int normalizeAggSize(int size) {
        if (size <= 0) {
            return DEFAULT_AGG_SIZE;
        }
        return Math.min(size, MAX_AGG_SIZE);
    }

    /**
     * 把 Java 值转成 ES 的 FieldValue：整数用 long、小数用 double、布尔用 boolean、其余按字符串，
     * 避免数值字段收到 "0" 这类字符串后被当成文本处理
     */
    private FieldValue toFieldValue(Object value) {
        if (value instanceof Boolean bool) {
            return FieldValue.of(bool);
        }
        if (value instanceof Number number) {
            double decimal = number.doubleValue();
            return decimal == Math.rint(decimal)
                    ? FieldValue.of(number.longValue())
                    : FieldValue.of(decimal);
        }
        return FieldValue.of(String.valueOf(value));
    }

    /**
     * range 的边界值同样区分整数与小数，避免 60000.0 与 60000 在 date/numeric 字段上的解析差异
     */
    private JsonData toJsonData(Number number) {
        double decimal = number.doubleValue();
        return decimal == Math.rint(decimal)
                ? JsonData.of(number.longValue())
                : JsonData.of(decimal);
    }
}




