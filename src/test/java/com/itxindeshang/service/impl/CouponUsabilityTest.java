package com.itxindeshang.service.impl;

import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.pojo.vo.CouponUserVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("用户券可用性")
class CouponUsabilityTest {

    private final CouponQueryServiceImpl couponQueryService = new CouponQueryServiceImpl();

    @Test
    @DisplayName("下架券已有未使用数量且未过期：仍可用于下单")
    void offShelfCouponWithUnusedQuantity_isUsable() {
        CouponUserVO vo = vo(CouponStatusEnum.OFF_SHELF, 1, 0, LocalDateTime.now().plusDays(1));

        couponQueryService.enrichUsability(List.of(vo));

        assertThat(vo.getUsable()).isTrue();
        assertThat(vo.getUnusableReason()).isNull();
    }

    @Test
    @DisplayName("草稿、过期模板、过期时间、使用中、无模板分别为不可用")
    void unusableStates_haveExpectedReason() {
        CouponUserVO draft = vo(CouponStatusEnum.DRAFT, 1, 0, LocalDateTime.now().plusDays(1));
        CouponUserVO expiredTemplate = vo(CouponStatusEnum.EXPIRED, 1, 0, LocalDateTime.now().plusDays(1));
        CouponUserVO expiredTime = vo(CouponStatusEnum.ON_SHELF, 1, 0, LocalDateTime.now().minusSeconds(1));
        CouponUserVO locked = vo(CouponStatusEnum.ON_SHELF, 0, 1, LocalDateTime.now().plusDays(1));
        CouponUserVO noTemplate = vo(null, 1, 0, LocalDateTime.now().plusDays(1));
        noTemplate.setCouponId(null);

        couponQueryService.enrichUsability(List.of(draft, expiredTemplate, expiredTime, locked, noTemplate));

        assertThat(draft.getUsable()).isFalse();
        assertThat(draft.getUnusableReason()).isEqualTo("未上架");
        assertThat(expiredTemplate.getUsable()).isFalse();
        assertThat(expiredTemplate.getUnusableReason()).isEqualTo("已过期");
        assertThat(expiredTime.getUsable()).isFalse();
        assertThat(expiredTime.getUnusableReason()).isEqualTo("已过期");
        assertThat(locked.getUsable()).isFalse();
        assertThat(locked.getUnusableReason()).isEqualTo("使用中");
        assertThat(noTemplate.getUsable()).isFalse();
        assertThat(noTemplate.getUnusableReason()).isEqualTo("券模板不存在");
    }

    private static CouponUserVO vo(CouponStatusEnum status, int unused, int locked, LocalDateTime expireTime) {
        return CouponUserVO.builder()
                .couponId(1L)
                .couponStatus(status)
                .unusedCount(unused)
                .lockedCount(locked)
                .expireTime(expireTime)
                .build();
    }
}
