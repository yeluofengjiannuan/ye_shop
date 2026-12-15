package com.itxindeshang.service;

import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.dto.CouponCreateDTO;
import com.itxindeshang.pojo.entity.Coupon;

import java.util.List;

/**
 * 优惠券模板管理：后台创建、全量列表和上下架。
 */
public interface CouponManageService {

    Result<Long> saveCouponAdmin(CouponCreateDTO couponCreateDTO);

    Result<?> onShlef(Long couponId);

    Result<?> offShelf(Long couponId);

    /**
     * 管理端全量券列表：包含草稿、上架、下架、过期，不受 activity 缓存影响。
     */
    Result<List<Coupon>> showCouponAdminList();
}
