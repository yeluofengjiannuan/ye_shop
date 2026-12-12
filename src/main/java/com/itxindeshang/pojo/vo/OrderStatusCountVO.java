package com.itxindeshang.pojo.vo;

import lombok.Data;

/**
 * 按订单状态分组的数量（仅用于订单列表页各 tab 的角标统计）
 */
@Data
public class OrderStatusCountVO {

    /**
     * 订单状态编码，对应 OrderStatusEnum.code
     */
    private Integer status;

    /**
     * 该状态下的订单数
     */
    private Long cnt;
}
