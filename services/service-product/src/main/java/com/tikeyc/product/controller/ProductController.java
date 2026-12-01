package com.tikeyc.product.controller;

import com.tikeyc.product.bean.ProductEntity;
import com.tikeyc.product.service.ProductService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/product")
public class ProductController {

    @Autowired
    private ProductService productService;

    @GetMapping("/getProduct/{productId}")
    public ProductEntity getProduct(@PathVariable Long productId) {
        return productService.getProduct(productId);
    }
}
