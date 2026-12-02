package com.tikeyc.order.service.imple;

import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.tikeyc.order.bean.OrderEntity;
import com.tikeyc.order.feign.ProductFeignClient;
import com.tikeyc.order.service.OrderService;
import com.tikeyc.product.bean.ProductEntity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import javax.lang.model.type.NullType;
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

    @Autowired
    private LoadBalancerClient loadBalancerClient;

    @Autowired
    private ProductFeignClient productFeignClient;

    @Override
    public OrderEntity getOrder() {
        return null;
    }

    @SentinelResource(value = "createOrder", fallback = "createOrderFallback") // 使用Sentinel进行限流等操作
    @Override
    public OrderEntity createOrder(Long productId, Long userId) {
//        ProductEntity productEntity = getProductFromRemoteWithLoadBalancerAnnotation(productId);
        ProductEntity productEntity = productFeignClient.getProductById(productId);
        // 模拟read-timeout
//        try {
//            new Thread().sleep(2000);
//        } catch (InterruptedException e) {
//            throw new RuntimeException(e);
//        }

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

    // @SentinelResource限流兜底调用
    // Sentinel 解析 fallback 方法的规则(见 AbstractSentinelAspectSupport#findMethod):
    // 1. 参数必须与原方法完全一致, 或在其后追加一个 Throwable(必须是 Throwable, 不能写 BlockException)
    // 2. 返回类型必须能接收原方法的返回值(isAssignableFrom), 否则找不到该方法, BlockException 会被直接抛出
    public OrderEntity createOrderFallback(Long productId, Long userId, Throwable e) {
        log.info("createOrderFallback, 原因: {}", e.getClass().getName());
        // 兜底订单: 返回结构完整的默认数据, 避免调用方拿到 null
        OrderEntity orderEntity = new OrderEntity();
        orderEntity.setId(0L);
        orderEntity.setTotalAmount(BigDecimal.ZERO);
        orderEntity.setUserId(userId);
        orderEntity.setNickName("tikeyc");
        orderEntity.setAddress("广州");
        orderEntity.setProductList(List.of());

        return orderEntity;
    }

    /**
     * 使用负载均衡器获取远程服务(基于注解的负载均衡器给 restTemplate 添加@LoadBalanced)
     * @param productId
     * @return
     */
    private ProductEntity getProductFromRemoteWithLoadBalancerAnnotation(Long productId) {
        // 调用远程服务
        String url = "http://service-product/product/getProduct/" + productId;
        log.info("url=" + url);

        ProductEntity productEntity = restTemplate.getForObject(url, ProductEntity.class);
        return productEntity;
    }

    /**
     * 使用负载均衡器获取远程服务
     * @param productId
     * @return
     */
    private ProductEntity getProductFromRemoteWithLoadBalancer(Long productId) {
        ServiceInstance instance = loadBalancerClient.choose("service-product");

        if (instance != null) {
            String url = "http://" + instance.getHost() + ":" + instance.getPort() + "/product/getProduct/" + productId;
            // 调用远程服务
            log.info("url=" + url);

            ProductEntity productEntity = restTemplate.getForObject(url, ProductEntity.class);
            return productEntity;
        }
        return null;
    }

    /**
     * 获取远程服务，不使用负载均衡器
     * @param productId
     * @return
     */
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
