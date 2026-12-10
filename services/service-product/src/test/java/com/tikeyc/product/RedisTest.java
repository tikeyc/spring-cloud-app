package com.tikeyc.product;

import cn.hutool.json.JSONUtil;
import com.tikeyc.product.domain.entity.ItemEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Map;

@SpringBootTest
class RedisTest {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void testRedis() {
//        redisTemplate.delete(Set.of("test", "tikeyc:user:hash_type", "list_type", "set_type"));

        // 测试字符串类型
        redisTemplate.opsForValue().set("test", "hello");
        System.out.println(redisTemplate.opsForValue().get("test"));

        // 测试哈希类型
        redisTemplate.opsForHash().put("tikeyc:user:hash_type", "name", "tikeyc");
        System.out.println(redisTemplate.opsForHash().get("tikeyc:user:hash_type", "name"));
        // 测试列表类型
        redisTemplate.opsForList().rightPushAll("list_type", "a", "b", "c");
        // 测试列表类型
        System.out.println(redisTemplate.opsForList().index("list_type", 2));
        // 测试集合类型
        System.out.println(redisTemplate.opsForSet().members("set_type"));

        // 测试自定义对象的存储和获取
        ItemEntity item = new ItemEntity();
        item.setName("tikeyc");
        redisTemplate.opsForValue().set("item:1", item);
        ItemEntity result = (ItemEntity) redisTemplate.opsForValue().get("user:1");
        System.out.println(result);
    }

    @Test
    void testStringRedisTemplate() {
        stringRedisTemplate.opsForValue().set("string:test", "hello");
        System.out.println(stringRedisTemplate.opsForValue().get("string:test"));

        // 测试自定义对象的存储和获取
        ItemEntity item = new ItemEntity();
        item.setName("tikeyc");
        String itemJson = JSONUtil.toJsonStr(item);
        stringRedisTemplate.opsForValue().set("string:item:1", itemJson);

        String result = stringRedisTemplate.opsForValue().get("string:item:1");
        try {
            ItemEntity itemResult = JSONUtil.toBean(result, ItemEntity.class);
            System.out.println(itemResult);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Test
    void testHash() {
        stringRedisTemplate.opsForHash().put("hash:test", "name", "tikeyc");
        stringRedisTemplate.opsForHash().put("hash:test", "age", "18");
        System.out.println(stringRedisTemplate.opsForHash().get("hash:test", "name"));

        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries("hash:test");
        System.out.println(entries);
    }
}
