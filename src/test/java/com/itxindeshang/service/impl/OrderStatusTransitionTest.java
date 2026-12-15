package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.job.delay.CancelUnpaidOrderDelayJob;
import com.itxindeshang.mapper.OrderMapper;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.entity.Order;
import com.itxindeshang.pojo.enums.OrderStatusEnum;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 订单状态流转与后台订单能力单元测试：聚焦状态、归属和待支付取消口径。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("订单状态流转与后台操作")
class OrderStatusTransitionTest {

    private static final long USER_ID = 2L;
    private static final String ORDER_NO = "202612150001";

    @Mock
    private OrderMapper orderMapper;

    @Mock
    private CopyMapper copyMapper;

    @Mock
    private CancelUnpaidOrderDelayJob cancelUnpaidOrderDelayJob;

    @InjectMocks
    private AdminOrderServiceImpl adminOrderService;

    @InjectMocks
    private OrderServiceImpl orderService;

    @BeforeAll
    static void initLambdaCache() {
        // 不启动 Spring 时，MyBatis-Plus 的 Lambda Wrapper 需要先初始化实体元数据
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), Order.class);
    }

    @BeforeEach
    void setUp() {
        BaseContext.setUserInfo(UserInfo.builder().id(String.valueOf(USER_ID)).build());
    }

    @AfterEach
    void tearDown() {
        BaseContext.removeUserInfo();
    }

    @Test
    @DisplayName("管理员发货：待发货 -> 待收货，写发货时间")
    void shipOrder_movesPendingShipmentToPendingReceipt() {
        Order order = order(OrderStatusEnum.PENDING_SHIPMENT);
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(orderMapper.update(isNull(), any())).thenReturn(1);

        Result<?> result = adminOrderService.shipOrder(ORDER_NO);

        assertThat(result.getSuccess()).isTrue();
        verify(orderMapper).update(isNull(), any());
    }

    @Test
    @DisplayName("管理员发货：非待发货订单返回 6002，且不执行更新")
    void shipOrder_rejectsWrongStatus() {
        when(orderMapper.selectOne(any())).thenReturn(order(OrderStatusEnum.PENDING_PAYMENT));

        assertBusinessError(() -> adminOrderService.shipOrder(ORDER_NO), ResultCode.ORDER_STATUS_INVALID);
        verify(orderMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("管理员取消：只取消待支付订单，并通知延迟队列移除任务")
    void cancelOrder_onlyAllowsPendingPayment() {
        when(orderMapper.selectOne(any())).thenReturn(order(OrderStatusEnum.PENDING_PAYMENT));

        Result<?> result = adminOrderService.cancelOrder(ORDER_NO, "后台取消");

        assertThat(result.getSuccess()).isTrue();
        verify(cancelUnpaidOrderDelayJob).cancelOrder(ORDER_NO, "后台取消");
    }

    @Test
    @DisplayName("管理员取消：已支付订单返回 6002，且不触发取消")
    void cancelOrder_rejectsPaidOrder() {
        when(orderMapper.selectOne(any())).thenReturn(order(OrderStatusEnum.PENDING_SHIPMENT));

        assertBusinessError(() -> adminOrderService.cancelOrder(ORDER_NO, "后台取消"),
                ResultCode.ORDER_STATUS_INVALID);
        verifyNoInteractions(cancelUnpaidOrderDelayJob);
    }

    @Test
    @DisplayName("用户确认收货：待收货 -> 已完成，只操作自己的订单")
    void confirmReceipt_movesPendingReceiptToCompleted() {
        Order order = order(OrderStatusEnum.PENDING_RECEIPT);
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(orderMapper.update(isNull(), any())).thenReturn(1);

        Result<?> result = orderService.confirmReceipt(ORDER_NO);

        assertThat(result.getSuccess()).isTrue();
        verify(orderMapper).update(isNull(), any());
    }

    @Test
    @DisplayName("用户确认收货：非待收货订单返回 6002")
    void confirmReceipt_rejectsWrongStatus() {
        when(orderMapper.selectOne(any())).thenReturn(order(OrderStatusEnum.PENDING_SHIPMENT));

        assertBusinessError(() -> orderService.confirmReceipt(ORDER_NO), ResultCode.ORDER_STATUS_INVALID);
        verify(orderMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("用户确认收货：订单不存在或不属于当前用户返回 6001")
    void confirmReceipt_rejectsOtherUsersOrder() {
        when(orderMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> orderService.confirmReceipt(ORDER_NO), ResultCode.ORDER_NOT_EXIST);
        verify(orderMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("支付成功：按订单号 + 当前用户查询，不能支付别人的订单")
    void paySuccess_queriesOwnOrderOnly() {
        when(orderMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> orderService.paySuccess(ORDER_NO), ResultCode.ORDER_NOT_EXIST);
        ArgumentCaptor<Wrapper<Order>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(orderMapper).selectOne(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("user_id");
    }

    @Test
    @DisplayName("管理员全站订单：非法状态参数按 1001 处理")
    void adminList_rejectsInvalidStatus() {
        assertBusinessError(() -> adminOrderService.getOrderListByPage(1, 10, "not-a-status", null, null),
                ResultCode.PARAM_INVALID);
        verifyNoInteractions(orderMapper);
    }

    private Order order(OrderStatusEnum status) {
        return Order.builder()
                .id(1L)
                .orderNo(ORDER_NO)
                .userId(USER_ID)
                .status(status)
                .build();
    }

    private void assertBusinessError(ThrowingCall call, ResultCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode())
                        .isEqualTo(expected.getCode()));
    }

    @FunctionalInterface
    private interface ThrowingCall {
        void run();
    }
}
