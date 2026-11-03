package com.itxindeshang.infrastructure.mq.consumer.coupon;


import com.itxindeshang.infrastructure.mq.constant.coupon.MqCouponConstant;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.service.CouponService;
import com.itxindeshang.service.CouponUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Objects;

@Component
@RocketMQMessageListener(topic = MqCouponConstant.TOPIC_COUPON
        , consumerGroup = MqCouponConstant.CONSUMER_GROUP_COUPON_UPDATE_STATUS
        , selectorExpression = MqCouponConstant.TAG_FIXED_TIME )
@RequiredArgsConstructor
@Slf4j
public class CouponFixedTimeStatusConsumer implements RocketMQListener<Long> {

    private final CouponUserService couponUserService;

    private final CouponService couponService;

    @Override
    public void onMessage(Long couponId) {
        if (Objects.isNull(couponId)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        log.info("过期更新status:couponId：{}", couponId);

        // 1. 用户券：只处理“自己确实已经到期、并且还有未使用数量”的行。
        //    expire_time 为 null 的是脏数据，这里直接跳过，不做猜测。
        //    先处理用户券再处理模板：即使模板更新被守卫挡住，用户券也已经处理完，重试不会漏。
        couponUserService.lambdaUpdate()
                .setSql("expired_count = expired_count + unused_count, unused_count = 0")
                .eq(CouponUser::getCouponId, couponId)
                .le(CouponUser::getExpireTime, now)
                .gt(CouponUser::getUnusedCount, 0)
                .update();

        // 2. 模板：只有“当前仍是上架中”且“valid_end 确实已经过去”才允许置为过期。
        //    重新上架会把 valid_end 改到未来，迟到的旧消息自然被这条条件挡住；
        //    下架（2）、作废（4）的券也不会被过期消息覆盖。
        boolean updated = couponService.lambdaUpdate()
                .set(Coupon::getStatus, CouponStatusEnum.EXPIRED.getCode())
                .eq(Coupon::getId, couponId)
                .eq(Coupon::getStatus, CouponStatusEnum.ON_SHELF.getCode())
                .le(Coupon::getValidEnd, now)
                .update();

        if (!updated) {
            log.info("券不满足过期条件，跳过模板状态更新: couponId={}", couponId);
        }
    }
}
