package com.tikeyc.order.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;

// https://www.hao123.com/client/hao123/cms/cms-data/popup-site-holder
@FeignClient(name = "url-client", url = "https://www.hao123.com") // 声明这是一个Feign客户端, name指定要调用的服务名，url指定要调用的url
public interface UrlFeignClient {

    // 把token放入请求头中
    @GetMapping("/client/hao123/cms/cms-data/popup-site-holder")
    String getFeignClientUrlData(@RequestHeader("token") String token);
}
