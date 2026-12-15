package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.PageResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.mapper.OrderMapper;
import com.itxindeshang.pojo.entity.Order;
import com.itxindeshang.pojo.enums.OrderStatusEnum;
import com.itxindeshang.pojo.vo.OrderWithItemVO;
import com.itxindeshang.service.AdminOrderService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 管理端订单能力：全站订单列表。
 */
@Service
public class AdminOrderServiceImpl implements AdminOrderService {

    /**
     * 后台订单列表每页最大条数，防止传入超大 pageSize 把整表捞出来
     */
    private static final int ORDER_PAGE_MAX_SIZE = 50;

    @Resource
    private OrderMapper orderMapper;

    @Resource
    private CopyMapper copyMapper;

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

    private OrderStatusEnum parseStatus(String status) {
        try {
            return OrderStatusEnum.getByValue(status.trim());
        } catch (IllegalArgumentException e) {
            throw ResultCode.PARAM_INVALID.exception("无效的订单状态: " + status);
        }
    }
}
