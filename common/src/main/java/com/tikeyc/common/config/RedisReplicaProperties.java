package com.tikeyc.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Redis 从节点配置。主节点仍复用 spring.data.redis.host/port，
 * enabled=true 时 Redisson 改为主从模式，RedisTemplate 的读请求走从节点。
 */
@Data
@ConfigurationProperties(prefix = "spring.data.redis.replica")
public class RedisReplicaProperties {

    private boolean enabled;

    private String host;

    private int port = 6379;
}
