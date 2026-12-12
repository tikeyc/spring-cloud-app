package com.tikeyc.common.config;

import lombok.extern.slf4j.Slf4j;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.BaseConfig;
import org.redisson.config.Config;
import org.redisson.config.MasterSlaveServersConfig;
import org.redisson.config.ReadMode;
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
 * 配置了 spring.data.redis.replica.enabled=true 时使用主从模式，否则退回单机模式。
 * 未配置 Redis 地址的服务（如只做数据库事务的 seata-* 模块）不会创建客户端，也不会尝试连接。
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(RedissonClient.class)
@ConditionalOnProperty(prefix = "spring.data.redis", name = "host")
@EnableConfigurationProperties({RedisProperties.class, RedisReplicaProperties.class})
public class RedissonConfig {

    /**
     * @see <a href="https://github.com/redisson/redisson/wiki/2.-Configuration">Redisson Configuration</a>
     */
    @Bean(destroyMethod = "shutdown")
    @ConditionalOnMissingBean
    public RedissonClient redissonClient(RedisProperties redisProperties, RedisReplicaProperties replicaProperties) {
        String masterAddress = address(redisProperties.getHost(), redisProperties.getPort());
        Config config = new Config();

        if (replicaProperties.isEnabled() && StringUtils.hasText(replicaProperties.getHost())) {
            String slaveAddress = address(replicaProperties.getHost(), replicaProperties.getPort());
            MasterSlaveServersConfig server = config.useMasterSlaveServers()
                    .setMasterAddress(masterAddress)
                    .addSlaveAddress(slaveAddress)
                    .setDatabase(redisProperties.getDatabase())
                    // 读命令走从节点，写命令（加锁、INCR 等）由 Redisson 自动发往主节点
                    .setReadMode(ReadMode.SLAVE);
            applyCommonSettings(server, redisProperties);
            log.info("初始化 RedissonClient（主从）：master={}，slave={}，database={}", masterAddress, slaveAddress,
                    redisProperties.getDatabase());
        } else {
            SingleServerConfig server = config.useSingleServer()
                    .setAddress(masterAddress)
                    .setDatabase(redisProperties.getDatabase());
            applyCommonSettings(server, redisProperties);
            log.info("初始化 RedissonClient：address={}，database={}", masterAddress, redisProperties.getDatabase());
        }
        return Redisson.create(config);
    }

    private <T extends BaseConfig<T>> void applyCommonSettings(T server, RedisProperties redisProperties) {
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
    }

    private static String address(String host, int port) {
        return "redis://" + host + ":" + port;
    }
}
