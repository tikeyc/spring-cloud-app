package com.tikeyc.common.config;

import com.tikeyc.common.utils.CacheClient;
import com.tikeyc.common.utils.RedisIdWorker;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 公共模块自动配置：引入 common 且存在 Redis 时自动注册 CacheClient，
 * 业务服务无需在自己的组件扫描路径上覆盖 com.tikeyc.common
 */
@AutoConfiguration
@ConditionalOnClass(StringRedisTemplate.class)
public class CacheAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public CacheClient cacheClient(StringRedisTemplate stringRedisTemplate) {
        return new CacheClient(stringRedisTemplate);
    }

    @Bean
    @ConditionalOnMissingBean
    public RedisIdWorker redisIdWorker(StringRedisTemplate stringRedisTemplate) {
        return new RedisIdWorker(stringRedisTemplate);
    }
}
