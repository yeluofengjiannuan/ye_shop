package com.itxindeshang.job.delay;

import com.itxindeshang.infrastructure.mq.constant.coupon.MqCouponConstant;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.connect.StringRedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.service.CouponService;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;


@Slf4j
@Component
public class CouponUseStatusChangeListener {

    // 注入自定义的线程池，专门用于跑这几个轮询任务，避免阻塞主业务线程
    @Qualifier("couponStatusChangeListenerExecutor")
    @Resource
    private Executor threadPool;

    // Redisson 客户端，用于获取分布式锁，保证集群环境下只有一个节点在执行轮询
    @Resource
    private RedissonClient redissonClient;


    @Resource
    private RocketMQTemplate rocketMQTemplate;

    @Resource
    private CouponService couponService;


    private volatile boolean running = true;

    // 同一条任务最多失败几次，超过后移入死信集合，避免毒任务一直堵在队头
    //死信目前没设计重试，只能人工处理
    private static final int MAX_RETRY_TIMES = 5;


    /**
     * 项目启动自动开启监听线程
     */
    @EventListener(ApplicationReadyEvent.class)
    public void startListen() {
        //TODO：写个线程允许查看存在的活动但未开始领取的，开启时间就让其可以领取
        threadPool.execute(() -> loopListen(RedisKeyGenerator.couponFixedTimeUnBeginZSet()));
        threadPool.execute(() -> loopListen(RedisKeyGenerator.couponFixedTimeInProgressZSet()));
        threadPool.execute(() -> loopListen(RedisKeyGenerator.couponAfterReceiveTimeInProgressZSet()));
        threadPool.execute(()->loopListen(RedisKeyGenerator.couponActivityUnBeginZSet()));
        running = true;
        log.info("优惠券过期监听任务 running = {}", running);
    }

    /**
     * 核心阻塞轮询
     */
    private void loopListen(String zSetKey) {
        while (running) {
            RLock lock = null;
            Long currentTaskId = null;
            try {
                // 1. 获取分布式锁，保证集群环境下同一个 ZSet 只有一个线程在跑
                // 不指定 leaseTime：交给 Redisson 看门狗每 10 秒续期一次，
                // 业务处理（Redis 调用 + 发 MQ）慢于 5 秒时锁也不会提前失效被别的节点抢走
                lock = redissonClient.getLock(getLockKey(zSetKey));
                boolean lockOk = lock.tryLock(0, TimeUnit.SECONDS);
                if (!lockOk) {
                    // 没抢到锁，说明其他节点在处理，休眠 1 秒后继续尝试
                    sleep(1000);
                    continue;
                }

                long now = System.currentTimeMillis();
                //查询最早一条已过期任务
                Set<Object> taskSet = RedisConnector.opsForZSet()
                        .rangeByScore(zSetKey, 0, now, 0, 1);
                if (Objects.isNull(taskSet) || taskSet.isEmpty()) {
                    // 没有到期任务时降低轮询频率：4 个监听线程共用同一个 Redis，
                    // 50ms 会让空闲期产生约 250 次/秒的 Redis 调用（lock + zrange + unlock）。
                    // 过期最多延迟 500ms，对优惠券业务可以接受。
                    sleep(500);
                    continue;
                }
                Object taskObj = taskSet.toArray()[0];
                String taskId = taskObj.toString();
                try {
                    currentTaskId = Long.valueOf(taskId);
                } catch (NumberFormatException e) {
                    // 脏数据：不是数字的成员永远无法解析，用原对象移除，避免死循环
                    log.error("延迟任务 id 非法，移除: {}", taskId);
                    RedisConnector.opsForZSet().remove(zSetKey, taskObj);
                    continue;
                }
                // 4. 执行具体的业务过期逻辑（移动 Redis 状态 + 发送 MQ 消息）
                doExpireBiz(currentTaskId, zSetKey);
                // 5. 处理完成后，从 ZSet 中移除该任务
                // 注意：成员写入时是 Long，这里必须用 Long 移除，
                // 用 String 会被序列化成 "999999"，和库里的 999999 匹配不上，任务会被反复处理
                RedisConnector.opsForZSet().remove(zSetKey, currentTaskId);
                clearTaskRetry(zSetKey, currentTaskId);

            } catch (InterruptedException e) {
                log.warn("监听线程被中断，即将退出");
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("延迟任务监听异常", e);
                // 失败的任务保留在 ZSet 里重试；超过上限转入死信，避免堵住后面的任务
                if (currentTaskId != null) {
                    handleTaskFailure(zSetKey, currentTaskId);
                }
                // 发生异常休眠 200ms，避免死循环疯狂报错
                sleep(200);
            } finally {
                unlock(lock);
            }
        }
    }

    /**
     * 任务处理失败：累计重试次数，达到上限后移入死信集合并从原 ZSet 移除，
     * 否则一条永远失败的任务会一直卡在队头，后面的任务全部饿死。
     */
    private void handleTaskFailure(String zSetKey, Long taskId) {
        String retryKey = RedisKeyGenerator.couponTaskRetryKey();
        String field = zSetKey + "|" + taskId;
        try {
            Long times = StringRedisConnector.opsForHash().increment(retryKey, field, 1);
            if (times != null && times == 1L) {
                StringRedisConnector.expire(retryKey, 1, TimeUnit.DAYS);
            }
            if (times != null && times >= MAX_RETRY_TIMES) {
                RedisConnector.opsForZSet().add(
                        RedisKeyGenerator.couponTaskDeadLetterZSet(), field, System.currentTimeMillis());
                StringRedisConnector.opsForHash().delete(retryKey, field);
                RedisConnector.opsForZSet().remove(zSetKey, taskId);
                log.error("延迟任务重试 {} 次仍失败，已移入死信: zSetKey={}, taskId={}", times, zSetKey, taskId);
            }
        } catch (Exception e) {
            // 计数或转移失败不能把监听循环带崩
            log.warn("延迟任务失败处理异常: {}", e.getMessage());
        }
    }

    /**
     * 任务处理成功后清掉重试计数
     */
    private void clearTaskRetry(String zSetKey, Long taskId) {
        try {
            StringRedisConnector.opsForHash()
                    .delete(RedisKeyGenerator.couponTaskRetryKey(), zSetKey + "|" + taskId);
        } catch (Exception e) {
            log.warn("清理延迟任务重试次数失败: {}", e.getMessage());
        }
    }

    /**
     * 业务过期逻辑
     * 移动优惠券缓存的id set
     * 使用 rocketMQ 通知
     */
    private void doExpireBiz(Long taskId, String zSetKey) {
        log.info("执行过期任务 taskId:{}", taskId);
        Long couponId = taskId;
        Long couponUserId = taskId;
        //固定时间过期优惠券  未开始->未用
        if (zSetKey.equals(RedisKeyGenerator.couponFixedTimeUnBeginZSet())) {
            String couponDetailListKey = RedisKeyGenerator.couponDetail(couponId);
            Coupon coupon = RedisConnector.getHashObject(couponDetailListKey, Coupon.class);
            if (coupon == null || coupon.getValidEnd() == null) {
                // 数据不完整无法排下一个状态，直接返回，由 loopListen 统一移除
                log.error("优惠券数据不完整，跳过: couponId={}", couponId);
                return;
            }
            //这时候优惠券允许使用
            String zsetKey =RedisKeyGenerator.couponFixedTimeInProgressZSet();
            long endTimestamp = coupon.getValidEnd().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            RedisConnector.opsForZSet().add(zsetKey, couponId, endTimestamp);
            return;
        }

        //固定时间优惠券 未用->已过期
        if (zSetKey.equals(RedisKeyGenerator.couponFixedTimeInProgressZSet())) {
            //删除缓存，库由 MQ 消费者处理
            //重建活动列表
            RedisConnector.delete(RedisKeyGenerator.couponActivity());
            //删除detail
            RedisConnector.delete(RedisKeyGenerator.couponDetail(couponId));
            //删除receiveQty
            RedisConnector.delete(RedisKeyGenerator.couponReceiveQtyKey(couponId));
            //删除received
            RedisConnector.delete(RedisKeyGenerator.couponReceivedKey(couponId));
            //删除相关pendingKey
            RedisConnector.delete(RedisKeyGenerator.couponPendingKey(couponId));
            RedisConnector.delete(RedisKeyGenerator.couponUnablePendingKey(couponId));
            rocketMQTemplate.convertAndSend(MqCouponConstant.TOPIC_COUPON+":"+MqCouponConstant.TAG_FIXED_TIME,couponId);
            return;
        }
        // 领券后 N 天优惠券 未用->过期
        if (zSetKey.equals(RedisKeyGenerator.couponAfterReceiveTimeInProgressZSet())) {
            rocketMQTemplate.convertAndSend(MqCouponConstant.TOPIC_COUPON+":"+MqCouponConstant.TAG_AFTER_RECEIVE,couponUserId);
            return;
        }
        //活动未发放->活动上线
        //FIXME：这里的key名称可以修改为zSet后缀的
        if (zSetKey.equals(RedisKeyGenerator.couponActivityUnBeginZSet())) {
            //拿到coupon类型
            String couponDetailListKey = RedisKeyGenerator.couponDetail(couponId);
            Coupon coupon = RedisConnector.getHashObject(couponDetailListKey, Coupon.class);
            if (coupon == null) {
                // 数据不完整无法预热，直接返回，由 loopListen 统一移除
                //FIXME：我也不知道什么情况会==null
                return;
            }
            //上线活动预热,清空couponActivity后续查询会自己填充的
            RedisConnector.delete(RedisKeyGenerator.couponActivity());
            //预热领取计数：总发行量 / 已领取数量 / 已领取用户集合，不能只写 stock，
            //否则下架时被清掉的 receiveQty、received 会从 0 开始
            couponService.recoverCouponCounter(couponId);
        }
    }

    /**
     * 服务关闭
     */
    @PreDestroy
    public void stopListen() {
        running = false;
        log.info("Redis 延迟任务监听已停止");
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
        }
    }

    private void unlock(RLock lock) {
        if (lock == null) {
            return;
        }
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (Exception e) {
            // 该方法在 finally 中调用，异常绝不能抛出去：
            // 一旦抛出会终止 loopListen，对应 ZSet 的监听就永久停了。
            // isHeldByCurrentThread() 与 unlock() 不是原子的，Redis 抖动时仍可能在两步之间丢锁。
            log.warn("释放优惠券监听锁失败，忽略: {}", e.getMessage());
        }
    }

    /**
     * @param key 传入 ZSet 的 key
     * @return 锁对象字符串
     */
    private String getLockKey(String key) {
        return "lock:" + key;
    }

}
