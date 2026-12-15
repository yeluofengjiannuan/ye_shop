package com.itxindeshang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.dto.CouponCreateDTO;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponReceiveMessage;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.pojo.vo.CouponActivityVO;
import com.itxindeshang.pojo.vo.CouponUserVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public interface CouponService extends IService<Coupon> {
    Result<Long> saveCouponAdmin(@Valid @NotNull CouponCreateDTO couponCreateDTO);

    Result<CouponUser> receiveCoupon(Long couponId,Integer quantity);

    void syncSave(CouponReceiveMessage message);

    void updateCouponRedisCache();

    Result<?> onShlef(Long couponId);

    /**
     * 重建券的领取计数缓存：
     * stockKey  = 总发行量（固定基数，不是剩余量）
     * receiveQtyKey = 已领取数量（DB receive_qty + 在途 MQ + 坏账）
     * receivedKey   = 已领取用户集合
     * 活动开始预热、重新上架后恢复计数、定时对账都复用这一个方法
     */
    void recoverCouponCounter(Long couponId);

    Result<?> offShelf(Long couponId);

    Result<List<CouponActivityVO>> showCouponActivityList();

    /**
     * 管理端全量券列表：包含草稿、上架、下架、过期，不受 activity 缓存影响。
     */
    Result<List<Coupon>> showCouponAdminList();

    Result<List<CouponUserVO>> showCouponUserList();
}
