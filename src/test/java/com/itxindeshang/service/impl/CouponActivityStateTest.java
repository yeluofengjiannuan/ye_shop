package com.itxindeshang.service.impl;

import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.enums.CouponReceiveStateEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("领券中心用户领取状态")
class CouponActivityStateTest {

    private final CouponServiceImpl couponService = new CouponServiceImpl();
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 15, 12, 0);
    private final UserInfo user = UserInfo.builder().id("2").level(2).build();

    @Test
    @DisplayName("已领取优先于时间、等级和库存判断")
    void claimedHasHighestPriority() {
        Coupon coupon = coupon();

        assertThat(couponService.resolveReceiveState(coupon, user, true, false, 0, now))
                .isEqualTo(CouponReceiveStateEnum.CLAIMED);
    }

    @Test
    @DisplayName("Redis 已预扣但数据库未落库：PROCESSING")
    void processingBeforeDatabaseClaimed() {
        Coupon coupon = coupon();

        assertThat(couponService.resolveReceiveState(coupon, user, false, true, 10, now))
                .isEqualTo(CouponReceiveStateEnum.PROCESSING);
    }

    @Test
    @DisplayName("等级不符、未开始、已结束、已领完、可领取的状态判断")
    void allStates() {
        Coupon levelMismatch = coupon();
        levelMismatch.setUserLimitType(3);

        Coupon notStarted = coupon();
        notStarted.setValidStart(now.plusDays(1));

        Coupon ended = coupon();
        ended.setValidEnd(now.minusDays(1));

        Coupon soldOut = coupon();

        Coupon available = coupon();

        assertThat(couponService.resolveReceiveState(levelMismatch, user, false, false, 10, now))
                .isEqualTo(CouponReceiveStateEnum.LEVEL_MISMATCH);
        assertThat(couponService.resolveReceiveState(notStarted, user, false, false, 10, now))
                .isEqualTo(CouponReceiveStateEnum.NOT_STARTED);
        assertThat(couponService.resolveReceiveState(ended, user, false, false, 10, now))
                .isEqualTo(CouponReceiveStateEnum.ENDED);
        assertThat(couponService.resolveReceiveState(soldOut, user, false, false, 0, now))
                .isEqualTo(CouponReceiveStateEnum.SOLD_OUT);
        assertThat(couponService.resolveReceiveState(available, user, false, false, 10, now))
                .isEqualTo(CouponReceiveStateEnum.AVAILABLE);
    }

    @Test
    @DisplayName("发行时间未到同样属于未开始")
    void releaseTimeFutureMeansNotStarted() {
        Coupon coupon = coupon();
        coupon.setReleaseTime(now.plusHours(1));

        assertThat(couponService.resolveReceiveState(coupon, user, false, false, 10, now))
                .isEqualTo(CouponReceiveStateEnum.NOT_STARTED);
    }

    private Coupon coupon() {
        return Coupon.builder()
                .id(1L)
                .type(1)
                .conditionAmount(new java.math.BigDecimal("100"))
                .discountAmount(new java.math.BigDecimal("10"))
                .totalQty(10)
                .receiveQty(0)
                .useScope(1)
                .userLimitType(1)
                .perUserQty(1)
                .validMode(1)
                .releaseTime(now.minusDays(2))
                .validStart(now.minusDays(1))
                .validEnd(now.plusDays(1))
                .build();
    }
}
