package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.mapper.CouponUserMapper;
import com.itxindeshang.mapper.OrderMapper;
import com.itxindeshang.mapper.ProductMapper;
import com.itxindeshang.pojo.entity.Order;
import com.itxindeshang.pojo.entity.OrderItem;
import com.itxindeshang.service.OrderCancelService;
import com.itxindeshang.service.OrderItemService;
import com.itxindeshang.service.CouponUserService;
import com.itxindeshang.service.SyncTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 订单取消：状态、库存、优惠券、商品同步任务在同一个事务里完成
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrderCancelServiceImpl implements OrderCancelService {

    private final OrderMapper orderMapper;

    private final ProductMapper productMapper;

    private final CouponUserMapper couponUserMapper;

    private final CouponUserService couponUserService;

    private final OrderItemService orderItemService;

    private final SyncTaskService syncTaskService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean cancelAndRestore(String orderNo, String cancelReason) {
        // 1. 状态流转：只有待付款才能取消，CAS 失败说明已支付/已取消/不存在
        if (!orderMapper.cancelOrderCommon(orderNo, cancelReason)) {
            log.info("订单无需取消（已支付、已取消或不存在）, orderNo={}", orderNo);
            return false;
        }
        // 2. 幂等标记：重复取消时这里会拦住
        if (orderMapper.markStockRestored(orderNo) == 0) {
            log.info("库存已恢复过，跳过, orderNo={}", orderNo);
            return true;
        }
        // 3. 恢复库存（product + product_spec 一条 JOIN 更新）
        int stockRows = productMapper.batchRestoreStockByOrderNo(orderNo);
        if (stockRows == 0) {
            log.error("取消订单：恢复库存影响 0 行, orderNo={}", orderNo);
            throw ResultCode.STOCK_RESTORE_FAILED.exception();
        }
        // 4. 恢复优惠券（用了券才执行），并清掉用户券列表缓存
        Order order = orderMapper.selectOne(Wrappers.<Order>lambdaQuery().eq(Order::getOrderNo, orderNo));
        if (order != null && order.getCouponUserId() != null) {
            if (couponUserMapper.updateCancel(orderNo) == 0) {
                log.error("取消订单：优惠券恢复影响 0 行, orderNo={}", orderNo);
                throw ResultCode.COUPON_RESTORE_FAILED.exception();
            }
            couponUserService.evictUserListCache(order.getUserId());
        }
        // 5. 记商品同步任务：库存变了，ES 里虽然不存库存，但后续要同步销量/状态时口径一致
        recordProductSyncTasks(orderNo);
        return true;
    }

    private void recordProductSyncTasks(String orderNo) {
        List<OrderItem> items = orderItemService.lambdaQuery()
                .eq(OrderItem::getOrderNo, orderNo)
                .list();
        items.stream()
                .map(OrderItem::getProductId)
                .distinct()
                .forEach(syncTaskService::recordProduct);
    }
}
