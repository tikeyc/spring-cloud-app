package com.tikeyc.order.controller;

import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.tikeyc.order.bean.OrderEntity;
import com.tikeyc.order.properties.OrderProperties;
import com.tikeyc.order.service.OrderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/order")
public class OrderController {

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderProperties orderProperties;

    @GetMapping("/config")
    public String getConfig() {
        return  orderProperties.toString();
//        return "Order Time Out: " + orderProperties.getTimeout() + ", Order Auto Confirm: " + orderProperties.getAutoConfirm() + ", Order Env: " + orderProperties.getEnv() + ", Order Database: " + orderProperties.getDatabase();
    }

    @GetMapping("/createOrder")
    public OrderEntity createOrder(@RequestParam Long productId, @RequestParam Long userId) {
        return orderService.createOrder(productId, userId);
    }

    @GetMapping("/createOrderKill")
    @SentinelResource(value = "createOrderKill", fallback = "createOrderKillFallback")
    public OrderEntity createOrderKill(@RequestParam Long productId, @RequestParam Long userId) {
        OrderEntity orderEntity = orderService.createOrder(productId, userId);
        orderEntity.setId(Long.MAX_VALUE);
        return orderEntity;
    }

    public OrderEntity createOrderKillFallback(@RequestParam Long productId, @RequestParam Long userId, Throwable throwable) {
        System.out.println("createOrderKillFallback: " + throwable.getMessage());
        OrderEntity orderEntity = new OrderEntity();
        orderEntity.setId(productId);
        orderEntity.setUserId(userId);
        orderEntity.setAddress("兜底回调：" + throwable.getClass());
        return orderEntity;
    }
}
