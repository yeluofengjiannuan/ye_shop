package com.itxindeshang.infrastructure.mq.consumer.coupon;

import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.infrastructure.mq.constant.coupon.MqCouponConstant;
import com.itxindeshang.pojo.entity.CouponReceiveMessage;
import com.itxindeshang.service.CouponService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;


@Slf4j
@Component
@RocketMQMessageListener(
        consumerGroup = MqCouponConstant.CONSUMER_GROUP_COUPON_RECEIVE,
        topic = MqCouponConstant.TOPIC_COUPON_RECEIVE
)
public class CouponConsumer implements RocketMQListener<CouponReceiveMessage> {

    @Resource
    private CouponService couponService;

    @Override
    public void onMessage(CouponReceiveMessage message) {
        try {
            couponService.syncSave(message);
        } catch (BusinessException e) {
            // 券已不存在（被删除/清理）：重试多少次都不会成功，直接确认消费，避免在 RocketMQ 里无限重投
            if (e.getCode() == ResultCode.COUPON_NOT_FOUND.getCode()) {
                log.warn("领券消息对应的优惠券不存在，丢弃消息: couponId={}, userId={}",
                        message.getCouponId(), message.getUserId());
                return;
            }
            throw e;
        }
    }
}
