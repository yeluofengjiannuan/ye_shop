package com.itxindeshang.service.impl;

import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.OrderItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 订单金额与优惠分摊的单元测试：纯计算，不启动 Spring，也不依赖数据库 / Redis。
 */
@DisplayName("订单优惠计算与分摊")
class OrderDiscountTest {

    private final OrderServiceImpl orderService = new OrderServiceImpl();

    // ===================== calculateDiscount =====================

    @Test
    @DisplayName("满减券：达到门槛才抵扣")
    void fullReductionCoupon_onlyAppliesWhenThresholdReached() {
        Coupon coupon = Coupon.builder()
                .type(1)
                .conditionAmount(new BigDecimal("100"))
                .discountAmount(new BigDecimal("20"))
                .build();

        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("99.99")))
                .isEqualByComparingTo("0");
        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("100")))
                .isEqualByComparingTo("20");
    }

    @Test
    @DisplayName("折扣券：未达门槛不抵扣，达到门槛才按折扣率计算")
    void percentageCoupon_onlyAppliesWhenThresholdReached() {
        Coupon coupon = Coupon.builder()
                .type(2)
                .conditionAmount(new BigDecimal("199"))
                .discountAmount(new BigDecimal("0.9"))
                .maxDiscount(new BigDecimal("100"))
                .build();

        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("198.99")))
                .isEqualByComparingTo("0");
        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("199")))
                .isEqualByComparingTo("19.90");
    }

    @Test
    @DisplayName("门槛校验：满减券、折扣券未达门槛均返回 6017，无门槛券放行")
    void validateCouponThreshold_rejectsBothCouponTypesBelowThreshold() {
        Coupon fullReduction = Coupon.builder()
                .id(1L)
                .type(1)
                .conditionAmount(new BigDecimal("100"))
                .discountAmount(new BigDecimal("20"))
                .build();
        Coupon percentage = Coupon.builder()
                .id(2L)
                .type(2)
                .conditionAmount(new BigDecimal("199"))
                .discountAmount(new BigDecimal("0.9"))
                .build();
        Coupon noThreshold = Coupon.builder()
                .id(3L)
                .type(3)
                .discountAmount(new BigDecimal("5"))
                .build();

        assertThatThrownBy(() -> orderService.validateCouponThreshold(fullReduction, new BigDecimal("99.99")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode())
                        .isEqualTo(ResultCode.ORDER_COUPON_THRESHOLD_NOT_MET.getCode()));
        assertThatThrownBy(() -> orderService.validateCouponThreshold(percentage, new BigDecimal("198.99")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode())
                        .isEqualTo(ResultCode.ORDER_COUPON_THRESHOLD_NOT_MET.getCode()));

        assertThatCode(() -> orderService.validateCouponThreshold(fullReduction, new BigDecimal("100")))
                .doesNotThrowAnyException();
        assertThatCode(() -> orderService.validateCouponThreshold(percentage, new BigDecimal("199")))
                .doesNotThrowAnyException();
        assertThatCode(() -> orderService.validateCouponThreshold(noThreshold, BigDecimal.ONE))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("折扣券：四舍五入到分，并受封顶限制")
    void percentageCoupon_roundsToCentAndIsCapped() {
        Coupon coupon = Coupon.builder()
                .type(2)
                .discountAmount(new BigDecimal("0.8")) // 8 折
                .maxDiscount(new BigDecimal("30"))
                .build();

        // 99.99 * 0.2 = 19.998，四舍五入到分是 20.00
        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("99.99")))
                .isEqualByComparingTo("20.00");
        // 200 * 0.2 = 40，超过封顶金额 30
        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("200")))
                .isEqualByComparingTo("30");
    }

    @Test
    @DisplayName("折扣券：未配置封顶时按比例全额优惠")
    void percentageCoupon_withoutMaxDiscount_isNotCapped() {
        Coupon coupon = Coupon.builder()
                .type(2)
                .discountAmount(new BigDecimal("0.5"))
                .build();

        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("100")))
                .isEqualByComparingTo("50");
    }

    @Test
    @DisplayName("无门槛券：优惠不超过商品总额")
    void noThresholdCoupon_discountNeverExceedsGoodsAmount() {
        Coupon coupon = Coupon.builder()
                .type(3)
                .discountAmount(new BigDecimal("10"))
                .build();

        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("5")))
                .isEqualByComparingTo("5");
        assertThat(orderService.calculateDiscount(coupon, new BigDecimal("50")))
                .isEqualByComparingTo("10");
    }

    // ===================== allocateDiscountToItems =====================

    @Test
    @DisplayName("分摊：按小计比例分摊到各明细")
    void allocate_sharesProportionallyBySubtotal() {
        List<OrderItem> items = new ArrayList<>(List.of(
                item("10.00", 1), item("20.00", 1), item("30.00", 1)));

        orderService.allocateDiscountToItems(items, new BigDecimal("15.00"));

        assertThat(items.get(0).getDiscountAmount()).isEqualByComparingTo("2.50");
        assertThat(items.get(1).getDiscountAmount()).isEqualByComparingTo("5.00");
        assertThat(items.get(2).getDiscountAmount()).isEqualByComparingTo("7.50");

        assertThat(items.get(0).getPayAmount()).isEqualByComparingTo("7.50");
        assertThat(items.get(1).getPayAmount()).isEqualByComparingTo("15.00");
        assertThat(items.get(2).getPayAmount()).isEqualByComparingTo("22.50");

        assertThat(sumDiscount(items)).isEqualByComparingTo("15.00");
        assertThat(sumPay(items)).isEqualByComparingTo("45.00");
    }

    @Test
    @DisplayName("分摊：取整尾差补到靠前的明细")
    void allocate_addsRoundingRemainderToFirstItems() {
        List<OrderItem> items = new ArrayList<>(List.of(
                item("33.33", 1), item("33.33", 1), item("33.34", 1)));

        orderService.allocateDiscountToItems(items, new BigDecimal("10.00"));

        // 按比例向下取整后每项都是 3.33，还剩 0.01 补到第一项
        assertThat(items.get(0).getDiscountAmount()).isEqualByComparingTo("3.34");
        assertThat(items.get(1).getDiscountAmount()).isEqualByComparingTo("3.33");
        assertThat(items.get(2).getDiscountAmount()).isEqualByComparingTo("3.33");
        assertThat(sumDiscount(items)).isEqualByComparingTo("10.00");
        assertThat(sumPay(items)).isEqualByComparingTo("90.00");
    }

    @Test
    @DisplayName("分摊：尾差跨多项补回，实付不为负")
    void allocate_splitsRemainderAcrossItemsAndNeverMakesPayAmountNegative() {
        // 每项 0.01，优惠 0.02：按比例取整全是 0，零头按顺序补到前两项
        List<OrderItem> items = new ArrayList<>(List.of(
                item("0.01", 1), item("0.01", 1), item("0.01", 1)));

        orderService.allocateDiscountToItems(items, new BigDecimal("0.02"));

        assertThat(items.get(0).getDiscountAmount()).isEqualByComparingTo("0.01");
        assertThat(items.get(1).getDiscountAmount()).isEqualByComparingTo("0.01");
        assertThat(items.get(2).getDiscountAmount()).isEqualByComparingTo("0.00");
        assertThat(sumPay(items)).isEqualByComparingTo("0.01");
        items.forEach(item -> assertThat(item.getPayAmount()).isGreaterThanOrEqualTo(BigDecimal.ZERO));
    }

    @Test
    @DisplayName("分摊：优惠等于小计，实付为 0")
    void allocate_discountEqualToSubtotal_leavesZeroPayable() {
        List<OrderItem> items = new ArrayList<>(List.of(item("5.00", 2)));

        orderService.allocateDiscountToItems(items, new BigDecimal("10.00"));

        assertThat(items.get(0).getDiscountAmount()).isEqualByComparingTo("10.00");
        assertThat(items.get(0).getPayAmount()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("分摊：0 元商品原样保持")
    void allocate_zeroAmountItems_areLeftUnchanged() {
        List<OrderItem> items = new ArrayList<>(List.of(item("0.00", 1)));

        orderService.allocateDiscountToItems(items, BigDecimal.ZERO);

        assertThat(items.get(0).getDiscountAmount()).isEqualByComparingTo("0");
        assertThat(items.get(0).getPayAmount()).isNull();
    }

    private static OrderItem item(String price, int quantity) {
        return new OrderItem().setPrice(new BigDecimal(price)).setQuantity(quantity);
    }

    private static BigDecimal sumDiscount(List<OrderItem> items) {
        return items.stream()
                .map(OrderItem::getDiscountAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal sumPay(List<OrderItem> items) {
        return items.stream()
                .map(OrderItem::getPayAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
