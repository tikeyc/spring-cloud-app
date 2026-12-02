package com.tikeyc.product.service.imple;

import com.tikeyc.product.bean.ProductEntity;
import com.tikeyc.product.service.ProductService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class ProductServiceImpl implements ProductService {
    @Override
    public ProductEntity getProduct(Long productId) {
        log.info("查询商品: {}", productId);
        ProductEntity productEntity = new ProductEntity(productId, BigDecimal.valueOf(100), "商品" + productId, 100);

        // 模拟read-timeout
//        try {
//            TimeUnit.SECONDS.sleep(100);
//        } catch (InterruptedException e) {
//            throw new RuntimeException(e);
//        }

        // 模拟异常
//        System.out.println(10 / 0);

        return productEntity;
    }
}
