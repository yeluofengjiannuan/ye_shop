package com.itxindeshang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.itxindeshang.pojo.entity.CouponUser;

public interface CouponUserService extends IService<CouponUser> {

    /**
     * 券模板到期：把该券下所有“已到期且还有未使用数量”的用户券置为已过期，
     * 并清掉受影响用户的“我的优惠券”列表缓存
     *
     * @param couponId 券模板 ID
     * @return 是否有用户券被更新
     */
    boolean expireByCouponId(Long couponId);

    /**
     * 用户券到期（领券后 N 天模式）：把这一张用户券置为已过期，
     * 并清掉该用户的“我的优惠券”列表缓存
     *
     * @param couponUserId 用户券 ID
     * @return 是否更新成功
     */
    boolean expireById(Long couponUserId);

    /**
     * 清掉某个用户的“我的优惠券”列表缓存。
     * <p>
     * 用户券状态被订单改动（下单锁券、支付核销、取消退回）后调用，
     * 否则列表最长 30 分钟仍显示旧状态。
     *
     * @param userId 用户 ID
     */
    void evictUserListCache(Long userId);

    /**
     * 清掉持有某张券的所有用户的“我的优惠券”列表缓存。
     * 上架/下架会改变 myList 中的模板状态，需要在事务提交后调用。
     *
     * @param couponId 券模板 ID
     */
    void evictUserListCacheByCouponId(Long couponId);
}
