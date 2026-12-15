package com.itxindeshang.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.itxindeshang.common.constant.DatePatternConstants;
import com.itxindeshang.pojo.enums.CouponReceiveStateEnum;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 领券中心返回给当前用户的优惠券视图。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CouponActivityVO {
    private Long id;
    private String activityName;
    private String name;
    private Integer type;
    private BigDecimal conditionAmount;
    private BigDecimal discountAmount;
    private BigDecimal maxDiscount;
    private Integer totalQty;
    /** 已领取数量：取数据库与 Redis 预扣计数中的较大值 */
    private Integer receiveQty;
    /** 剩余数量 */
    private Integer remainingQty;
    /** 优惠券使用范围 */
    private Integer useScope;
    /** 用户限制类型 */
    private Integer userLimitType;
    /** 每个用户领取数量 */
    private Integer perUserQty;
    private Integer validDays;
    private Integer validMode;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime validStart;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime releaseTime;
    @JsonFormat(pattern = DatePatternConstants.DATE_TIME_FORM)
    private LocalDateTime validEnd;
    private CouponStatusEnum status;
    /** 领取状态 */
    private CouponReceiveStateEnum receiveState;
    /** 是否可领取 */
    private Boolean canReceive;
}
