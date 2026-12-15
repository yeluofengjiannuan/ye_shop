package com.itxindeshang.service;

import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.enums.CouponReceiveStateEnum;
import com.itxindeshang.pojo.enums.CouponValidModeEnum;

import java.time.LocalDateTime;

/**
 * 优惠券纯规则：领取资格、有效期计算和领取状态优先级。
 * <p>
 * 不依赖 Spring 容器，供领取链路和查询链路共用，避免规则在多处复制后走偏。
 */
public final class CouponRules {

    private CouponRules() {
    }

    /**
     * 用户等级是否满足券的领取限制。activity 资格展示和 receive 校验共用。
     */
    public static boolean isUserLevelEligible(Coupon coupon, UserInfo userInfo) {
        if (coupon.getUserLimitType() == null || coupon.getUserLimitType() == 1) {
            return true;
        }
        return userInfo != null && userInfo.getLevel() != null
                && coupon.getUserLimitType().equals(userInfo.getLevel());
    }

    /**
     * 用户券的过期时间：固定时间券取活动结束时间，领取后 N 天券取「领取时刻 + validDays」。
     * <p>
     * 「领取后 N 天」的券 valid_end 本身是 NULL，不能直接拿来当过期时间。
     */
    public static LocalDateTime resolveExpireTime(Coupon coupon) {
        if (CouponValidModeEnum.FIXED_TIME.getCode().equals(coupon.getValidMode())) {
            return coupon.getValidEnd();
        }
        return LocalDateTime.now().plusDays(coupon.getValidDays());
    }

    /**
     * 计算当前用户的领取状态。拆出来方便单元测试状态优先级。
     */
    public static CouponReceiveStateEnum resolveReceiveState(Coupon coupon, UserInfo userInfo,
                                                             boolean claimed, boolean processing,
                                                             int remainingQty, LocalDateTime now) {
        if (claimed) {
            return CouponReceiveStateEnum.CLAIMED;
        }
        if (processing) {
            return CouponReceiveStateEnum.PROCESSING;
        }
        if (!isUserLevelEligible(coupon, userInfo)) {
            return CouponReceiveStateEnum.LEVEL_MISMATCH;
        }
        if ((coupon.getReleaseTime() != null && now.isBefore(coupon.getReleaseTime()))
                || (coupon.getValidStart() != null && now.isBefore(coupon.getValidStart()))) {
            return CouponReceiveStateEnum.NOT_STARTED;
        }
        if (coupon.getValidEnd() != null && !now.isBefore(coupon.getValidEnd())) {
            return CouponReceiveStateEnum.ENDED;
        }
        Integer perUserQty = coupon.getPerUserQty();
        if (perUserQty == null || perUserQty <= 0 || remainingQty < perUserQty) {
            return CouponReceiveStateEnum.SOLD_OUT;
        }
        return CouponReceiveStateEnum.AVAILABLE;
    }
}
