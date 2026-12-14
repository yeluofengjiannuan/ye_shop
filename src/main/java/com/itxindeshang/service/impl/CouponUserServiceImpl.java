package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.mapper.CouponUserMapper;
import com.itxindeshang.pojo.entity.CouponUser;
import com.itxindeshang.service.CouponUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Service
@Slf4j
public class CouponUserServiceImpl extends ServiceImpl<CouponUserMapper, CouponUser> implements CouponUserService {

    /**
     * 到期更新条件：确实过期 + 还有未使用数量
     * 两条 SQL 必须完全一致，否则“查出来的用户”和“真正被更新的用户”会对不上
     */
    private static final String EXPIRE_SQL = "expired_count = expired_count + unused_count, unused_count = 0";

    @Override
    public boolean expireByCouponId(Long couponId) {
        LocalDateTime now = LocalDateTime.now();

        // 1. 先查出会被更新的用户，更新完成后要清他们的列表缓存
        List<Long> userIds = lambdaQuery()
                .select(CouponUser::getUserId)
                .eq(CouponUser::getCouponId, couponId)
                .le(CouponUser::getExpireTime, now)
                .gt(CouponUser::getUnusedCount, 0)
                .list()
                .stream()
                .map(CouponUser::getUserId)
                .distinct()
                .toList();
        if (userIds.isEmpty()) {
            return false;
        }

        // 2. 置为已过期
        boolean updated = lambdaUpdate()
                .setSql(EXPIRE_SQL)
                .eq(CouponUser::getCouponId, couponId)
                .le(CouponUser::getExpireTime, now)
                .gt(CouponUser::getUnusedCount, 0)
                .update();

        // 3. 清缓存：否则这些用户的“我的优惠券”最长 30 分钟仍显示券可用
        evictUserListCache(userIds);
        return updated;
    }

    @Override
    public boolean expireById(Long couponUserId) {
        CouponUser couponUser = getById(couponUserId);
        if (couponUser == null) {
            log.warn("用户券不存在，跳过过期处理，couponUserId={}", couponUserId);
            return false;
        }
        boolean updated = lambdaUpdate()
                .setSql(EXPIRE_SQL)
                .eq(CouponUser::getId, couponUserId)
                .update();
        evictUserListCache(List.of(couponUser.getUserId()));
        return updated;
    }

    @Override
    public void evictUserListCache(Long userId) {
        if (userId == null) {
            return;
        }
        evictUserListCache(List.of(userId));
    }

    @Override
    public void evictUserListCacheByCouponId(Long couponId) {
        if (couponId == null) {
            return;
        }
        List<Long> userIds = lambdaQuery()
                .select(CouponUser::getUserId)
                .eq(CouponUser::getCouponId, couponId)
                .list()
                .stream()
                .map(CouponUser::getUserId)
                .distinct()
                .toList();
        evictUserListCache(userIds);
    }

    /**
     * 批量删除这些用户的“我的优惠券”列表缓存（用 pipeline，避免逐个往返）
     */
    private void evictUserListCache(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        RedisConnector.executePipelined(new SessionCallback<>() {
            @Override
            public <K, V> Object execute(RedisOperations<K, V> operations) {
                for (Long userId : userIds) {
                    operations.delete((K) RedisKeyGenerator.couponUserList(userId));
                }
                return null;
            }
        });
    }
}
