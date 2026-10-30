package com.itxindeshang.pojo.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class OrderItemDTO {

    @NotNull(message = "商品ID不能为空")
    private Long productId;

    @NotNull(message = "规格ID不能为空")
    private Long specId;

    @NotNull(message = "商品数量不能为空")
    @Min(value = 1, message = "商品数量至少为 1")
    private Integer quantity;

    @NotNull(message = "商品价格不能为空")
    @DecimalMin(value = "0.01", message = "商品价格必须大于 0")
    private BigDecimal price;

    private String productName;

    private String productImage;

    private String specText;

}
