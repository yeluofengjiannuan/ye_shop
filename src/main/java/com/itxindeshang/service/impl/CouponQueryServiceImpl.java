package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.connect.StringRedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.mapper.CouponMapper;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.pojo.enums.CouponReceiveStateEnum;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.pojo.vo.CouponActivityVO;
import com.itxindeshang.pojo.vo.CouponUserVO;
import com.itxindeshang.service.CouponQueryService;
import com.itxindeshang.service.CouponRules;
import com.itxindeshang.service.CouponUserService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 优惠券查询展示：领券中心和我的券。
 */
@Service
@Slf4j
public class CouponQueryServiceImpl implements CouponQueryService {

    @Resource
    private CopyMapper copyMapper;

    @Resource
    private CouponMapper couponMapper;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private CouponUserService couponUserService;

    @Resource
    private ObjectMapper objectMapper;

    /**
     * 查看用户优惠券列表
     */
    @Override
    public Result<List<CouponUserVO>> showCouponUserList() {
        String userId = BaseContext.getUserId();
        //查缓存
        String couponUserListKey = RedisKeyGenerator.couponUserList(Long.valueOf(userId));
        String jsonStr = StringRedisConnector.opsForValue().get(couponUserListKey);
        List<CouponUserVO> couponUserList = new ArrayList<>();
        if (StringUtils.isNotBlank(jsonStr)) {
            // TypeReference解决泛型List反序列化
            try {
                couponUserList = objectMapper.readValue(jsonStr, new TypeReference<List<CouponUserVO>>() {});
            } catch (JsonProcessingException e) {
                log.error("解析用户优惠券缓存异常,key={}", couponUserListKey, e);
                // 解析失败，置空，让程序走查库刷新缓存
                couponUserList = null;
            }
        }
        // 2. 缓存未命中，查库拼装
        if (CollectionUtils.isEmpty(couponUserList)) {
            //查库拼装(所有优惠券
            List<CouponUser> list = couponUserService.lambdaQuery().eq(CouponUser::getUserId, userId).list();
            if (CollectionUtils.isEmpty(list)) {
                return Result.success();
            }
            list = list.stream().filter(couponUser -> couponUser.getUnusedCount() > 0 || couponUser.getLockedCount() > 0).toList();
            if (CollectionUtils.isEmpty(list)) {
                return Result.success();
            }
            List<Long> couponIds = list.stream().map(CouponUser::getCouponId).distinct().toList();
            List<Coupon> couponList = couponMapper.selectList(
                    new LambdaQueryWrapper<Coupon>().in(Coupon::getId, couponIds));
            Map<Long, Coupon> couponMap = couponList.stream().collect(Collectors.toMap(Coupon::getId, coupon -> coupon));
            couponUserList = list.stream().map(couponUser -> {
                Coupon coupon = couponMap.get(couponUser.getCouponId());
                CouponUserVO vo = copyMapper.toCouponUserVO(coupon, couponUser);
                // 模板缺失时仍保留原始 couponId，便于前端和排障展示
                if (vo.getCouponId() == null) {
                    vo.setCouponId(couponUser.getCouponId());
                }
                return vo;
            }).toList();
            // 写入缓存
            try {
                String json = objectMapper.writeValueAsString(couponUserList);
                // 设置过期时间，30分钟示例
                StringRedisConnector.opsForValue().set(couponUserListKey, json, 30, TimeUnit.MINUTES);
            } catch (JsonProcessingException e) {
                log.error("写入用户优惠券缓存序列化异常,key={}", couponUserListKey, e);
            }
        }
        // usable 依赖当前时间，缓存命中后也要按当前时间重算
        enrichUsability(couponUserList);
        return Result.success(couponUserList);
    }

    /**
     * 按当前时间计算用户券是否还能用于新订单。
     * 下架券只要用户券自身未过期、还有未使用数量，就仍然可用。
     */
    void enrichUsability(List<CouponUserVO> couponUserList) {
        if (CollectionUtils.isEmpty(couponUserList)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (CouponUserVO vo : couponUserList) {
            vo.setUsable(false);
            vo.setUnusableReason(null);
            if (vo.getCouponId() == null || vo.getCouponStatus() == null) {
                vo.setUnusableReason("券模板不存在");
                continue;
            }
            if (vo.getExpireTime() != null && !vo.getExpireTime().isAfter(now)) {
                vo.setUnusableReason("已过期");
                continue;
            }
            if (vo.getUnusedCount() == null || vo.getUnusedCount() <= 0) {
                vo.setUnusableReason(vo.getLockedCount() != null && vo.getLockedCount() > 0 ? "使用中" : "已用完");
                continue;
            }
            if (CouponStatusEnum.DRAFT.equals(vo.getCouponStatus())) {
                vo.setUnusableReason("未上架");
                continue;
            }
            if (CouponStatusEnum.EXPIRED.equals(vo.getCouponStatus())) {
                vo.setUnusableReason("已过期");
                continue;
            }
            vo.setUsable(true);
        }
    }

    /**
     * 查看领券中心活动：模板列表走全局缓存，当前用户状态和实时数量每次请求计算
     */
    @Override
    public Result<List<CouponActivityVO>> showCouponActivityList() {
        String couponActivityKey = RedisKeyGenerator.couponActivity();
        List<Coupon> coupons = (List<Coupon>) RedisConnector.opsForValue().get(couponActivityKey);
        // 注意：空列表也是有效缓存，不能再用 isEmpty 判定缓存未命中
        if (coupons != null) {
            return Result.success(buildCouponActivityVOs(coupons));
        }

        String couponActivityLockKey = RedisKeyGenerator.couponActivityLock();
        RLock lock = redissonClient.getLock(couponActivityLockKey);
        try {
            boolean isLocked = lock.tryLock(5, 30, TimeUnit.SECONDS);
            if (isLocked) {
                coupons = (List<Coupon>) RedisConnector.opsForValue().get(couponActivityKey);
                if (coupons != null) {
                    return Result.success(buildCouponActivityVOs(coupons));
                }
                coupons = couponMapper.selectList(
                        new LambdaQueryWrapper<Coupon>()
                                .eq(Coupon::getStatus, CouponStatusEnum.ON_SHELF)
                                .le(Coupon::getReleaseTime, LocalDateTime.now())
                );
                if (CollectionUtils.isEmpty(coupons)) {
                    RedisConnector.opsForValue().set(couponActivityKey, Collections.emptyList(), 5, TimeUnit.MINUTES);
                    return Result.success(Collections.emptyList());
                }
                RedisConnector.opsForValue().set(couponActivityKey, coupons, 30, TimeUnit.MINUTES);
                return Result.success(buildCouponActivityVOs(coupons));
            }
            Thread.sleep(50);
            coupons = (List<Coupon>) RedisConnector.opsForValue().get(couponActivityKey);
            if (coupons != null) {
                return Result.success(buildCouponActivityVOs(coupons));
            }
            // 没抢到缓存重建锁，但缓存仍为空：让前端重试，不把 5012 配置错误抛给用户
            throw ResultCode.SYSTEM_BUSY.exception();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(
                    ResultCode.LOCK_ERROR.getCode(),
                    ResultCode.LOCK_ERROR.getMessage(),
                    ResultCode.LOCK_ERROR.getDetail(),
                    e
            );
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 把缓存中的券模板组装成当前用户的领券中心视图。
     */
    private List<CouponActivityVO> buildCouponActivityVOs(List<Coupon> coupons) {
        if (CollectionUtils.isEmpty(coupons)) {
            return Collections.emptyList();
        }
        LocalDateTime now = LocalDateTime.now();
        UserInfo userInfo = BaseContext.getUserInfo();
        String userId = userInfo == null ? null : userInfo.getId();
        Long userIdLong = null;
        if (StringUtils.isNotBlank(userId)) {
            try {
                userIdLong = Long.valueOf(userId);
            } catch (NumberFormatException e) {
                log.warn("领券中心用户ID非法, userId={}", userId);
            }
        }

        // 以缓存里的券为准，但仍过滤掉下架/过期状态和未到发行时间的脏缓存
        List<Coupon> visible = coupons.stream()
                .filter(coupon -> CouponStatusEnum.ON_SHELF.equals(coupon.getStatus()))
                .filter(coupon -> coupon.getReleaseTime() == null || !now.isBefore(coupon.getReleaseTime()))
                .toList();
        if (visible.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> couponIds = visible.stream().map(Coupon::getId).toList();
        Set<Long> claimedIds = Collections.emptySet();
        // 查询当前用户已领取的券ID
        if (userIdLong != null) {
            claimedIds = couponUserService.lambdaQuery()
                    .eq(CouponUser::getUserId, userIdLong)
                    .in(CouponUser::getCouponId, couponIds)
                    .select(CouponUser::getCouponId)
                    .list()
                    .stream()
                    .map(CouponUser::getCouponId)
                    .collect(Collectors.toSet());
        }
        //
        List<String> receiveQtyKeys = visible.stream()
                .map(coupon -> RedisKeyGenerator.couponReceiveQtyKey(coupon.getId()))
                .toList();
        List<String> redisReceiveQtyValues = null;
        try {
            // 从 Redis 中批量获取领取计数
            redisReceiveQtyValues = stringRedisTemplate.opsForValue().multiGet(receiveQtyKeys);
        } catch (Exception e) {
            log.warn("查询领券中心 Redis 领取计数失败，回退数据库计数", e);
        }
        // 组装视图
        List<CouponActivityVO> result = new ArrayList<>(visible.size());
        for (int i = 0; i < visible.size(); i++) {
            Coupon coupon = visible.get(i);
            int dbReceiveQty = coupon.getReceiveQty() == null ? 0 : coupon.getReceiveQty();
            int redisReceiveQty = dbReceiveQty;
            // 从 Redis 中获取领取计数
            if (redisReceiveQtyValues != null && i < redisReceiveQtyValues.size()) {
                String value = redisReceiveQtyValues.get(i);
                if (StringUtils.isNotBlank(value)) {
                    try {
                        redisReceiveQty = Math.max(dbReceiveQty, Integer.parseInt(value));
                    } catch (NumberFormatException e) {
                        log.warn("领券中心 Redis 领取计数非法, couponId={}, value={}", coupon.getId(), value);
                    }
                }
            }
            int totalQty = coupon.getTotalQty() == null ? 0 : coupon.getTotalQty();
            int remainingQty = Math.max(totalQty - redisReceiveQty, 0);

            boolean claimed = claimedIds.contains(coupon.getId());
            boolean processing = false;
            // 查询是否正在处理领取该券
            if (!claimed && StringUtils.isNotBlank(userId)) {
                try {
                    processing = Boolean.TRUE.equals(stringRedisTemplate.opsForSet()
                            .isMember(RedisKeyGenerator.couponReceivedKey(coupon.getId()), userId));
                } catch (Exception e) {
                    log.warn("查询领券中心 Redis 已领取集合失败, couponId={}, userId={}", coupon.getId(), userId, e);
                }
            }

            CouponReceiveStateEnum state = CouponRules.resolveReceiveState(
                    coupon, userInfo, claimed, processing, remainingQty, now);
            CouponActivityVO vo = copyMapper.couponToCouponActivityVO(coupon);
            vo.setReceiveQty(redisReceiveQty);
            vo.setRemainingQty(remainingQty);
            vo.setReceiveState(state);
            vo.setCanReceive(CouponReceiveStateEnum.AVAILABLE == state);
            result.add(vo);
        }
        return result;
    }
}
