package com.tikeyc.common.config;

import io.lettuce.core.ReadFrom;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStaticMasterReplicaConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettucePoolingClientConfiguration;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * Redis 主从读写分离（Lettuce 静态主从）：写命令发往主节点，读命令优先发往从节点，
 * 从节点不可用时回退到主节点（REPLICA_PREFERRED）。
 * <p>
 * 用 RedisStaticMasterReplicaConfiguration 显式列出节点地址，不依赖主节点 INFO 返回的复制地址，
 * 因此 Docker 端口映射（从节点容器内 6379 → 宿主机 6380）也能正常访问。
 * <p>
 * 必须先于 RedisAutoConfiguration 注册，否则 Spring Boot 会先创建只连主节点的 ConnectionFactory。
 */
@AutoConfiguration(before = RedisAutoConfiguration.class)
@ConditionalOnClass({LettuceConnectionFactory.class, RedisAutoConfiguration.class})
@ConditionalOnProperty(prefix = "spring.data.redis.replica", name = "enabled", havingValue = "true")
@EnableConfigurationProperties({RedisProperties.class, RedisReplicaProperties.class})
public class RedisReplicaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(RedisConnectionFactory.class)
    @ConditionalOnProperty(prefix = "spring.data.redis.replica", name = "host")
    public LettuceConnectionFactory redisConnectionFactory(RedisProperties redisProperties,
                                                           RedisReplicaProperties replicaProperties) {
        RedisStaticMasterReplicaConfiguration topology =
                new RedisStaticMasterReplicaConfiguration(redisProperties.getHost(), redisProperties.getPort());
        topology.addNode(replicaProperties.getHost(), replicaProperties.getPort());
        topology.setDatabase(redisProperties.getDatabase());
        if (StringUtils.hasText(redisProperties.getUsername())) {
            topology.setUsername(redisProperties.getUsername());
        }
        if (StringUtils.hasText(redisProperties.getPassword())) {
            topology.setPassword(RedisPassword.of(redisProperties.getPassword()));
        }

        LettuceClientConfiguration.LettuceClientConfigurationBuilder clientBuilder = clientBuilder(redisProperties);
        clientBuilder.readFrom(ReadFrom.REPLICA_PREFERRED);
        Duration timeout = redisProperties.getTimeout();
        if (timeout != null) {
            clientBuilder.commandTimeout(timeout);
        }
        return new LettuceConnectionFactory(topology, clientBuilder.build());
    }

    /**
     * 自定义 ConnectionFactory 后 Spring Boot 的自动配置会退让，
     * 这里补上 spring.data.redis.lettuce.pool.* 的池参数，避免丢失连接池。
     */
    private LettuceClientConfiguration.LettuceClientConfigurationBuilder clientBuilder(RedisProperties redisProperties) {
        RedisProperties.Pool pool = redisProperties.getLettuce().getPool();
        if (pool == null || Boolean.FALSE.equals(pool.getEnabled())) {
            return LettuceClientConfiguration.builder();
        }
        GenericObjectPoolConfig<Object> poolConfig = new GenericObjectPoolConfig<>();
        poolConfig.setMaxTotal(pool.getMaxActive());
        poolConfig.setMaxIdle(pool.getMaxIdle());
        poolConfig.setMinIdle(pool.getMinIdle());
        if (pool.getMaxWait() != null) {
            poolConfig.setMaxWait(pool.getMaxWait());
        }
        if (pool.getTimeBetweenEvictionRuns() != null) {
            poolConfig.setTimeBetweenEvictionRuns(pool.getTimeBetweenEvictionRuns());
        }
        return LettucePoolingClientConfiguration.builder().poolConfig(poolConfig);
    }
}
