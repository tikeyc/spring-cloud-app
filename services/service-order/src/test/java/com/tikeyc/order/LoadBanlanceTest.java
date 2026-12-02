package com.tikeyc.order;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;

@SpringBootTest
public class LoadBanlanceTest {

    @Autowired
    private LoadBalancerClient loadBalancerClient;

    @Autowired
    private DiscoveryClient discoveryClient;

    @Test
    public void testLoadBalancer() {

//        List<ServiceInstance> serviceInstances = discoveryClient.getInstances("service-product");

        ServiceInstance serviceInstance = loadBalancerClient.choose("service-product");
        System.out.println("choose1: " + serviceInstance.getHost() + ":" + serviceInstance.getPort());

        serviceInstance = loadBalancerClient.choose("service-product");
        System.out.println("choose2: " + serviceInstance.getHost() + ":" + serviceInstance.getPort());

        serviceInstance = loadBalancerClient.choose("service-product");
        System.out.println("choose3: " + serviceInstance.getHost() + ":" + serviceInstance.getPort());
    }
}
