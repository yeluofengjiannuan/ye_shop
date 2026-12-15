package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.infrastructure.mq.utils.MqProducerUtils;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.mapper.CouponMapper;
import com.itxindeshang.mapper.CouponUserMapper;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponReceiveMessage;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.pojo.enums.CouponValidModeEnum;
import com.itxindeshang.service.CouponCacheService;
import com.itxindeshang.service.CouponReceiveService;
import com.itxindeshang.service.CouponRules;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/**
 * 用户领取优惠券链路：Redis 预扣、MQ 异步落库和 Redis 不可用时的数据库降级。
 */
@Service
@Slf4j
public class CouponReceiveServiceImpl implements CouponReceiveService {

    @Resource
    private CouponMapper couponMapper;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private CouponUserMapper couponUserMapper;

    @Resource
    private MqProducerUtils mqProducerUtils;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private CouponCacheService couponCacheService;

    /**
     * 这里往下就是用户领取的逻辑，key修改lua hash槽{}确保集群情况下lua可以正常使用
     */
    private static final DefaultRedisScript<Long> COUPON_LUA_SCRIPT;

    static {
        COUPON_LUA_SCRIPT = new DefaultRedisScript<>();
        COUPON_LUA_SCRIPT.setLocation(new ClassPathResource("lua/coupon.lua"));
        COUPON_LUA_SCRIPT.setResultType(Long.class);
    }

    /**
     * coupon.lua 的返回码，与 resources/lua/coupon.lua 一一对应
     */
    private static final long LUA_KEY_MISSING = -1L;        // 库存 key 不存在：券没预热或配置异常
    private static final long LUA_STOCK_INSUFFICIENT = 0L;  // 总库存不足以再领 quantity
    private static final long LUA_ALREADY_RECEIVED = -2L;   // 该用户已领过这张券
    private static final long LUA_SUCCESS = 1L;             // 校验通过，Redis 已预扣

    /**
     * 领券失败回滚脚本：用户出集合 + 已领数量减回去，两步原子完成
     */
    private static final DefaultRedisScript<Long> COUPON_ROLLBACK_SCRIPT = new DefaultRedisScript<>("""
            redis.call('srem', KEYS[1], ARGV[1])
            redis.call('decrby', KEYS[2], ARGV[2])
            return 1
            """, Long.class);

    /**
     * 用户领取优惠券
     * <p>
     * 流程：静态校验 → Redis Lua 原子预扣（Redis 不可用则降级 DB）→ 发 MQ 异步落库 → 返回处理中的记录。
     *
     * @param quantity 前端拿到 coupon 的 perUserQty 字段
     * @param couponId 优惠券 ID
     */
    @Override
    public Result<CouponUser> receiveCoupon(Long couponId, Integer quantity) {
        String userId = BaseContext.getUserId();
        UserInfo userInfo = BaseContext.getUserInfo();

        // 1. 校验券模板与领取条件
        Coupon coupon = validateReceivable(couponId, quantity, userInfo);
        Integer perUserQty = coupon.getPerUserQty();

        // 2. Redis 原子预扣：库存校验 + 判重 + 扣减都在同一个 Lua 里完成
        Long luaResult;
        try {
            luaResult = stringRedisTemplate.execute(
                    COUPON_LUA_SCRIPT,
                    Arrays.asList(
                            RedisKeyGenerator.couponStockKey(couponId),
                            RedisKeyGenerator.couponReceivedKey(couponId),
                            RedisKeyGenerator.couponReceiveQtyKey(couponId)),
                    userId,
                    String.valueOf(perUserQty)
            );
        } catch (RedisSystemException e) {
            log.warn("Redis不可用，降级到DB领取, couponId={},userId={}", couponId, userId, e);
            return deductByDb(coupon, Long.valueOf(userId));
        } catch (Exception e) {
            log.error("Redis领券异常，降级到DB领取, couponId={}, userId={}", couponId, userId, e);
            return deductByDb(coupon, Long.valueOf(userId));
        }
        // 返回 null 说明 Redis 没给出结果，同样走 DB 降级，避免拆箱 NPE
        if (luaResult == null) {
            log.error("Redis Lua脚本返回null，降级到DB领取, couponId={}, userId={}", couponId, userId);
            return deductByDb(coupon, Long.valueOf(userId));
        }
        assertReceiveSuccess(luaResult);

        // 3. 预扣成功：MQ 异步落库，返回处理中的领券记录
        return dispatchReceive(coupon, Long.valueOf(userId));
    }

    /**
     * 领取前的静态校验：券存在、用户等级、领取数量、上架状态、活动时间窗、perUserQty 配置。
     *
     * @return 通过校验的券模板
     */
    private Coupon validateReceivable(Long couponId, Integer quantity, UserInfo userInfo) {
        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            throw ResultCode.COUPON_NOT_FOUND.exception();
        }
        if (!CouponRules.isUserLevelEligible(coupon, userInfo)) {
            throw ResultCode.USER_LEVEL_NOT_MATCH.exception();
        }
        if (!quantity.equals(coupon.getPerUserQty())) {
            throw ResultCode.COUPON_RECEIVE_LIMIT_EXCEEDED.exception();
        }
        if (coupon.getStatus() != CouponStatusEnum.ON_SHELF) {
            throw ResultCode.COUPON_NOT_ON_SHELF.exception();
        }
        LocalDateTime now = LocalDateTime.now();
        if (coupon.getReleaseTime() != null && now.isBefore(coupon.getReleaseTime())) {
            throw ResultCode.ACTIVITY_NOT_STARTED.exception();
        }
        if (coupon.getValidStart() != null && now.isBefore(coupon.getValidStart())) {
            throw ResultCode.ACTIVITY_NOT_STARTED.exception();
        }
        if (coupon.getValidEnd() != null && now.isAfter(coupon.getValidEnd())) {
            throw ResultCode.ACTIVITY_ENDED.exception();
        }
        Integer perUserQty = coupon.getPerUserQty();
        if (perUserQty == null || perUserQty <= 0) {
            throw ResultCode.COUPON_CONFIG_ERROR.exception();
        }
        return coupon;
    }

    /**
     * 判断 coupon.lua 的返回码，非成功直接抛业务异常。
     */
    private void assertReceiveSuccess(Long luaResult) {
        if (luaResult == LUA_SUCCESS) {
            return;
        }
        if (luaResult == LUA_KEY_MISSING) {
            throw ResultCode.COUPON_CONFIG_ERROR.exception();
        }
        if (luaResult == LUA_STOCK_INSUFFICIENT) {
            throw ResultCode.COUPON_STOCK_INSUFFICIENT.exception();
        }
        if (luaResult == LUA_ALREADY_RECEIVED) {
            throw ResultCode.COUPON_ALREADY_RECEIVED.exception();
        }
        // 脚本只有上面四种返回，走到这里说明常量表和 lua 文件对不上
        log.error("coupon.lua 返回未知结果 {}，按系统繁忙处理", luaResult);
        throw ResultCode.SYSTEM_BUSY.exception();
    }

    /**
     * Redis 预扣成功：发 MQ 异步落库；发送失败必须回滚预扣，否则库存与判重集合会永久多算。
     */
    private Result<CouponUser> dispatchReceive(Coupon coupon, Long userId) {
        Long couponId = coupon.getId();
        Integer perUserQty = coupon.getPerUserQty();
        LocalDateTime expireTime = CouponRules.resolveExpireTime(coupon);
        try {
            mqProducerUtils.sendCouponReceiveMessage(couponId, userId, perUserQty);
        } catch (Exception e) {
            log.error("发送领券MQ消息失败, couponId={}, userId={}", couponId, userId, e);
            rollbackRedis(couponId, userId, perUserQty);
            throw ResultCode.SYSTEM_BUSY.exception();
        }
        CouponUser couponUser = CouponUser.builder()
                .userId(userId)
                .couponId(couponId)
                .quantity(perUserQty)
                .unusedCount(perUserQty)
                .lockedCount(0)
                .usedCount(0)
                .expiredCount(0)
                .expireTime(expireTime)
                .createTime(LocalDateTime.now())
                .build();
        // 用户券列表缓存在 MQ 消费落库并提交后再清，避免旧列表被重新缓存
        return Result.success(couponUser);
    }

    /**
     * 消费用户领取优惠券异步存库
     * @param message 消息体
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncSave(CouponReceiveMessage message) {

        Long couponId = message.getCouponId();
        Long userId = message.getUserId();
        Integer quantity = message.getQuantity();

        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            throw ResultCode.COUPON_NOT_FOUND.exception();
        }
        LocalDateTime expireTime = CouponRules.resolveExpireTime(coupon);
        CouponUser couponUser = CouponUser.builder()
                .userId(userId)
                .couponId(couponId)
                .quantity(quantity)
                .unusedCount(quantity)
                .lockedCount(0)
                .usedCount(0)
                .expiredCount(0)
                .expireTime(expireTime) //补全过期时间
                .build();

        // 1. 先落用户领券记录：唯一索引 uk_user_coupon 就是幂等闸门
        try {
            couponUserMapper.insert(couponUser);
        } catch (DuplicateKeyException e) {
            // 重复投递说明已经处理过，不能再累加 receive_qty
            log.info("领券消息重复，已跳过, couponId={}, userId={}", couponId, userId);
            return;
        }

        // 2. 插入成功后再累加已领取数量（与 insert 同一事务，失败一起回滚）
        boolean isSuccess = couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                .setSql("receive_qty = receive_qty + " + quantity)
                .eq(Coupon::getId, couponId)) > 0;
        if (!isSuccess) {
            throw ResultCode.ASYNC_SAVE_FAILED.exception();
        }
        // 3. 过期加入 redis 维护
        if (CouponValidModeEnum.AFTER_RECEIVE.getCode().equals(coupon.getValidMode())) {
            couponCacheService.updateCouponUserRedisCache(couponUser);
        }
    }

    /**
     * Redis不可用时，降级到数据库领取。
     * <p>
     * Redisson 锁包在事务外面（先锁住同一张券，再开事务），事务里做
     * 「查重 + 扣名额 + 落用户券」；这三步必须同进同退，否则会出现「名额扣了、券没发」。
     */
    private Result<CouponUser> deductByDb(Coupon coupon, Long userId) {
        Long couponId = coupon.getId();
        Integer perUserQty = coupon.getPerUserQty();
        RLock lock = redissonClient.getLock(RedisKeyGenerator.couponLock(couponId));
        try {
            boolean locked = lock.tryLock(3, 10, TimeUnit.SECONDS);
            if (!locked) {
                throw ResultCode.SYSTEM_BUSY.exception();
            }

            CouponUser couponUser = transactionTemplate.execute(status -> {
                Long count = couponUserMapper.selectCount(
                        new LambdaQueryWrapper<CouponUser>()
                                .eq(CouponUser::getUserId, userId)
                                .eq(CouponUser::getCouponId, couponId)
                );
                if (count != null && count > 0) {
                    throw ResultCode.COUPON_ALREADY_RECEIVED.exception();
                }
                // 名额推进与用户券落库在同一个事务里，任何一步失败一起回滚
                int rows = couponMapper.deductStock(couponId, perUserQty);
                if (rows == 0) {
                    throw ResultCode.COUPON_STOCK_INSUFFICIENT.exception();
                }
                CouponUser cu = CouponUser.builder()
                        .userId(userId)
                        .couponId(couponId)
                        .quantity(perUserQty)
                        .unusedCount(perUserQty)
                        .lockedCount(0)
                        .usedCount(0)
                        .expiredCount(0)
                        .expireTime(CouponRules.resolveExpireTime(coupon))
                        .createTime(LocalDateTime.now())
                        .build();
                couponUserMapper.insert(cu);
                return cu;
            });

            // 缓存清理失败不应该影响已经成功的领券
            try {
                RedisConnector.delete(RedisKeyGenerator.couponUserList(userId));
            } catch (Exception e) {
                log.warn("清理用户券列表缓存失败, userId={}", userId, e);
            }
            return Result.success(couponUser);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("DB降级领取被中断, couponId={}, userId={}", couponId, userId, e);
            throw ResultCode.SYSTEM_BUSY.exception();
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * MQ发送失败时回滚Redis：把预扣的领取数量、已领取用户一起退回去
     */
    private void rollbackRedis(Long couponId, Long userId, Integer perUserQty) {
        String receivedKey = RedisKeyGenerator.couponReceivedKey(couponId);
        String receiveQtyKey = RedisKeyGenerator.couponReceiveQtyKey(couponId);
        try {
            // 用一段脚本保证两步同进同退：receivedKey 是 Set，不能对它做 INCR
            stringRedisTemplate.execute(
                    COUPON_ROLLBACK_SCRIPT,
                    Arrays.asList(receivedKey, receiveQtyKey),
                    String.valueOf(userId),
                    String.valueOf(perUserQty)
            );
        } catch (Exception e) {
            log.error("Redis回滚失败, couponId={}, userId={}", couponId, userId, e);
        }
    }
}
