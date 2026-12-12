package com.tikeyc.common.config;

import lombok.extern.slf4j.Slf4j;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * 公共模块自动配置：类路径存在 Redisson 且配置了 spring.data.redis.host 时注册 RedissonClient。
 * <p>
 * 连接参数复用 Spring Data Redis 的 spring.data.redis.*，避免再维护一套 Redisson 配置；
 * 未配置 Redis 地址的服务（如只做数据库事务的 seata-* 模块）不会创建客户端，也不会尝试连接。
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(RedissonClient.class)
@ConditionalOnProperty(prefix = "spring.data.redis", name = "host")
@EnableConfigurationProperties(RedisProperties.class)
public class RedissonConfig {

    /**
     * @see <a href="https://github.com/redisson/redisson/wiki/2.-Configuration">Redisson Configuration</a>
     */
    @Bean(destroyMethod = "shutdown")
    @ConditionalOnMissingBean
    public RedissonClient redissonClient(RedisProperties redisProperties) {
        Config config = new Config();
        SingleServerConfig server = config.useSingleServer()
                .setAddress("redis://" + redisProperties.getHost() + ":" + redisProperties.getPort())
                .setDatabase(redisProperties.getDatabase());
        if (StringUtils.hasText(redisProperties.getUsername())) {
            server.setUsername(redisProperties.getUsername());
        }
        if (StringUtils.hasText(redisProperties.getPassword())) {
            server.setPassword(redisProperties.getPassword());
        }
        Duration timeout = redisProperties.getTimeout();
        if (timeout != null) {
            server.setTimeout((int) timeout.toMillis());
        }
        Duration connectTimeout = redisProperties.getConnectTimeout();
        if (connectTimeout != null) {
            server.setConnectTimeout((int) connectTimeout.toMillis());
        }

        log.info("初始化 RedissonClient：address=redis://{}:{}，database={}", redisProperties.getHost(),
                redisProperties.getPort(), redisProperties.getDatabase());
        return Redisson.create(config);
    }
}
