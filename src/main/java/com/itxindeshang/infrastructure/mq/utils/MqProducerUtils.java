package com.itxindeshang.infrastructure.mq.utils;

import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.infrastructure.mq.constant.product.MqProductConstant;
import com.itxindeshang.pojo.entity.CouponReceiveMessage;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * MQ 发送工具。
 * <p>
 * 注意：商品与订单的落库同步已改为本地消息表（SyncTaskService + SyncTaskWorker），
 * 这里只剩「领券」和「补文档」两类真正的异步旁路。
 */
@Component
@Slf4j
public class MqProducerUtils {
    @Autowired
    private RocketMQTemplate rocketMQTemplate;


    private static final String TOPIC = "coupon-receive-topic";


    public void sendCouponReceiveMessage(Long couponId, Long userId, Integer quantity) {
        CouponReceiveMessage message = new CouponReceiveMessage(couponId, userId, quantity);
        rocketMQTemplate.convertAndSend(TOPIC, message);
    }

    public void sendSyncSaveProductDocument(List<ProductDocument> productDocumentList) {
        rocketMQTemplate.convertAndSend(MqProductConstant.PRODUCT_TOPIC + ":" + MqProductConstant.SYNC_SAVE, productDocumentList);
    }
}
