package com.tikeyc.product.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * terms 聚合的单个桶：一个分类及其文档数
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CategoryBucket {

    /** 桶的 key，即 category 字段值 */
    private String category;

    /** 该分类下的商品文档数 */
    private long count;
}
