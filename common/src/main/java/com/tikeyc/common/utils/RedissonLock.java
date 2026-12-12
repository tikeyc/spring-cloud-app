package com.tikeyc.common.utils;

import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.concurrent.TimeUnit;

/**
 * 基于 Redisson 的分布式锁：
 * <ul>
 *   <li>可重入：同一线程可重复加锁，计数归零才真正释放</li>
 *   <li>解锁原子性：Redisson 用 Lua 脚本比对「客户端 ID + 线程 ID」后再删除，不会误删别人的锁</li>
 *   <li>固定租期：由 timeoutSec 指定过期时间，到期自动释放</li>
 * </ul>
 * <p>
 * 用法（按业务唯一键创建实例）：
 * <pre>{@code
 * ILock lock = new RedissonLock("order:" + userId, redissonClient);
 * if (!lock.tryLock(10)) {
 *     throw new RuntimeException("获取锁失败");
 * }
 * try {
 *     // 业务逻辑
 * } finally {
 *     lock.unlock();
 * }
 * }</pre>
 */
@Slf4j
public class RedissonLock implements ILock {

    /** 锁 key 统一前缀，与缓存数据区分 */
    private static final String KEY_PREFIX = "lock:";

    private final String key;
    private final RLock lock;

    /**
     * @param name          锁名，如 "order:1001"，同名锁互斥
     * @param redissonClient Redisson 客户端，由 common 模块的 RedissonConfig 自动装配
     */
    public RedissonLock(String name, RedissonClient redissonClient) {
        this.key = KEY_PREFIX + name;
        this.lock = redissonClient.getLock(key);
    }

    @Override
    public boolean tryLock(long timeoutSec) {
        try {
            // waitTime = 0：只尝试一次，拿不到立即返回 false；timeoutSec 作为租期，到期自动释放
            return lock.tryLock(0, timeoutSec, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            // 恢复中断标记，交给上层决定是否结束线程
            Thread.currentThread().interrupt();
            log.warn("获取锁被中断，key={}", key);
            return false;
        }
    }

    @Override
    public void unlock() {
        if (!lock.isHeldByCurrentThread()) {
            // 锁已到期释放或被其他线程持有，本次不删除
            log.warn("释放锁失败，锁已过期或不属于当前线程，key={}", key);
            return;
        }
        try {
            lock.unlock();
        } catch (IllegalMonitorStateException e) {
            // 校验通过到真正解锁之间锁刚好过期，Redisson 会抛此异常
            log.warn("释放锁失败，锁已过期或不属于当前线程，key={}", key);
        }
    }
}
