package com.itxindeshang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.itxindeshang.pojo.entity.Coupon;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface CouponMapper extends BaseMapper<Coupon> {
    /**
     * DB降级扣库存：原子UPDATE，receive_qty + quantity <= total_qty 才成功
     * 返回受影响行数，0表示库存不足
     */
    @Update("UPDATE coupon SET receive_qty = receive_qty + #{perUserQty} " +
            "WHERE id = #{couponId} AND receive_qty + #{perUserQty} <= total_qty")
    int deductStock(@Param("couponId") Long couponId,
                    @Param("perUserQty") Integer perUserQty);

    // FIXME: 只过滤了 release_time，已过期的固定时间券仍会被选中；领取后 N 天券又没有 valid_end
    @Select("SELECT * FROM coupon WHERE status = 1 AND release_time< NOW()")
    List<Coupon> selectActiveCoupons();
}
