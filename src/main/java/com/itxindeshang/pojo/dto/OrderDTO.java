package com.itxindeshang.pojo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class OrderDTO {

    private Long couponUserId;

    private Long addressId;

    private String remark;

    @DecimalMin(value = "0.00", message = "运费不能为负")
    private BigDecimal freight;

    private BigDecimal totalAmount;

    @Valid
    private List<OrderItemDTO> orderItems;
}
