package com.itxindeshang.service;

import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponUser;

import java.util.List;

/**
 * 优惠券缓存维护：模板详情、过期 ZSet、领取计数恢复。
 */
public interface CouponCacheService {

    /**
     * 全量刷新上架/下架券的模板详情与过期缓存。
     */
    void updateCouponRedisCache();

    /**
     * 重建单个券的领取计数缓存，计数只升不降。
     */
    void recoverCouponCounter(Long couponId);

    /**
     * 按券刷新模板级/用户券级过期 ZSet。
     */
    void updateCouponExpiryCaches(List<Coupon> couponList);

    /**
     * 把新落库的「领券后 N 天」用户券加入过期 ZSet。
     */
    void updateCouponUserRedisCache(CouponUser couponUser);
}
