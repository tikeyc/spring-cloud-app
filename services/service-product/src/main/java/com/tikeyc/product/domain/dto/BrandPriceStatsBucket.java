package com.tikeyc.product.domain.dto;

import lombok.Data;

/**
 * brand 的 terms 聚合桶，桶内嵌套 price 的 stats 子聚合
 */
@Data
public class BrandPriceStatsBucket {

    /** 品牌，即桶的 key */
    private String brand;

    /** 该品牌下的商品数，即桶的 doc_count */
    private long count;

    /** 桶内 price 字段的统计结果 */
    private PriceStats priceStats;

    /**
     * price 的 stats 聚合结果（count/min/max/avg/sum 一次返回）
     */
    @Data
    public static class PriceStats {

        /** 参与统计的文档数 */
        private long count;

        /** 最小值（分） */
        private Double min;

        /** 最大值（分） */
        private Double max;

        /** 平均值（分） */
        private Double avg;

        /** 总和（分） */
        private Double sum;
    }
}
