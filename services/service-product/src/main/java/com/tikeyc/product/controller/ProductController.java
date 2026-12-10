package com.tikeyc.product.controller;

import com.tikeyc.product.bean.ProductEntity;
import com.tikeyc.product.domain.dto.BrandPriceStatsBucket;
import com.tikeyc.product.domain.dto.CategoryBucket;
import com.tikeyc.product.domain.dto.ItemSearchResult;
import com.tikeyc.product.domain.entity.ItemEntity;
import com.tikeyc.product.service.ItemService;
import com.tikeyc.product.service.ProductService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/product")
public class ProductController {

    @Autowired
    private ProductService productService;

    @Autowired
    private ItemService itemService;

    @GetMapping("/getProduct/{productId}")
    public ProductEntity getProduct(@PathVariable Long productId, HttpServletRequest request) {
        String token = request.getHeader("X-TOKEN");
        System.out.println("request: " + request.getRequestURL());
        System.out.println("X-TOKEN: " + token);
        return productService.getProduct(productId);
    }

    @GetMapping("/getItem/{productId}")
    public ItemEntity getItem(@PathVariable Long productId) {
        return itemService.getItemById(productId);
    }

    @GetMapping("/esVersion")
    public String esVersion() throws IOException {
        return itemService.esVersion();
    }

    /** 按代码中的 mapping 创建 items 索引，已存在时返回 false：POST /product/es/index/create */
    @PostMapping("/es/index/create")
    public boolean createItemIndex() throws IOException {
        return itemService.createItemIndex();
    }

    /** 把 item 表中 status=1 的商品全量写入 ES，返回写入条数：POST /product/es/index/import */
    @PostMapping("/es/index/import")
    public int importActiveItemDocuments() throws IOException {
        return itemService.importActiveItemDocuments();
    }

    /** 按 id 写入（或覆盖）单条商品文档：POST /product/es/document/{itemId} */
    @PostMapping("/es/document/{itemId}")
    public String createItemDocument(@PathVariable Long itemId) throws IOException {
        return itemService.createItemDocument(itemId);
    }

    /** match_all：/product/es/search/all?from=0&size=10 */
    @GetMapping("/es/search/all")
    public ItemSearchResult searchAll(@RequestParam(defaultValue = "0") int from,
                                      @RequestParam(defaultValue = "10") int size) throws IOException {
        return itemService.searchAll(from, size);
    }

    /** match：/product/es/search/match?name=手机 */
    @GetMapping("/es/search/match")
    public ItemSearchResult searchByMatch(@RequestParam String name,
                                          @RequestParam(defaultValue = "0") int from,
                                          @RequestParam(defaultValue = "10") int size) throws IOException {
        return itemService.searchByMatch(name, from, size);
    }

    /** multi_match：/product/es/search/multiMatch?keyword=小米&fields=name,brand */
    @GetMapping("/es/search/multiMatch")
    public ItemSearchResult searchByMultiMatch(@RequestParam String keyword,
                                               @RequestParam(defaultValue = "name,brand") List<String> fields,
                                               @RequestParam(defaultValue = "0") int from,
                                               @RequestParam(defaultValue = "10") int size) throws IOException {
        return itemService.searchByMultiMatch(keyword, fields, from, size);
    }

    /** term：/product/es/search/term?field=sold&value=0 （数值、布尔、keyword 字段都适用） */
    @GetMapping("/es/search/term")
    public ItemSearchResult searchByTerm(@RequestParam String field,
                                         @RequestParam String value,
                                         @RequestParam(defaultValue = "0") int from,
                                         @RequestParam(defaultValue = "10") int size) throws IOException {
        return itemService.searchByTerm(field, parseTermValue(value), from, size);
    }

    /** range + sort + 分页：/product/es/search/range?field=price&gte=60000&lte=100000&sort=updateTime&desc=true */
    @GetMapping("/es/search/range")
    public ItemSearchResult searchByRange(@RequestParam(defaultValue = "price") String field,
                                          @RequestParam(required = false) Double gte,
                                          @RequestParam(required = false) Double lte,
                                          @RequestParam(required = false) String sort,
                                          @RequestParam(defaultValue = "true") boolean desc,
                                          @RequestParam(defaultValue = "0") int from,
                                          @RequestParam(defaultValue = "10") int size) throws IOException {
        return itemService.searchByRange(field, gte, lte, sort, desc, from, size);
    }

    /** ids：/product/es/search/ids?ids=577967,584394 */
    @GetMapping("/es/search/ids")
    public ItemSearchResult searchByIds(@RequestParam List<Long> ids) throws IOException {
        return itemService.searchByIds(ids);
    }

    /** bool：/product/es/search/bool?name=智能手机&brand=华为&minPrice=900&maxPrice=10000 */
    @GetMapping("/es/search/bool")
    public ItemSearchResult searchByBool(@RequestParam(required = false) String name,
                                         @RequestParam(required = false) String brand,
                                         @RequestParam(required = false) Integer minPrice,
                                         @RequestParam(required = false) Integer maxPrice,
                                         @RequestParam(defaultValue = "0") int from,
                                         @RequestParam(defaultValue = "10") int size) throws IOException {
        return itemService.searchByBool(name, brand, minPrice, maxPrice, from, size);
    }

    /** highlight：/product/es/search/highlight?name=小米&field=name&preTag=<em>&postTag=</em> */
    @GetMapping("/es/search/highlight")
    public ItemSearchResult searchWithHighlight(@RequestParam String name,
                                                @RequestParam(defaultValue = "name") String field,
                                                @RequestParam(defaultValue = "<em>") String preTag,
                                                @RequestParam(defaultValue = "</em>") String postTag,
                                                @RequestParam(defaultValue = "0") int from,
                                                @RequestParam(defaultValue = "10") int size) throws IOException {
        return itemService.searchWithHighlight(name, field, preTag, postTag, from, size);
    }

    /** terms 聚合：按 category 分桶统计商品数：/product/es/search/categoryAgg?size=20 */
    @GetMapping("/es/search/categoryAgg")
    public List<CategoryBucket> aggregateByCategory(@RequestParam(defaultValue = "20") int size)
            throws IOException {
        return itemService.aggregateByCategory(size);
    }

    /** 嵌套聚合：brand 分桶 + 桶内 price stats：/product/es/search/brandPriceStats?size=20 */
    @GetMapping("/es/search/brandPriceStats")
    public List<BrandPriceStatsBucket> aggregateBrandPriceStats(@RequestParam(defaultValue = "20") int size)
            throws IOException {
        return itemService.aggregateBrandPriceStats(size);
    }

    /**
     * term 的值从 URL 传进来都是字符串，这里按布尔 / 整数 / 小数 / 字符串依次尝试转换，
     * 否则 sold=0 会以 "0" 的形式参与查询，数值字段上容易查不到
     */
    private Object parseTermValue(String raw) {
        if ("true".equalsIgnoreCase(raw) || "false".equalsIgnoreCase(raw)) {
            return Boolean.parseBoolean(raw);
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ignored) {
            // 不是整数，继续尝试小数
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ignored) {
            // 不是数值，按字符串处理
        }
        return raw;
    }
}
