package com.tikeyc.product.service.imple;

import com.tikeyc.product.bean.ProductEntity;
import com.tikeyc.product.service.ProductService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Slf4j
@Service
public class ProductServiceImpl implements ProductService {
    @Override
    public ProductEntity getProduct(Long productId) {
        log.info("查询商品: {}", productId);
        return new ProductEntity(productId, BigDecimal.valueOf(100), "商品" + productId, 100);
    }
}
