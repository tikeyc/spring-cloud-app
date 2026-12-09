package com.tikeyc.product.domain.dto;

import com.tikeyc.product.domain.entity.ItemEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * ES 搜索结果视图：只保留业务需要的字段，避免把 SearchResponse 的分片、聚合等结构直接暴露出去
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ItemSearchResult {

    /** 命中总数：ES 默认最多统计到 10000，真实命中更多时返回的是 10000（relation=gte） */
    private long total;

    /** 本次返回（分页后）的文档列表 */
    private List<Hit> hits;

    /**
     * 单条命中结果
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Hit {

        /** 文档 _id，写入时用的就是商品 id */
        private String id;

        /** 相关性打分：按字段排序或只有 filter 条件时可能为 null */
        private Double score;

        /** 命中的文档内容 */
        private ItemEntity source;

        /** 高亮结果：key 为字段名，value 为带高亮标签的片段 */
        private Map<String, List<String>> highlight;
    }
}
