package com.itxindeshang.controller.admin;

import com.itxindeshang.common.constant.RoleConstant;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.dto.CouponCreateDTO;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.pojo.vo.CouponActivityVO;
import com.itxindeshang.pojo.vo.CouponUserVO;
import com.itxindeshang.service.CouponService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.apache.shiro.authz.annotation.RequiresRoles;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "优惠券管理")
public class CouponController {
    @Resource
    private CouponService couponService;

    /**
     * 管理员分发优惠券
     */
    @PostMapping("/admin/coupon/release")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<Long> saveCouponAdmin(@RequestBody @Valid @NotNull CouponCreateDTO couponCreateDTO) {
        return couponService.saveCouponAdmin(couponCreateDTO);
    }

    /**
     * 用户领取优惠券
     */
    @PostMapping("/coupon/receive")
    public Result<CouponUser> receiveCoupon(@RequestParam("couponId") Long couponId, @RequestParam("quantity") Integer quantity) {
        return couponService.receiveCoupon(couponId, quantity);
    }

    /**
     * 优惠券上架
     */
    @PutMapping("/admin/coupon/onShelf")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<?> onShelfCoupon(Long couponId) {
        return couponService.onShlef(couponId);
    }

    /**
     * 优惠券下架
     */
    @PutMapping("/admin/coupon/offShelf")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<?> offShelfCoupon(Long couponId) {
        return couponService.offShelf(couponId);
    }

    /**
     * 查看用户持有优惠券
     */
    @GetMapping("/coupon/myList")
    public Result<List<CouponUserVO>> showCouponUserList() {
        return couponService.showCouponUserList();
    }

    /**
     * 查看所有可领取的优惠券活动
     */
    @GetMapping("/coupon/activity")
    public Result<List<CouponActivityVO>> showCouponActivity() {
        return couponService.showCouponActivityList();
    }

    /**
     * 管理端全量优惠券列表（草稿/上架/下架/过期）
     */
    @GetMapping("/admin/coupon/list")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<List<Coupon>> showAdminCouponList() {
        return couponService.showCouponAdminList();
    }
}
