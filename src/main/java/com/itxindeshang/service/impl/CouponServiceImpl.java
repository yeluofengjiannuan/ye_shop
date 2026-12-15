package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.mapper.CouponMapper;
import com.itxindeshang.pojo.dto.CouponCreateDTO;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponReceiveMessage;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.pojo.vo.CouponActivityVO;
import com.itxindeshang.pojo.vo.CouponUserVO;
import com.itxindeshang.service.CouponCacheService;
import com.itxindeshang.service.CouponManageService;
import com.itxindeshang.service.CouponQueryService;
import com.itxindeshang.service.CouponReceiveService;
import com.itxindeshang.service.CouponService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 优惠券对外门面：保留原接口和 IService 能力，具体职责由对应组件承载。
 */
@Service
public class CouponServiceImpl extends ServiceImpl<CouponMapper, Coupon> implements CouponService {

    @Resource
    private CouponManageService couponManageService;

    @Resource
    private CouponReceiveService couponReceiveService;

    @Resource
    private CouponCacheService couponCacheService;

    @Resource
    private CouponQueryService couponQueryService;

    @Override
    public Result<Long> saveCouponAdmin(CouponCreateDTO couponCreateDTO) {
        return couponManageService.saveCouponAdmin(couponCreateDTO);
    }

    @Override
    public Result<CouponUser> receiveCoupon(Long couponId, Integer quantity) {
        return couponReceiveService.receiveCoupon(couponId, quantity);
    }

    @Override
    public void syncSave(CouponReceiveMessage message) {
        couponReceiveService.syncSave(message);
    }

    @Override
    public void updateCouponRedisCache() {
        couponCacheService.updateCouponRedisCache();
    }

    @Override
    public Result<?> onShlef(Long couponId) {
        return couponManageService.onShlef(couponId);
    }

    @Override
    public void recoverCouponCounter(Long couponId) {
        couponCacheService.recoverCouponCounter(couponId);
    }

    @Override
    public Result<?> offShelf(Long couponId) {
        return couponManageService.offShelf(couponId);
    }

    @Override
    public Result<List<CouponActivityVO>> showCouponActivityList() {
        return couponQueryService.showCouponActivityList();
    }

    @Override
    public Result<List<Coupon>> showCouponAdminList() {
        return couponManageService.showCouponAdminList();
    }

    @Override
    public Result<List<CouponUserVO>> showCouponUserList() {
        return couponQueryService.showCouponUserList();
    }
}
