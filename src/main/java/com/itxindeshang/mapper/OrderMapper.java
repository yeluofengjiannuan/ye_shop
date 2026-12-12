package com.itxindeshang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.itxindeshang.pojo.entity.Order;
import com.itxindeshang.pojo.vo.OrderStatusCountVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;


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

    /**
     * 统计该用户各订单状态的订单数
     * <p>
     * 一次 GROUP BY 拿到全部状态的数量，页面上的"全部/待付款/打包中..."各自再在内存里按
     * 状态分组求和，避免 5 个 tab 发 5 条 COUNT。
     *
     * @param userId 用户id
     * @return 每个状态一行（没有订单的状态不会出现在结果里）
     */
    @Select("SELECT status, COUNT(*) AS cnt FROM `order` WHERE user_id = #{userId} GROUP BY status")
    List<OrderStatusCountVO> countByStatus(@Param("userId") Long userId);
}



