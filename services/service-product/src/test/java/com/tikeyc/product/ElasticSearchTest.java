package com.tikeyc.product;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.query_dsl.MatchQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.tikeyc.product.domain.dto.ItemSearchResult;
import com.tikeyc.product.domain.es.ESItemEntity;
import com.tikeyc.product.repository.ItemRepository;
import com.tikeyc.product.service.ItemService;
import com.tikeyc.product.service.impl.ItemServiceImpl;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;

import java.io.IOException;
import java.util.List;

@SpringBootTest
public class ElasticSearchTest {

    /** 待写入文档的商品 id */
    private static final Long ITEM_ID = 317578L;

    @Autowired
    private ElasticsearchClient elasticsearchClient;

    @Autowired
    private ItemService itemService;

    @Resource
    private ItemRepository itemRepository;

    @Autowired
    private ElasticsearchOperations operations;

    @Test
    public void testESIndex() {
        var indexOps = operations.indexOps(ESItemEntity.class);
        indexOps.create();
        indexOps.putMapping();
        boolean exists = indexOps.exists();
//        indexOps.delete();
        System.out.println(exists);
    }

    @Test
    public void testEs() throws IOException {
        ItemSearchResult itemSearchResult = itemService.searchAll(0, 10);
        System.out.println(itemSearchResult);

        Query query = MatchQuery.of(m -> m.field("name").query("热风女鞋"))._toQuery();
        NativeQuery nativeQuery = NativeQuery.builder().withQuery(query).build();
        List<ESItemEntity> entities = operations.search(nativeQuery, ESItemEntity.class)
                .stream()
                .map(hit -> hit.getContent())
                .toList();
        System.out.println(entities);
    }

    @Test
    public void test() {
        List<ESItemEntity> entities = itemRepository.getByName("热风女鞋");
        System.out.println(entities);
    }

    /** 1. 根据 item 表结构创建索引库 */
    @Test
    public void testCreateItemIndex() throws IOException {
        boolean created = itemService.createItemIndex();
        System.out.println(created
                ? "索引库创建成功: " + ItemServiceImpl.ITEM_INDEX
                : "索引库已存在，跳过创建: " + ItemServiceImpl.ITEM_INDEX);
    }

    /** 2. 查询 id 为 317578 的商品，为其创建 ES 文档 */
    @Test
    public void testCreateItemDocument() throws IOException {
        String documentId = itemService.createItemDocument(ITEM_ID);
        System.out.println("商品文档创建成功, _id = " + documentId);
    }

    /** 3. 把 item 表中所有 status=1 的商品批量导入 ES（以商品 id 为 _id，可重复执行） */
    @Test
    public void testImportAllItemDocuments() throws IOException {
        int count = itemService.importActiveItemDocuments();
        System.out.println("status=1 的商品已全部导入 ES，共 " + count + " 条");
    }

}
