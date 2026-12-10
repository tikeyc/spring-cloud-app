package com.tikeyc.product.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.tikeyc.product.domain.dto.BrandPriceStatsBucket;
import com.tikeyc.product.domain.dto.CategoryBucket;
import com.tikeyc.product.domain.dto.ItemSearchResult;
import com.tikeyc.product.domain.entity.ItemEntity;

import java.io.IOException;
import java.util.List;

/**
* @author tikeyc
* @description 针对表【item(商品表)】的数据库操作Service
* @createDate 2026-12-08 20:51:47
*/
public interface ItemService extends IService<ItemEntity> {
    String esVersion() throws IOException;

    /**
     * 按 id 查询商品：先查 Redis 缓存，未命中时用互斥锁重建，同时兼容空值缓存防穿透
     *
     * @param itemId 商品 id
     * @return 商品实体，不存在时返回 null
     */
    ItemEntity getItemById(Long itemId);

    /**
     * 根据 item 表结构创建 ES 索引库（含 mapping），索引已存在时不重复创建
     *
     * @return true-本次新建，false-索引已存在
     */
    boolean createItemIndex() throws IOException;

    /**
     * 按 id 查询商品，并为其在 ES 索引库中创建（或覆盖）文档
     *
     * @param itemId 商品 id
     * @return ES 文档 id
     */
    String createItemDocument(Long itemId) throws IOException;

    /**
     * 把 item 表中所有 status=1（正常在售）的商品全部写入 ES 索引库，文档 _id 仍使用商品 id
     *
     * @return 本次写入的文档数量
     */
    int importActiveItemDocuments() throws IOException;

    /**
     * match_all：查询索引下的所有文档，对应 DSL {"query":{"match_all":{}}}
     *
     * @param from 起始偏移量，从 0 开始
     * @param size 返回条数，未指定（<=0）时默认 10
     */
    ItemSearchResult searchAll(int from, int size) throws IOException;

    /**
     * match：对单个字段做分词检索（name 字段使用 ik_smart 分词器）
     */
    ItemSearchResult searchByMatch(String name, int from, int size) throws IOException;

    /**
     * multi_match：同一个关键字在多个字段上做分词检索，任一字段命中即可
     *
     * @param fields 参与检索的字段，如 name、brand
     */
    ItemSearchResult searchByMultiMatch(String keyword, List<String> fields, int from, int size) throws IOException;

    /**
     * term：不分词的精确查询，适合 keyword 字段（brand、category）与数值字段（sold、status）
     */
    ItemSearchResult searchByTerm(String field, Object value, int from, int size) throws IOException;

    /**
     * range：范围查询（gte/lte 至少给一个），可按 sortField 排序并用 from/size 分页
     */
    ItemSearchResult searchByRange(String field, Number gte, Number lte, String sortField,
                                   boolean desc, int from, int size) throws IOException;

    /**
     * ids：按文档 _id（即商品 id）批量精确查询
     */
    ItemSearchResult searchByIds(List<Long> ids) throws IOException;

    /**
     * bool：must + filter 的复合查询，等价于 name 分词命中 且 brand 相等 且 价格落在区间内
     *
     * @param name     商品名称关键字，可为空
     * @param brand    品牌，可为空
     * @param minPrice 价格下限（分），可为空
     * @param maxPrice 价格上限（分），可为空
     */
    ItemSearchResult searchByBool(String name, String brand, Integer minPrice, Integer maxPrice,
                                  int from, int size) throws IOException;

    /**
     * match + highlight：命中内容用标签包裹后返回，如 &lt;em&gt;小米&lt;/em&gt;手机
     */
    ItemSearchResult searchWithHighlight(String name, String field, String preTag, String postTag,
                                         int from, int size) throws IOException;

    /**
     * terms 聚合：按 category 分桶统计商品数，对应 DSL
     * {"size":0,"aggs":{"cateAgg":{"terms":{"field":"category","size":20}}}}
     *
     * @param size 返回的桶数，未指定（&lt;=0）时默认 20
     */
    List<CategoryBucket> aggregateByCategory(int size) throws IOException;

    /**
     * 嵌套聚合：先按 brand 分桶，再在每个桶内对 price 做 stats（count/min/max/avg/sum），对应 DSL
     * {"size":0,"aggs":{"cateAgg":{"terms":{"field":"brand","size":20},
     * "aggs":{"price_stats":{"stats":{"field":"price"}}}}}}
     *
     * @param size 返回的桶数，未指定（&lt;=0）时默认 20
     */
    List<BrandPriceStatsBucket> aggregateBrandPriceStats(int size) throws IOException;
}
