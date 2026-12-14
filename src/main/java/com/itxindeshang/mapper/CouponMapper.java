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

    /**
     * 可选择/可领取的券：上架且已到发行时间。只用于恢复领取计数。
     */
    @Select("SELECT * FROM coupon WHERE status = 1 AND release_time< NOW()")
    List<Coupon> selectActiveCoupons();

    /**
     * 上架 + 下架券。下架券的已发券仍可用、仍需过期，模板详情和过期 ZSet 都按这个范围恢复。
     */
    @Select("SELECT * FROM coupon WHERE status IN (1, 2)")
    List<Coupon> selectShelfCoupons();
}
