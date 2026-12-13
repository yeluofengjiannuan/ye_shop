package com.itxindeshang.infrastructure.thread.threadpoolconfig;

import com.itxindeshang.infrastructure.thread.threadpoolconstant.ThreadPoolConstant;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class
CancelUnpaidOrderThreadPoolConfig {

    private static final String THREAD_POOL_NAME ="cancelUnpaidOrder";

    @Bean(name = "cancelUnpaidOrderExecutor")
    public ThreadPoolTaskExecutor cancelUnpaidOrderThreadPoolConfig() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        // 只有一条消费循环，1 个线程就够；开 5 个只是白占内存
        executor.setCorePoolSize(1);          // 核心线程数
        executor.setMaxPoolSize(1);           // 最大线程数
        executor.setQueueCapacity(1);         // 任务队列容量
        executor.setKeepAliveSeconds(60);     // 空闲线程存活时间
        executor.setThreadNamePrefix(ThreadPoolConstant.PREFIX_BUSINESS_THREAD+THREAD_POOL_NAME); // 线程名前缀
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy()); // 拒绝策略(让提交线程执行)
        executor.setWaitForTasksToCompleteOnShutdown(true); // 关闭时等待任务完成（消费循环会在 @PreDestroy 后 1 秒内退出）
        executor.setAwaitTerminationSeconds(10); // 最大等待时间：留一点给正在跑的取消事务，不要像原来那样等 120 秒

        // 初始化线程池
        executor.initialize();
        return executor;
    }

}
