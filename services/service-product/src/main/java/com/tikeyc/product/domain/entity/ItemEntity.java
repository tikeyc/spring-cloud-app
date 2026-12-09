package com.tikeyc.product.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.Date;

/**
 * 商品表
 * @TableName item
 */
@TableName(value ="item")
public class ItemEntity {
    /**
     * 商品id
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * SKU名称
     */
    private String name;

    /**
     * 价格（分）
     */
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

    /**
     * 商品id
     */
    public Long getId() {
        return id;
    }

    /**
     * 商品id
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * SKU名称
     */
    public String getName() {
        return name;
    }

    /**
     * SKU名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 价格（分）
     */
    public int getPrice() {
        return price;
    }

    /**
     * 价格（分）
     */
    public void setPrice(int price) {
        this.price = price;
    }

    /**
     * 库存数量
     */
    public Long getStock() {
        return stock;
    }

    /**
     * 库存数量
     */
    public void setStock(Long stock) {
        this.stock = stock;
    }

    /**
     * 商品图片
     */
    public String getImage() {
        return image;
    }

    /**
     * 商品图片
     */
    public void setImage(String image) {
        this.image = image;
    }

    /**
     * 类目名称
     */
    public String getCategory() {
        return category;
    }

    /**
     * 类目名称
     */
    public void setCategory(String category) {
        this.category = category;
    }

    /**
     * 品牌名称
     */
    public String getBrand() {
        return brand;
    }

    /**
     * 品牌名称
     */
    public void setBrand(String brand) {
        this.brand = brand;
    }

    /**
     * 规格
     */
    public String getSpec() {
        return spec;
    }

    /**
     * 规格
     */
    public void setSpec(String spec) {
        this.spec = spec;
    }

    /**
     * 销量
     */
    public Integer getSold() {
        return sold;
    }

    /**
     * 销量
     */
    public void setSold(Integer sold) {
        this.sold = sold;
    }

    /**
     * 评论数
     */
    public Integer getCommentCount() {
        return commentCount;
    }

    /**
     * 评论数
     */
    public void setCommentCount(Integer commentCount) {
        this.commentCount = commentCount;
    }

    /**
     * 是否是推广广告，true/false
     */
    public Integer getIsad() {
        return isad;
    }

    /**
     * 是否是推广广告，true/false
     */
    public void setIsad(Integer isad) {
        this.isad = isad;
    }

    /**
     * 商品状态 1-正常，2-下架，3-删除
     */
    public Integer getStatus() {
        return status;
    }

    /**
     * 商品状态 1-正常，2-下架，3-删除
     */
    public void setStatus(Integer status) {
        this.status = status;
    }

    /**
     * 创建时间
     */
    public Date getCreateTime() {
        return createTime;
    }

    /**
     * 创建时间
     */
    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    /**
     * 更新时间
     */
    public Date getUpdateTime() {
        return updateTime;
    }

    /**
     * 更新时间
     */
    public void setUpdateTime(Date updateTime) {
        this.updateTime = updateTime;
    }

    /**
     * 创建人
     */
    public Long getCreater() {
        return creater;
    }

    /**
     * 创建人
     */
    public void setCreater(Long creater) {
        this.creater = creater;
    }

    /**
     * 修改人
     */
    public Long getUpdater() {
        return updater;
    }

    /**
     * 修改人
     */
    public void setUpdater(Long updater) {
        this.updater = updater;
    }
}