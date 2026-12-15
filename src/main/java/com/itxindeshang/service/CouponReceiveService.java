package com.itxindeshang.service;

import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.entity.CouponReceiveMessage;
import com.itxindeshang.pojo.entity.CouponUser;

/**
 * 用户领取优惠券链路：Redis 预扣、MQ 异步落库和 Redis 不可用时的数据库降级。
 */
public interface CouponReceiveService {

    Result<CouponUser> receiveCoupon(Long couponId, Integer quantity);

    void syncSave(CouponReceiveMessage message);
}
