package com.tikeyc.product.domain.es;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

import java.util.Date;

/**
 * 商品表
 * @TableName item
 */
@Data
@NoArgsConstructor
@Document(indexName = "item")
public class ESItemEntity {
    /**
     * 商品id
     */
    @Id
    private Long id;

    /**
     * SKU名称
     */
    @Field(type = FieldType.Text, analyzer = "ik_smart", searchAnalyzer = "ik_max_word")
    private String name;

    /**
     * 价格（分）
     */
    @Field(type = FieldType.Integer)
    private int price;

    /**
     * 库存数量
     */
    private Long stock;

    /**
     * 商品图片
     */
    private String image;

    /**
     * 类目名称
     */
    @Field(type = FieldType.Keyword)
    private String category;

    /**
     * 品牌名称
     */
    private String brand;

    /**
     * 规格
     */
    private String spec;

    /**
     * 销量
     */
    private Integer sold;

    /**
     * 评论数
     */
    private Integer commentCount;

    /**
     * 是否是推广广告，true/false
     */
    private Integer isad;

    /**
     * 商品状态 1-正常，2-下架，3-删除
     */
    private Integer status;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 创建人
     */
    private Long creater;

    /**
     * 修改人
     */
    private Long updater;
}