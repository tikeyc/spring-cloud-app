package com.tikeyc.common.utils;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * 基于 StringRedisTemplate 的缓存工具类，值统一用 JSON 字符串存储
 * 由 {@link com.tikeyc.common.config.CacheAutoConfiguration} 自动注册为 Bean
 */
@Slf4j
public class CacheClient {

    /** 缓存空值的 TTL，防止缓存穿透时反复击穿数据库 */
    private static final long CACHE_NULL_TTL = 2L;
    /** 互斥锁 TTL，防止重建线程异常退出后死锁 */
    private static final long LOCK_TTL = 10L;
    /** 逻辑过期重建使用独立线程池，避免占用 Web 请求线程 */
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10, r -> {
        Thread thread = new Thread(r, "cache-rebuild");
        thread.setDaemon(true);
        return thread;
    });

    private final StringRedisTemplate stringRedisTemplate;

    public CacheClient(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 方法1：写入任意对象，并设置物理 TTL
     */
    public void set(String key, Object value, long time, TimeUnit unit) {
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value), time, unit);
    }

    /**
     * 方法2：写入任意对象，并设置逻辑过期时间（不设 Redis TTL）
     */
    public void setWithLogicalExpire(String key, Object value, long time, TimeUnit unit) {
        RedisData redisData = new RedisData();
        redisData.setData(value);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(redisData));
    }

    /**
     * 方法3：查询缓存，未命中则查库回填；命中空值缓存直接返回 null（解决缓存穿透）
     *
     * @param keyPrefix  业务 key 前缀，实际 key 为 keyPrefix + id
     * @param id         业务 id
     * @param type       返回类型
     * @param dbFallback 缓存未命中时的查库逻辑
     * @param time       回填缓存的有效期
     * @param unit       时间单位
     */
    public <R, ID> R queryWithPassThrough(String keyPrefix, ID id, Class<R> type,
                                          Function<ID, R> dbFallback, long time, TimeUnit unit) {
        String key = keyPrefix + id;
        String json = stringRedisTemplate.opsForValue().get(key);
        if (StrUtil.isNotBlank(json)) {
            return JSONUtil.toBean(json, type);
        }
        // 空串是防穿透占位符，命中后直接返回 null，不再查库
        if (json != null) {
            return null;
        }

        R r = dbFallback.apply(id);
        if (r == null) {
            stringRedisTemplate.opsForValue().set(key, "", CACHE_NULL_TTL, TimeUnit.MINUTES);
            return null;
        }
        this.set(key, r, time, unit);
        return r;
    }

    /**
     * 方法4：查询逻辑过期缓存，命中但已逻辑过期时，用互斥锁 + 异步线程重建缓存（解决缓存击穿）
     */
    public <R, ID> R queryWithLogicalExpire(String keyPrefix, ID id, Class<R> type,
                                            Function<ID, R> dbFallback, long time, TimeUnit unit) {
        String key = keyPrefix + id;
        String json = stringRedisTemplate.opsForValue().get(key);
        if (StrUtil.isBlank(json)) {
            // 空串是防穿透占位符；null 说明未预热，查库后回填
            if (json != null) {
                return null;
            }
            R r = dbFallback.apply(id);
            if (r == null) {
                stringRedisTemplate.opsForValue().set(key, "", CACHE_NULL_TTL, TimeUnit.MINUTES);
                return null;
            }
            this.setWithLogicalExpire(key, r, time, unit);
            return r;
        }

        RedisData redisData = JSONUtil.toBean(json, RedisData.class);
        R r = JSONUtil.toBean((JSONObject) redisData.getData(), type);

        if (redisData.getExpireTime().isAfter(LocalDateTime.now())) {
            return r;
        }

        String lockKey = "lock:cache:" + key;
        if (tryLock(lockKey)) {
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    R latest = dbFallback.apply(id);
                    if (latest == null) {
                        stringRedisTemplate.opsForValue().set(key, "", CACHE_NULL_TTL, TimeUnit.MINUTES);
                    } else {
                        this.setWithLogicalExpire(key, latest, time, unit);
                    }
                } catch (Exception e) {
                    log.error("缓存重建失败，key={}", key, e);
                } finally {
                    unlock(lockKey);
                }
            });
        }
        // 未抢到锁的线程直接返回旧数据，保证高可用
        return r;
    }

    /**
     * 方法5：互斥锁解决缓存击穿。未命中时只有抢到锁的线程查库并重建缓存，
     * 其余线程短暂休眠后重试，重建完成后直接命中缓存
     */
    public <R, ID> R queryWithMutex(String keyPrefix, ID id, Class<R> type,
                                    Function<ID, R> dbFallback, long time, TimeUnit unit) {
        String key = keyPrefix + id;
        String lockKey = "lock:cache:" + key;
        while (true) {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (StrUtil.isNotBlank(json)) {
                return JSONUtil.toBean(json, type);
            }
            // 空串是防穿透占位符
            if (json != null) {
                return null;
            }

            if (!tryLock(lockKey)) {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("等待缓存重建时被中断", e);
                }
                continue;
            }

            try {
                // 双重检查：等锁期间缓存可能已被上一个持锁线程重建，避免重复查库
                json = stringRedisTemplate.opsForValue().get(key);
                if (StrUtil.isNotBlank(json)) {
                    return JSONUtil.toBean(json, type);
                }
                if (json != null) {
                    return null;
                }

                R r = dbFallback.apply(id);
                if (r == null) {
                    stringRedisTemplate.opsForValue().set(key, "", CACHE_NULL_TTL, TimeUnit.MINUTES);
                    return null;
                }
                this.set(key, r, time, unit);
                return r;
            } finally {
                unlock(lockKey);
            }
        }
    }

    private boolean tryLock(String key) {
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", LOCK_TTL, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(flag);
    }

    /**
     * 删除缓存 key，用于数据更新/删除后的缓存失效
     */
    public void delete(String key) {
        stringRedisTemplate.delete(key);
    }

    private void unlock(String key) {
        stringRedisTemplate.delete(key);
    }
}
