package com.tikeyc.common.utils;

import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 基于 Redis 自增序列的全局唯一 ID 生成器
 * 结构：时间戳(相对实例启动的秒数) << 32 | 序列号(按天、按业务前缀自增)
 * 起始时间取实例创建时刻而非固定日期，时间戳位不会因历史基数消耗而耗尽
 * 由 {@link com.tikeyc.common.config.CacheAutoConfiguration} 自动注册为 Bean
 */
public class RedisIdWorker {

    /** 序列号位数，单个业务前缀每天可生成 2^32 个 ID */
    private static final int COUNT_BITS = 32;
    /** 序列号 key 按天拆分，避免单 key 无限自增 */
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy:MM:dd");

    private final StringRedisTemplate stringRedisTemplate;
    /** 起始时间戳：本实例创建时刻 */
    private static final long beginTimestamp = 1796970258;

    public RedisIdWorker(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
//        this.beginTimestamp = Instant.now().getEpochSecond();
    }

    /**
     * 生成全局唯一 ID
     *
     * @param keyPrefix 业务前缀，如 order、product
     */
    public long nextId(String keyPrefix) {
        // 时钟只读一次，保证时间戳与日期 key 取到的是同一时刻
        Instant now = Instant.now();
        long timestamp = now.getEpochSecond() - beginTimestamp;
        String date = LocalDateTime.ofInstant(now, ZoneId.systemDefault()).format(DATE_FORMATTER);
        long count = stringRedisTemplate.opsForValue().increment("icr:" + keyPrefix + ":" + date);
        return timestamp << COUNT_BITS | count;
    }
}
