package com.tikeyc.order.service.imple;

import com.tikeyc.order.bean.OrderEntity;
import com.tikeyc.order.service.OrderService;
import com.tikeyc.product.bean.ProductEntity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

@Slf4j
@Service
public class OrderServiceImpl implements OrderService {
    @Autowired
    private DiscoveryClient discoveryClient;

    @Autowired
    private RestTemplate restTemplate;

    @Override
    public OrderEntity getOrder() {
        return null;
    }

    @Override
    public OrderEntity createOrder(Long productId, Long userId) {
        ProductEntity productEntity = getProductFromRemote(productId);

        OrderEntity orderEntity = new OrderEntity();
        orderEntity.setId(1L);
        // 查询总金额
//        orderEntity.setTotalAmount(new BigDecimal("100"));
        orderEntity.setTotalAmount(productEntity.getPrice().multiply(new BigDecimal(productEntity.getNum())));
        orderEntity.setUserId(userId);
        orderEntity.setNickName("tikeyc");
        orderEntity.setAddress("广州");
        // 查询商品列表
        orderEntity.setProductList(Arrays.asList(productEntity));

        return orderEntity;
    }

    private ProductEntity getProductFromRemote(Long productId) {
        List<ServiceInstance> instances = discoveryClient.getInstances("service-product");

        if (instances != null && instances.size() > 0) {
            ServiceInstance instance = instances.get(0);
            String url = "http://" + instance.getHost() + ":" + instance.getPort() + "/product/getProduct/" + productId;
            // 调用远程服务
            log.info("url=" + url);

            ProductEntity productEntity = restTemplate.getForObject(url, ProductEntity.class);
            return productEntity;
        }
        return null;
    }
}
