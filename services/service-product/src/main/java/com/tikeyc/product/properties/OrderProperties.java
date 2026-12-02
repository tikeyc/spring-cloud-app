package com.tikeyc.product.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "order") // 无需@RefreshScope注解, 配置中心的配置会自动刷新
@Data
public class OrderProperties {
    private String timeout;
    private String autoConfirm;
}
