package com.tikeyc.product.bean;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductEntity {
    private Long id;
    private BigDecimal price;
    private String productName;
    private int num;
}
