package com.itxindeshang.service.impl;

import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.infrastructure.mq.utils.MqProducerUtils;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.mapper.CouponMapper;
import com.itxindeshang.mapper.CouponUserMapper;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.pojo.enums.CouponValidModeEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 领券流程的单元测试：校验分支、Lua 返回码映射、Redis 异常降级、MQ 发送失败回滚。
 * 全部使用 Mockito mock，不启动 Spring 容器，也不依赖 Redis / MySQL / RocketMQ。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("领券流程")
class CouponReceiveTest {

    private static final long COUPON_ID = 21L;
    private static final long USER_ID = 2L;
    private static final String USER_ID_STR = String.valueOf(USER_ID);

    @Mock
    private CouponMapper couponMapper;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private MqProducerUtils mqProducerUtils;
    @Mock
    private RedissonClient redissonClient;
    @Mock
    private CouponUserMapper couponUserMapper;
    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private CouponReceiveServiceImpl couponReceiveService;

    @BeforeEach
    void setUp() {
        BaseContext.setUserInfo(UserInfo.builder().id(USER_ID_STR).level(1).build());
    }

    @AfterEach
    void tearDown() {
        BaseContext.removeUserInfo();
    }

    // ===================== 领取前静态校验 =====================

    @Test
    @DisplayName("券不存在：5001")
    void couponNotFound() {
        when(couponMapper.selectById(COUPON_ID)).thenReturn(null);

        assertRejected(1, ResultCode.COUPON_NOT_FOUND);
        verifyNoInteractions(stringRedisTemplate, mqProducerUtils);
    }

    @Test
    @DisplayName("用户等级不满足：5015")
    void userLevelNotMatch() {
        Coupon coupon = validCoupon();
        coupon.setUserLimitType(2);
        when(couponMapper.selectById(COUPON_ID)).thenReturn(coupon);

        assertRejected(1, ResultCode.USER_LEVEL_NOT_MATCH);
        verifyNoInteractions(stringRedisTemplate);
    }

    @Test
    @DisplayName("领取数量与限领数不一致：5008")
    void quantityDoesNotMatchPerUserQty() {
        Coupon coupon = validCoupon();
        coupon.setPerUserQty(2);
        when(couponMapper.selectById(COUPON_ID)).thenReturn(coupon);

        assertRejected(1, ResultCode.COUPON_RECEIVE_LIMIT_EXCEEDED);
        verifyNoInteractions(stringRedisTemplate);
    }

    @Test
    @DisplayName("券未上架：5009")
    void couponNotOnShelf() {
        Coupon coupon = validCoupon();
        coupon.setStatus(CouponStatusEnum.OFF_SHELF);
        when(couponMapper.selectById(COUPON_ID)).thenReturn(coupon);

        assertRejected(1, ResultCode.COUPON_NOT_ON_SHELF);
        verifyNoInteractions(stringRedisTemplate);
    }

    @Test
    @DisplayName("活动未开始：5010")
    void activityNotStarted() {
        Coupon coupon = validCoupon();
        LocalDateTime now = LocalDateTime.now();
        coupon.setValidStart(now.plusDays(1));
        coupon.setValidEnd(now.plusDays(2));
        when(couponMapper.selectById(COUPON_ID)).thenReturn(coupon);

        assertRejected(1, ResultCode.ACTIVITY_NOT_STARTED);
        verifyNoInteractions(stringRedisTemplate);
    }

    @Test
    @DisplayName("活动已结束：5011")
    void activityEnded() {
        Coupon coupon = validCoupon();
        coupon.setValidEnd(LocalDateTime.now().minusDays(1));
        when(couponMapper.selectById(COUPON_ID)).thenReturn(coupon);

        assertRejected(1, ResultCode.ACTIVITY_ENDED);
        verifyNoInteractions(stringRedisTemplate);
    }

    @Test
    @DisplayName("每人限领数配置非法：5012")
    void invalidPerUserQtyConfig() {
        Coupon coupon = validCoupon();
        coupon.setPerUserQty(0);
        when(couponMapper.selectById(COUPON_ID)).thenReturn(coupon);

        assertRejected(0, ResultCode.COUPON_CONFIG_ERROR);
        verifyNoInteractions(stringRedisTemplate);
    }

    // ===================== Lua 返回码映射 =====================

    @Test
    @DisplayName("Lua 返回 -1（库存 key 缺失）：5012")
    void luaKeyMissingMeansConfigError() {
        givenValidCouponAndLuaResult(-1L);

        assertRejected(1, ResultCode.COUPON_CONFIG_ERROR);
        verifyNoInteractions(mqProducerUtils, redissonClient);
    }

    @Test
    @DisplayName("Lua 返回 0（库存不足）：5005")
    void luaStockInsufficient() {
        givenValidCouponAndLuaResult(0L);

        assertRejected(1, ResultCode.COUPON_STOCK_INSUFFICIENT);
        verifyNoInteractions(mqProducerUtils, redissonClient);
    }

    @Test
    @DisplayName("Lua 返回 -2（已领过）：5006")
    void luaAlreadyReceived() {
        givenValidCouponAndLuaResult(-2L);

        assertRejected(1, ResultCode.COUPON_ALREADY_RECEIVED);
        verifyNoInteractions(mqProducerUtils, redissonClient);
    }

    @Test
    @DisplayName("Lua 返回未知码：按系统繁忙 9002 处理")
    void luaUnknownResultMeansSystemBusy() {
        givenValidCouponAndLuaResult(42L);

        assertRejected(1, ResultCode.SYSTEM_BUSY);
        verifyNoInteractions(mqProducerUtils, redissonClient);
    }

    // ===================== 成功 / 降级路径 =====================

    @Test
    @DisplayName("Lua 预扣成功：发 MQ，固定时间券取 validEnd")
    void luaSuccess_sendsMqAndReturnsFixedTimeExpire() {
        Coupon coupon = validCoupon();
        LocalDateTime fixedEnd = LocalDateTime.now().plusDays(2);
        coupon.setValidMode(CouponValidModeEnum.FIXED_TIME.getCode());
        coupon.setValidEnd(fixedEnd);
        when(couponMapper.selectById(COUPON_ID)).thenReturn(coupon);
        givenLuaReturns(1L);

        Result<CouponUser> result;
        try (MockedStatic<RedisConnector> ignored = mockStatic(RedisConnector.class)) {
            result = couponReceiveService.receiveCoupon(COUPON_ID, 1);
        }

        assertThat(result.getSuccess()).isTrue();
        CouponUser couponUser = result.getData();
        assertThat(couponUser.getUserId()).isEqualTo(USER_ID);
        assertThat(couponUser.getCouponId()).isEqualTo(COUPON_ID);
        assertThat(couponUser.getQuantity()).isEqualTo(1);
        assertThat(couponUser.getUnusedCount()).isEqualTo(1);
        assertThat(couponUser.getExpireTime()).isEqualTo(fixedEnd);

        verify(mqProducerUtils).sendCouponReceiveMessage(COUPON_ID, USER_ID, 1);
        verify(couponMapper, never()).deductStock(anyLong(), anyInt());
    }

    @Test
    @DisplayName("Redis 异常：降级 DB，领取后 N 天券按 now+validDays 算过期")
    void redisFailure_fallsBackToDatabaseAndUsesAfterReceiveExpire() throws Exception {
        Coupon coupon = validCoupon();
        coupon.setValidMode(CouponValidModeEnum.AFTER_RECEIVE.getCode());
        coupon.setValidDays(7);
        coupon.setValidEnd(null);
        when(couponMapper.selectById(COUPON_ID)).thenReturn(coupon);

        when(stringRedisTemplate.execute(
                ArgumentMatchers.<RedisScript<Long>>any(), anyList(), eq(USER_ID_STR), eq("1")))
                .thenThrow(new RedisSystemException("redis down", new RuntimeException("connection refused")));

        RLock lock = mock(RLock.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(3, 10, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        when(transactionTemplate.execute(ArgumentMatchers.<TransactionCallback<CouponUser>>any()))
                .thenAnswer(invocation -> {
                    TransactionCallback<?> callback = invocation.getArgument(0);
                    return callback.doInTransaction(new SimpleTransactionStatus());
                });
        when(couponUserMapper.selectCount(any())).thenReturn(0L);
        when(couponMapper.deductStock(COUPON_ID, 1)).thenReturn(1);

        LocalDateTime before = LocalDateTime.now();
        Result<CouponUser> result;
        try (MockedStatic<RedisConnector> ignored = mockStatic(RedisConnector.class)) {
            result = couponReceiveService.receiveCoupon(COUPON_ID, 1);
        }
        LocalDateTime after = LocalDateTime.now();

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getData().getExpireTime())
                .isBetween(before.plusDays(7), after.plusDays(7));
        verify(couponMapper).deductStock(COUPON_ID, 1);
        verify(couponUserMapper).insert(any(CouponUser.class));
        verify(lock).unlock();
        verifyNoInteractions(mqProducerUtils);
    }

    @Test
    @DisplayName("MQ 发送失败：回滚 Redis 并抛 9002")
    void mqSendFailure_rollsBackRedisAndThrowsSystemBusy() {
        givenValidCouponAndLuaResult(1L);
        doThrow(new RuntimeException("mq down"))
                .when(mqProducerUtils).sendCouponReceiveMessage(COUPON_ID, USER_ID, 1);

        assertRejected(1, ResultCode.SYSTEM_BUSY);

        // 第一次是 Lua 预扣，第二次是发送失败后的滚动脚本
        verify(stringRedisTemplate, times(2)).execute(
                ArgumentMatchers.<RedisScript<Long>>any(), anyList(), eq(USER_ID_STR), eq("1"));
        verify(couponMapper, never()).deductStock(anyLong(), anyInt());
    }

    // ===================== 辅助方法 =====================

    private void givenValidCouponAndLuaResult(long luaResult) {
        when(couponMapper.selectById(COUPON_ID)).thenReturn(validCoupon());
        givenLuaReturns(luaResult);
    }

    private void givenLuaReturns(long luaResult) {
        when(stringRedisTemplate.execute(
                ArgumentMatchers.<RedisScript<Long>>any(), anyList(), eq(USER_ID_STR), eq("1")))
                .thenReturn(luaResult);
    }

    private void assertRejected(int quantity, ResultCode expected) {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> couponReceiveService.receiveCoupon(COUPON_ID, quantity));
        assertThat(exception.getCode()).isEqualTo(expected.getCode());
    }

    private static Coupon validCoupon() {
        LocalDateTime now = LocalDateTime.now();
        return Coupon.builder()
                .id(COUPON_ID)
                .type(1)
                .conditionAmount(new java.math.BigDecimal("100"))
                .discountAmount(new java.math.BigDecimal("10"))
                .totalQty(100)
                .receiveQty(0)
                .useScope(1)
                .userLimitType(1)
                .perUserQty(1)
                .validMode(CouponValidModeEnum.FIXED_TIME.getCode())
                .validStart(now.minusDays(1))
                .validEnd(now.plusDays(1))
                .status(CouponStatusEnum.ON_SHELF)
                .build();
    }
}
