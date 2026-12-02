package com.tikeyc.order.feign;

import com.tikeyc.order.feign.fallback.ProductFeignClientFallback;
import com.tikeyc.product.bean.ProductEntity;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "service-product", fallbackFactory = ProductFeignClientFallback.class) // 声明这是一个Feign客户端, name指定要调用的服务名，对应服务提供者的spring.application.name
public interface ProductFeignClient {

    // mvc注解逻辑,@GetMapping
    // 标注在RestController上是接受这样的请求
    // 标注在FeignClient上是发送这样的请求
    @GetMapping("/product/getProduct/{productId}")
    ProductEntity getProductById(@PathVariable Long productId);
}
