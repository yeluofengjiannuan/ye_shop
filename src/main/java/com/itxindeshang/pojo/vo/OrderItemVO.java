package com.itxindeshang.pojo.vo;

import lombok.Data;

@Data
public class OrderItemVO {
    private String productId;
    private String specId;
    private Integer quantity;
    private String price;
    private String discountAmount;
    private String payAmount;
    private String productName;
    private String productImage;
    private String specText;
}
