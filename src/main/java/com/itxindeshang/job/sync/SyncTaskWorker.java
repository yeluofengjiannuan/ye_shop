package com.itxindeshang.job.sync;

import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.service.SyncTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 派生数据同步 worker：每 5 秒扫一次本地消息表
 * <p>
 * 用 Redis 锁保证同一时刻只有一个实例在跑；拿不到锁说明上一轮还没结束，直接跳过。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SyncTaskWorker {

    private final SyncTaskService syncTaskService;

    private final RedissonClient redissonClient;

    @Scheduled(fixedDelay = 5000)
    public void consume() {
        RLock lock = redissonClient.getLock(RedisKeyGenerator.lockSyncTask());
        boolean locked = false;
        try {
            locked = lock.tryLock();
            if (!locked) {
                return;
            }
            syncTaskService.processDueTasks();
        } catch (Exception e) {
            log.error("同步任务 worker 执行异常", e);
        } finally {
            if (locked && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
