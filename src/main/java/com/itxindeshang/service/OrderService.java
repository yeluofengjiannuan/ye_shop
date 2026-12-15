package com.itxindeshang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.itxindeshang.common.result.PageResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.dto.OrderDTO;
import com.itxindeshang.pojo.entity.Order;
import com.itxindeshang.pojo.vo.OrderWithItemVO;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;

public interface OrderService extends IService<Order> {
    Result<OrderWithItemVO> insertOrder(OrderDTO orderDTO);

    Result<?> cancelOrder(@NotBlank String orderNo, String cancelReason);

    Result<?> paySuccess(String orderNo);

    /**
     * 用户确认收货：待收货 -> 已完成，只能操作自己的订单。
     */
    Result<?> confirmReceipt(String orderNo);

    Result<OrderWithItemVO> getOrderDesc(@NotBlank String orderNo);

    Result<PageResult<OrderWithItemVO>> getOrderListByPage(@NotBlank String pageName, int pageNum, int pageSize);

    /**
     * 统计各订单页面的订单数（供列表页 tab 角标使用）
     *
     * @return key 为页面标识（allPage/pendingPayPage/...），value 为该页面订单数
     */
    Result<Map<String, Long>> countOrderListByPage();
}
