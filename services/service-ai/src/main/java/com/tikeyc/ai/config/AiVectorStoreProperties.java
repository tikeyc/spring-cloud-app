package com.tikeyc.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Spring AI Redis 向量库索引配置（前缀 spring.ai.vectorstore.redis）。
 * <p>
 * 连接信息不在这里配置，直接复用 application-redis.yaml 中的 spring.data.redis.*（host/port/password/timeout），
 * 由 AIConfig 读取 RedisProperties 手动创建 RedisVectorStore Bean。
 * 注意必须连接主节点：RedisVectorStore 初始化索引会执行 FT.CREATE、写入向量会执行 JSON.SET，从节点只读会报 READONLY。
 */
@Data
@ConfigurationProperties(prefix = "spring.ai.vectorstore.redis")
public class AiVectorStoreProperties {

    private String index = "spring_ai_index";

    private String prefix = "doc:";

    private boolean initializeSchema = true;

    /**
     * 向量库使用的 Redis 数据库编号；不配置时跟随 spring.data.redis.database。
     * RediSearch 只允许在 db0 创建索引（FT.CREATE 在非 0 库会报 Cannot create index on db != 0），
     * 因此必须保持 0，不能用换库的方式隔离数据，改用 prefix / index 名隔离。
     */
    private Integer database;
}
