package com.itxindeshang.infrastructure.mq.constant.coupon;

public class MqCouponConstant {
    //topic
    public static final String TOPIC_COUPON = "coupon";

    //tag
    public static final String TAG_FIXED_TIME = "fixed-time";

    public static final String TAG_AFTER_RECEIVE = "after-receive";




    //consumer group
    // 注意：RocketMQ 要求同一个消费组内的订阅关系（topic + tag）完全一致，
    // 同组不同 tag 会互相过滤并推进位点，导致消息丢失，所以两种券必须分开两个组
    public static final String CONSUMER_GROUP_COUPON_FIXED_TIME =
            "coupon-status-consumer-group-fixed-time";

    public static final String CONSUMER_GROUP_COUPON_AFTER_RECEIVE =
            "coupon-status-consumer-group-after-receive";

    public static final String CONSUMER_GROUP_COUPON_RECEIVE = "coupon-receive-group";
    public static final String TOPIC_COUPON_RECEIVE = "coupon-receive-topic";
}
