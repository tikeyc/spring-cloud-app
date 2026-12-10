package com.tikeyc.common.utils;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 逻辑过期缓存包装类：数据本身不设置 Redis TTL，由 expireTime 判断是否过期
 */
@Data
public class RedisData {

    private LocalDateTime expireTime;

    private Object data;
}
