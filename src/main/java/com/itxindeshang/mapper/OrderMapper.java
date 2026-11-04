package com.itxindeshang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.itxindeshang.pojo.entity.Order;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;


@Mapper
public interface OrderMapper extends BaseMapper<Order> {
    @Update("update `order` set status = 6,cancel_time = now(), cancel_reason = #{cancelReason} where order_no = #{orderNo} and status =1")
    boolean cancelOrderCommon(@Param("orderNo") String orderNo,
                              @Param("cancelReason") String cancelReason);

    /**
     * 取消消息幂等标记：只有“已取消且尚未恢复过库存”的订单才能标记成功。
     * 返回 1 表示本次是第一次处理，可以继续恢复库存；返回 0 表示重复消息或订单状态不符，应直接跳过。
     *
     * @param orderNo 订单号
     */
    @Update("update `order` set stock_restored = 1 where order_no = #{orderNo} and status = 6 and stock_restored = 0")
    int markStockRestored(@Param("orderNo") String orderNo);

    /**
     * 支付成功消息幂等标记：只有“已支付且尚未同步过销量”的订单才能标记成功。
     * 返回 1 表示本次是第一次处理，可以继续同步优惠券和销量；返回 0 表示重复消息或订单状态不符，应直接跳过。
     *
     * @param orderNo 订单号
     */
    @Update("update `order` set sales_synced = 1 where order_no = #{orderNo} and status in (2,3,4,5) and sales_synced = 0")
    int markSalesSynced(@Param("orderNo") String orderNo);
}



