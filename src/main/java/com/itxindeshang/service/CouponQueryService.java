package com.itxindeshang.service;

import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.vo.CouponActivityVO;
import com.itxindeshang.pojo.vo.CouponUserVO;

import java.util.List;

/**
 * 优惠券查询展示：领券中心和我的券。
 */
public interface CouponQueryService {

    Result<List<CouponActivityVO>> showCouponActivityList();

    Result<List<CouponUserVO>> showCouponUserList();
}
