package com.tikeyc.product.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        // key 统一用字符串，避免 Redis 中出现二进制乱码的 key
        RedisSerializer<String> keySerializer = new StringRedisSerializer();
        // value 用 Hutool JSON 序列化：JSON 中携带类名，读取时自动还原原始类型
        // （Spring Data Redis 3.3.x 没有 GenericJacksonJsonRedisSerializer，该类 4.x 才提供）
        RedisSerializer<Object> valueSerializer = new HutoolJsonRedisSerializer();

        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);

        template.setKeySerializer(keySerializer);
        template.setHashKeySerializer(keySerializer);

        template.setValueSerializer(valueSerializer);
        template.setHashValueSerializer(valueSerializer);
        return template;
    }
}
