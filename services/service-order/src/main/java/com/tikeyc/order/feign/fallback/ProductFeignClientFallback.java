package com.tikeyc.order.feign.fallback;

import com.tikeyc.order.feign.ProductFeignClient;
import com.tikeyc.product.bean.ProductEntity;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Feign 兜底工厂
 * 注意: @FeignClient 上配置的是 fallbackFactory, 因此这里必须实现 FallbackFactory<T>,
 * 并且要注册为 Spring Bean, 否则 SentinelFeign 在上下文中找不到该类型实例
 */
@Component
public class ProductFeignClientFallback implements FallbackFactory<ProductFeignClient> {
    @Override
    public ProductFeignClient create(Throwable cause) {
        return new ProductFeignClient() {
            @Override
            public ProductEntity getProductById(Long productId) {
                System.out.println("getProductById: 兜底回调, 原因: " + cause.getMessage());
                // 兜底数据必须给全默认值, 否则调用方(productEntity.getPrice().multiply(...))会 NPE
                ProductEntity fallbackEntity = new ProductEntity();
                fallbackEntity.setId(productId);
                fallbackEntity.setPrice(BigDecimal.ZERO);
                fallbackEntity.setNum(0);
                fallbackEntity.setProductName("兜底商品");
                return fallbackEntity;
            }
        };
    }
}
