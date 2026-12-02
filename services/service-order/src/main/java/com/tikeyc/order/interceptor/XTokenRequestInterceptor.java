package com.tikeyc.order.interceptor;

import feign.RequestInterceptor;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Openfeign 请求拦截器
 * XTokenRequestInterceptor相当于在application-feign.yaml中配置了请求拦截器
 *             request-interceptors:
 *               - com.tikeyc.order.interceptor.XTokenRequestInterceptor #去类中查找请求拦截器
 */
@Component
public class XTokenRequestInterceptor implements RequestInterceptor {
    @Override
    public void apply(feign.RequestTemplate template) {
        System.out.println("XTokenRequestInterceptor apply");
        template.header("X-TOKEN", UUID.randomUUID().toString());
    }
}
