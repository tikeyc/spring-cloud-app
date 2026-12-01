package com.tikeyc.product.service.imple;

import com.tikeyc.product.bean.ProductEntity;
import com.tikeyc.product.service.ProductService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class ProductServiceImpl implements ProductService {
    @Override
    public ProductEntity getProduct(Long productId) {
        return new ProductEntity(productId, BigDecimal.valueOf(100), "商品" + productId, 100);
    }
}
