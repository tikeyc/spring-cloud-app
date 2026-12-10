package com.tikeyc.product.config;

import cn.hutool.core.util.ClassUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;

import java.nio.charset.StandardCharsets;

/**
 * 基于 Hutool JSON 的 Redis 序列化器
 * 写入时在外层包一层 {"@class":"全限定类名","@value":...}，读取时按 @class 还原原始类型，
 * 效果等价于 Jackson 的 default typing（Spring Data Redis 3.x 没有 GenericJacksonJsonRedisSerializer）
 */
public class HutoolJsonRedisSerializer implements RedisSerializer<Object> {

    /** 类型标记：记录写入时的具体类，读取时据此还原 */
    private static final String CLASS_KEY = "@class";
    /** 实际内容，单独放一层，避免与业务对象的同名字段冲突 */
    private static final String VALUE_KEY = "@value";

    @Override
    public byte[] serialize(Object value) throws SerializationException {
        if (value == null) {
            return new byte[0];
        }
        JSONObject wrapper = JSONUtil.createObj()
                .set(CLASS_KEY, value.getClass().getName())
                .set(VALUE_KEY, value);
        return JSONUtil.toJsonStr(wrapper).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public Object deserialize(byte[] bytes) throws SerializationException {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        String json = new String(bytes, StandardCharsets.UTF_8);
        JSONObject wrapper = JSONUtil.parseObj(json);
        String className = wrapper.getStr(CLASS_KEY);
        if (className == null) {
            return null;
        }
        return wrapper.get(VALUE_KEY, ClassUtil.loadClass(className));
    }
}
