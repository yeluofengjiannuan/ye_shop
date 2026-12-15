package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.PageResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.job.delay.CancelUnpaidOrderDelayJob;
import com.itxindeshang.mapper.OrderMapper;
import com.itxindeshang.pojo.entity.Order;
import com.itxindeshang.pojo.enums.OrderStatusEnum;
import com.itxindeshang.pojo.vo.OrderWithItemVO;
import com.itxindeshang.service.AdminOrderService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理端订单能力：全站订单列表、管理员取消、管理员发货。
 */
@Service
@Slf4j
public class AdminOrderServiceImpl implements AdminOrderService {

    /**
     * 后台订单列表每页最大条数，防止传入超大 pageSize 把整表捞出来
     */
    private static final int ORDER_PAGE_MAX_SIZE = 50;

    @Resource
    private OrderMapper orderMapper;

    @Resource
    private CopyMapper copyMapper;

    @Resource
    private CancelUnpaidOrderDelayJob cancelUnpaidOrderDelayJob;

    @Override
    public Result<PageResult<OrderWithItemVO>> getOrderListByPage(int pageNum, int pageSize,
                                                                  String status, String orderNo, Long userId) {
        int safePageNum = Math.max(pageNum, 1);
        int safePageSize = Math.min(Math.max(pageSize, 1), ORDER_PAGE_MAX_SIZE);

        LambdaQueryWrapper<Order> query = Wrappers.<Order>lambdaQuery()
                // create_time 可能相同（同一秒下单），用 id 兜底保证翻页稳定、不重不漏
                .orderByDesc(Order::getCreateTime)
                .orderByDesc(Order::getId);

        if (StringUtils.isNotBlank(status)) {
            query.eq(Order::getStatus, parseStatus(status).getCode());
        }
        if (StringUtils.isNotBlank(orderNo)) {
            query.eq(Order::getOrderNo, orderNo.trim());
        }
        if (userId != null) {
            query.eq(Order::getUserId, userId);
        }

        Page<Order> pagedOrders = orderMapper.selectPage(new Page<>(safePageNum, safePageSize), query);
        List<OrderWithItemVO> list = pagedOrders.getRecords().stream()
                .map(copyMapper::orderToOrderWithItemVO)
                .toList();
        return Result.success(PageResult.<OrderWithItemVO>builder()
                .list(list)
                .total(pagedOrders.getTotal())
                .pageNum(safePageNum)
                .pageSize(safePageSize)
                .build());
    }

    @Override
    public Result<?> cancelOrder(String orderNo, String cancelReason) {
        if (StringUtils.isBlank(orderNo)) {
            throw ResultCode.PARAM_INVALID.exception("订单号不能为空");
        }
        Order order = orderMapper.selectOne(Wrappers.<Order>lambdaQuery()
                .eq(Order::getOrderNo, orderNo));
        if (order == null) {
            throw ResultCode.ORDER_NOT_EXIST.exception();
        }
        // 管理员可以取消任意用户的订单，但状态口径和用户端一致：只允许待支付
        if (order.getStatus() != OrderStatusEnum.PENDING_PAYMENT) {
            throw ResultCode.ORDER_STATUS_INVALID.exception();
        }
        String reason = StringUtils.isBlank(cancelReason) ? "管理员取消" : cancelReason;
        cancelUnpaidOrderDelayJob.cancelOrder(orderNo, reason);
        log.info("管理员取消订单, orderNo={}, reason={}", orderNo, reason);
        return Result.success();
    }

    @Override
    public Result<?> shipOrder(String orderNo) {
        if (StringUtils.isBlank(orderNo)) {
            throw ResultCode.PARAM_INVALID.exception("订单号不能为空");
        }
        Order order = orderMapper.selectOne(Wrappers.<Order>lambdaQuery()
                .eq(Order::getOrderNo, orderNo));
        if (order == null) {
            throw ResultCode.ORDER_NOT_EXIST.exception();
        }
        if (order.getStatus() != OrderStatusEnum.PENDING_SHIPMENT) {
            throw ResultCode.ORDER_STATUS_INVALID.exception(
                    "当前订单状态不支持发货，仅待发货订单可发货");
        }
        int rows = orderMapper.update(null, Wrappers.<Order>lambdaUpdate()
                .set(Order::getStatus, OrderStatusEnum.PENDING_RECEIPT)
                .set(Order::getDeliverTime, LocalDateTime.now())
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getStatus, OrderStatusEnum.PENDING_SHIPMENT));
        if (rows == 0) {
            // 查询后状态被并发修改
            throw ResultCode.ORDER_STATUS_INVALID.exception(
                    "当前订单状态不支持发货，仅待发货订单可发货");
        }
        log.info("管理员发货订单, orderNo={}", orderNo);
        return Result.success();
    }

    private OrderStatusEnum parseStatus(String status) {
        try {
            return OrderStatusEnum.getByValue(status.trim());
        } catch (IllegalArgumentException e) {
            throw ResultCode.PARAM_INVALID.exception("无效的订单状态: " + status);
        }
    }
}
