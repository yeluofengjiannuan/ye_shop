package com.itxindeshang.pojo.enums;

/**
 * 优惠券活动页面向当前用户的领取状态。
 */
public enum CouponReceiveStateEnum {
    /** 当前用户可领取 */
    AVAILABLE,
    /** 当前用户已经持有该券（含已使用/已过期） */
    CLAIMED,
    /** Redis 已预扣、MQ 尚未落库 */
    PROCESSING,
    /** 尚未到发行时间或券有效期开始时间 */
    NOT_STARTED,
    /** 固定时间券已过有效期结束时间 */
    ENDED,
    /** 当前用户等级不满足领取条件 */
    LEVEL_MISMATCH,
    /** 剩余数量不足一次领取 */
    SOLD_OUT
}
