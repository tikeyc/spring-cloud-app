package com.tikeyc.order;

import com.tikeyc.order.feign.UrlFeignClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
public class UrlFeignClientTest {

    @Autowired
    private UrlFeignClient urlFeignClient;

    @Test
    public void testUrlFeignClient() {
        System.out.println(urlFeignClient.getFeignClientUrlData("token"));
    }
}
