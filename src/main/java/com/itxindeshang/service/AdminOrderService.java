package com.itxindeshang.service;

import com.itxindeshang.common.result.PageResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.vo.OrderWithItemVO;

/**
 * 管理端订单能力：全站订单列表、管理员取消、管理员发货。
 */
public interface AdminOrderService {

    /**
     * 全站订单分页列表，不按当前管理员过滤。
     *
     * @param pageNum  页码，从 1 开始
     * @param pageSize 每页数量，最大 50
     * @param status   可选，OrderStatusEnum 的 value，如 pendingPayment
     * @param orderNo  可选，订单号精确匹配
     * @param userId   可选，按下单用户过滤
     */
    Result<PageResult<OrderWithItemVO>> getOrderListByPage(int pageNum, int pageSize,
                                                           String status, String orderNo, Long userId);

    /**
     * 管理员取消订单：只允许取消待支付订单，不受用户归属限制。
     */
    Result<?> cancelOrder(String orderNo, String cancelReason);

    /**
     * 管理员发货：待发货 -> 待收货，只写发货时间，不做物流。
     */
    Result<?> shipOrder(String orderNo);
}
