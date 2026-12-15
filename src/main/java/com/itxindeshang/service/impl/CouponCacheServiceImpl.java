package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.ArrayUtils;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.mapper.CouponMapper;
import com.itxindeshang.mapper.CouponUserMapper;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.pojo.enums.CouponValidModeEnum;
import com.itxindeshang.service.CouponCacheService;
import com.itxindeshang.service.CouponUserService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.lang.Nullable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 优惠券缓存维护：模板详情、过期 ZSet、领取计数恢复。
 */
@Service
@Slf4j
public class CouponCacheServiceImpl implements CouponCacheService {

    @Resource
    private CouponMapper couponMapper;

    @Resource
    private CouponUserMapper couponUserMapper;

    @Resource
    private CouponUserService couponUserService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    // =============================================
    // 定时恢复对账
    // =============================================
    @Scheduled(fixedDelay = 300000)
    public void checkRedisAndRecover() {
        try {
            //探测是否存活
            stringRedisTemplate.opsForValue().get("health:check");
        } catch (Exception e) {
            log.warn("Redis不可用，跳过恢复");
            return;
        }

        List<Coupon> activeCoupons = couponMapper.selectActiveCoupons();
        for (Coupon coupon : activeCoupons) {
            try {
                recoverCouponCounter(coupon.getId());
            } catch (Exception e) {
                log.error("恢复优惠券失败, couponId={}", coupon.getId(), e);
            }
        }

        // 下架券的已发券仍会过期，到期 ZSet 和模板详情不能只恢复在架券
        List<Coupon> shelfCoupons = couponMapper.selectShelfCoupons();
        try {
            warmCouponDetailCache(shelfCoupons);
            updateCouponExpiryCaches(shelfCoupons);
        } catch (Exception e) {
            log.error("恢复优惠券模板/过期缓存失败", e);
        }
    }

    // =============================================
    // 恢复单个优惠券（对账修正 / 上架预热）
    // =============================================
    @Override
    public void recoverCouponCounter(Long couponId) {
        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            return;
        }
        String stockKey = RedisKeyGenerator.couponStockKey(couponId);
        String receivedKey = RedisKeyGenerator.couponReceivedKey(couponId);
        String receiveQtyKey = RedisKeyGenerator.couponReceiveQtyKey(couponId);

        int dbReceiveQty = coupon.getReceiveQty() == null ? 0 : coupon.getReceiveQty();

        // ===== 第二步：读 Redis 当前值，只升不降 =====
        // Redis 的 receiveQty 可能包含尚未落库的在途 MQ 预扣；不能直接降回 DB 值，
        // 否则会多放名额。失败消息按约定人工清理，不在这里自动回退。
        String currentReceiveQtyStr = stringRedisTemplate.opsForValue().get(receiveQtyKey);
        int redisReceiveQty = currentReceiveQtyStr != null ? Integer.parseInt(currentReceiveQtyStr) : 0;
        int recoveredReceiveQty = Math.max(redisReceiveQty, dbReceiveQty);
        if (currentReceiveQtyStr == null || redisReceiveQty != recoveredReceiveQty) {
            log.warn("库存receiveQty偏差修正, couponId={}, redis当前={}, DB={}, 恢复为={}",
                    couponId, currentReceiveQtyStr, dbReceiveQty, recoveredReceiveQty);
            stringRedisTemplate.opsForValue().set(receiveQtyKey, String.valueOf(recoveredReceiveQty));
        }
        // ===== 第三步：重建已领取用户集合
        List<CouponUser> receivedUsers = couponUserMapper.selectList(
                new LambdaQueryWrapper<CouponUser>()
                        .eq(CouponUser::getCouponId, couponId)
                        .select(CouponUser::getUserId)
        );
        Set<String> members = stringRedisTemplate.opsForSet().members(receivedKey);
        if (!CollectionUtils.isEmpty(members)) {
            String[] userIds = receivedUsers.stream()
                    .map(CouponUser::getUserId)
                    .map(String::valueOf)
                    .filter(receivedUser -> !members.contains(receivedUser))
                    .toArray(String[]::new);
            if (ArrayUtils.isNotEmpty(userIds)) {
                stringRedisTemplate.opsForSet().add(receivedKey, userIds);
            }
        } else {
            if (receivedUsers != null && !receivedUsers.isEmpty()) {
                // TODO: 数据量大时改为分批查询写入
                String[] userIds = receivedUsers.stream()
                        .map(CouponUser::getUserId)
                        .map(String::valueOf)
                        .toArray(String[]::new);
                if (ArrayUtils.isNotEmpty(userIds)) {
                    stringRedisTemplate.opsForSet().add(receivedKey, userIds);
                }
            }
        }
        // ===== 第四步：设置 TTL =====
        long ttl = 0;
        if (coupon.getValidMode() == 1) {
            ttl = calculateTtl(coupon);
        }
        if (ttl > 0) {
            stringRedisTemplate.expire(stockKey, ttl, TimeUnit.SECONDS);
            stringRedisTemplate.expire(receivedKey, ttl, TimeUnit.SECONDS);
        }
        stringRedisTemplate.opsForValue().setIfAbsent(stockKey, String.valueOf(coupon.getTotalQty()));
        log.info("Redis恢复完成, couponId={}, dbReceiveQty={}, recoveredReceiveQty={}",
                couponId, dbReceiveQty, recoveredReceiveQty);
    }

    // =============================================
    // 计算优惠券剩余有效时间（秒）
    // =============================================
    private long calculateTtl(Coupon coupon) {
        long endTimestamp = coupon.getValidEnd().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long now = System.currentTimeMillis();
        return Math.max((endTimestamp - now) / 1000, 0);
    }

    /**
     * 初始化更新购物券缓存
     */
    @Override
    public void updateCouponRedisCache() {
        // 下架券的已发券仍可用/仍需过期，模板详情和过期 ZSet 要覆盖上架 + 下架
        List<Coupon> couponList = couponMapper.selectList(
                new LambdaQueryWrapper<Coupon>()
                        .in(Coupon::getStatus,
                                CouponStatusEnum.ON_SHELF.getCode(),
                                CouponStatusEnum.OFF_SHELF.getCode())
        );
        warmCouponDetailCache(couponList);
        updateCouponExpiryCaches(couponList);
    }

    /**
     * 批量写模板详情缓存（上架 + 下架券都写，下架券的已发券仍要能下单）
     */
    private void warmCouponDetailCache(List<Coupon> couponList) {
        if (CollectionUtils.isEmpty(couponList)) {
            return;
        }
        RedisConnector.executePipelined(new SessionCallback<>() {
            @Override
            public <K, V> Object execute(@Nullable RedisOperations<K, V> operations) throws DataAccessException {
                for (Coupon coupon : couponList) {
                    RedisConnector.setHashObject(RedisKeyGenerator.couponDetail(coupon.getId()), coupon);
                }
                return null;
            }
        });
    }

    /**
     * 重建模板级/用户券级过期 ZSet；上架和下架券都要覆盖
     */
    @Override
    public void updateCouponExpiryCaches(List<Coupon> couponList) {
        if (CollectionUtils.isEmpty(couponList)) {
            return;
        }
        List<Coupon> couponFixedTimeList = couponList.stream()
                .filter(coupon -> Objects.equals(coupon.getValidMode(), CouponValidModeEnum.FIXED_TIME.getCode()))
                .toList();
        updateCouponFixedTimeListCache(couponFixedTimeList);

        List<Coupon> couponAfterReceiveList = couponList.stream()
                .filter(coupon -> Objects.equals(coupon.getValidMode(), CouponValidModeEnum.AFTER_RECEIVE.getCode()))
                .toList();
        updateAfterReceiveListCache(couponAfterReceiveList);
    }

    /**
     * 更新固定时间优惠券缓存
     * 维护 ZSet 存储优惠券id 监控状态变化 , 维护 Set存储用户 id
     * @param couponList 固定时间优惠券列表
     */
    private void updateCouponFixedTimeListCache(List<Coupon> couponList) {
        if (couponList == null || couponList.isEmpty()) {
            return;
        }
        for (Coupon coupon : couponList) {
            LocalDateTime validStart = coupon.getValidStart();
            LocalDateTime validEnd = coupon.getValidEnd();
            if (validStart == null || validEnd == null) {
                continue;
            }
            LocalDateTime now = LocalDateTime.now();
            Long couponId = coupon.getId();
            if (now.isBefore(validStart)) {
                long timestamp = validStart.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                String key = RedisKeyGenerator.couponFixedTimeUnBeginZSet();
                RedisConnector.opsForZSet().add(key, couponId, timestamp);
            } else if (!now.isBefore(validStart) && now.isBefore(validEnd)) {
                long timestamp = validEnd.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                String key = RedisKeyGenerator.couponFixedTimeInProgressZSet();
                RedisConnector.opsForZSet().add(key, couponId, timestamp);
            }
        }
    }

    /**
     * 更新领劵后 N 天 优惠券缓存
     * 维护 ZSet (其中存储 couponUserId)监控状态变化 和 Set 存储用户 id
     * @param couponList 领券后 N 天优惠券列表
     */
    private void updateAfterReceiveListCache(List<Coupon> couponList) {
        List<Long> couponIdList = couponList.stream().map(Coupon::getId).collect(Collectors.toList());
        if (CollectionUtils.isEmpty(couponIdList)) {
            return;
        }
        Map<Long, List<CouponUser>> couponUserMap = couponUserService.lambdaQuery()
                .in(CouponUser::getCouponId, couponIdList).list()
                .stream().collect(Collectors.groupingBy(CouponUser::getCouponId));

        RedisConnector.executePipelined(new SessionCallback<>() {
            @Override
            public <K, V> Object execute(@Nullable RedisOperations<K, V> operations) throws DataAccessException {
                for (Coupon coupon : couponList) {
                    List<CouponUser> couponUserList = couponUserMap.get(coupon.getId());
                    if (couponUserList == null) {
                        continue;
                    }
                    couponUserList.forEach(couponUser -> {
                        Long couponUserId = couponUser.getId();
                        LocalDateTime now = LocalDateTime.now();
                        LocalDateTime end = couponUser.getExpireTime();
                        if (now.isBefore(end)) {
                            String key = RedisKeyGenerator.couponAfterReceiveTimeInProgressZSet();
                            long timestamp = end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                            RedisConnector.opsForZSet().add(key, couponUserId, timestamp);
                        }
                    });
                }
                return null;
            }
        });
    }

    /**
     * 更新 N 天后过期的优惠券的 ZSet 缓存 其中存储couponUserId
     * @param couponUser 用户持有的优惠券
     */
    @Override
    public void updateCouponUserRedisCache(CouponUser couponUser) {
        Long couponUserId = couponUser.getId();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime end = couponUser.getExpireTime();
        if (now.isBefore(end)) {
            String key = RedisKeyGenerator.couponAfterReceiveTimeInProgressZSet();
            long timestamp = end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            RedisConnector.opsForZSet().add(key, couponUserId, timestamp);
        }
    }
}
