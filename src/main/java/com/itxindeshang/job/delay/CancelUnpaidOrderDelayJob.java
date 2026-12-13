package com.itxindeshang.job.delay;

import com.itxindeshang.infrastructure.redis.properties.RedisCacheTtlProperties;
import com.itxindeshang.service.OrderCancelService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RDelayedQueue;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class CancelUnpaidOrderDelayJob {

    private static final String BLOCKING_QUEUE_NAME = "cancelUnpaidOrderBlockingQueue";
    private static final String ORDER_CANCEL_REASON = "订单超时未支付，自动取消";

    /**
     * 空闲时每次 poll 的等待秒数
     * <p>
     * 取值要小：停机时循环最多再转一圈就能退出，不用去中断正在等 Redis 的线程。
     */
    private static final long POLL_TIMEOUT_SECONDS = 1L;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private RedisCacheTtlProperties redisCacheTtlProperties;

    @Resource
    private OrderCancelService orderCancelService;

    /**
     * 消费者线程由线程池提供，不要自己 new Thread：
     * 裸线程不受线程池的停机流程管理，池子等待任务完成时会一直等下去
     */
    @Qualifier("cancelUnpaidOrderExecutor")
    @Resource
    private Executor cancelUnpaidOrderExecutor;

    private RBlockingQueue<String> blockingQueue;

    private RDelayedQueue<String> delayedQueue;

    /**
     * 停机开关：消费循环靠它退出，而不是靠中断 Redisson 的阻塞调用
     */
    private volatile boolean running = false;

    @PostConstruct
    private void init() {
        this.blockingQueue = redissonClient.getBlockingQueue(BLOCKING_QUEUE_NAME);
        this.delayedQueue = redissonClient.getDelayedQueue(this.blockingQueue);
    }

    public void setUnpaidOrderNoToDelayQueue(String orderNO) {
        log.info("order:{},添加延迟任务成功", orderNO);
        delayedQueue.remove(orderNO);

        long orderTtl = redisCacheTtlProperties.getOrderTtl();
        //订单取消时间
        delayedQueue.offer(orderNO, orderTtl, TimeUnit.SECONDS);
    }

    public void setPaidOrderNoToCancelDelayQueue(String orderNo) {
        delayedQueue.remove(orderNo);
    }

    /**
     * 启动消费者
     * <p>
     * 用 ApplicationReadyEvent 而不是 @PostConstruct：容器完全就绪后再开始消费，
     * 启动阶段不会抢在其它 bean 之前跑业务。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void startConsumer() {
        running = true;
        cancelUnpaidOrderExecutor.execute(this::consume);
        log.info("订单超时取消消费者线程已启动");
    }

    /**
     * 消费循环
     * <p>
     * 用带超时的 poll 而不是 take：take 会一直阻塞在 Redis 上，停机只能靠中断，
     * 而中断 Redisson 的阻塞调用会连带刷出一批异常日志。poll 让循环每秒自己检查
     * 一次 running，停机时自然退出，池子也就不用干等。
     */
    private void consume() {
        log.info("订单超时取消消费者开始工作，线程={}", Thread.currentThread().getName());
        while (running) {
            try {
                String orderNo = blockingQueue.poll(POLL_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                if (orderNo == null) {
                    continue;
                }
                log.info("从延迟队列取到消息: {}", orderNo);
                // 调用公共取消方法
                cancelOrder(orderNo, ORDER_CANCEL_REASON);
            } catch (InterruptedException e) {
                log.warn("处理订单支付超时消费者线程被中断，停止运行");
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("处理订单支付超时任务时发生异常: ", e);
            }
        }
        log.info("订单超时取消消费者已停止");
    }

    /**
     * 优雅停机：先让循环退出，池子的 destroy 随后才关
     */
    @PreDestroy
    public void stopConsumer() {
        running = false;
        log.info("订单超时取消消费者收到停止信号");
    }

    /**
     * 公共取消方法：超时取消、用户主动取消都走这里
     * <p>
     * 状态、库存、优惠券、商品同步任务由 OrderCancelService 在同一个事务里完成，
     * 这里只负责延迟队列和缓存清理。
     */
    public void cancelOrder(String orderNo, String reason) {
        // 1. 先移除延迟队列任务（防止重复触发）
        delayedQueue.remove(orderNo);
        boolean cancelled = orderCancelService.cancelAndRestore(orderNo, reason);
        if (!cancelled) {
            log.info("订单 {} 无需取消（可能已支付、已取消或不存在），跳过", orderNo);
            return;
        }
        log.info("订单取消成功，orderNo: {}, reason: {}", orderNo, reason);
    }
}
