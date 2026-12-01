package com.tikeyc.order.service;


import com.tikeyc.order.bean.OrderEntity;

public interface OrderService {
    public OrderEntity getOrder();

    public OrderEntity createOrder(Long productId, Long userId);
}
