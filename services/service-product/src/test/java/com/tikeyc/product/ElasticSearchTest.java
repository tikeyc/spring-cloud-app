package com.tikeyc.product;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.tikeyc.product.service.ItemService;
import com.tikeyc.product.service.impl.ItemServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;

@SpringBootTest
public class ElasticSearchTest {

    /** 待写入文档的商品 id */
    private static final Long ITEM_ID = 317578L;

    @Autowired
    private ElasticsearchClient elasticsearchClient;

    @Autowired
    private ItemService itemService;

    @Test
    public void test() {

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
