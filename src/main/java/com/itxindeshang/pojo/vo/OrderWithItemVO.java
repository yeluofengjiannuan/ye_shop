package com.itxindeshang.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.itxindeshang.common.constant.DatePatternConstants;
import com.itxindeshang.pojo.enums.OrderStatusEnum;
import com.itxindeshang.pojo.enums.PayTypeEnum;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class OrderWithItemVO {
    private String orderNo;
    private String userId;
    private String couponId;
    private String totalGoodsAmount;
    private String totalAmount;
    private String freight;
    /**
     * 本单优惠券抵扣金额，用于详情页金额明细对账
     */
    private String couponDiscountAmount;
    private String remark;
    private OrderStatusEnum status;
    private PayTypeEnum payType;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime payTime;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime deliverTime;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime receiveTime;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime cancelTime;
    private String cancelReason;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime createTime;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime updateTime;
    private List<OrderItemVO> orderItems;
    private OrderAddressVO address;
}