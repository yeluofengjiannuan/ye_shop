package com.itxindeshang.infrastructure.mq.consumer.coupon;

import com.itxindeshang.infrastructure.mq.constant.coupon.MqCouponConstant;
import com.itxindeshang.service.CouponUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;


@Component
@RocketMQMessageListener(consumerGroup = MqCouponConstant.CONSUMER_GROUP_COUPON_AFTER_RECEIVE
        , topic = MqCouponConstant.TOPIC_COUPON
        , selectorExpression = MqCouponConstant.TAG_AFTER_RECEIVE
        , consumeMode = ConsumeMode.CONCURRENTLY)
@RequiredArgsConstructor
@Slf4j
public class CouponAfterReceiveStatusConsumer implements RocketMQListener<Long> {

    private final CouponUserService couponUserService;
    /**
     * 批量消费 N 天后优惠券 更改状态
     * 服务内部会同时清掉该用户的“我的优惠券”列表缓存
     */
    @Override
    public void onMessage(Long couponUserId) {
        log.info("到期更新用户券: couponUserId={}", couponUserId);
        couponUserService.expireById(couponUserId);
    }
}
