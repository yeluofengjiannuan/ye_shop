package com.itxindeshang.job.schedule;

import com.itxindeshang.job.constant.common.JobCommonConstant;
import com.itxindeshang.job.constant.schedule.JobScheduleConstant;
import com.itxindeshang.job.sync.product.impl.SyncProductFromEsToRedisServiceImpl;
import com.itxindeshang.service.ProductEsSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutorSyncHotProductCacheTask {

    private final SyncProductFromEsToRedisServiceImpl syncProductFromEsToRedisServiceImpl;

    private final ThreadPoolTaskExecutor executorSchedulerCommon;

    private final ProductEsSyncService productEsSyncService;

    private static final String BUSINESS = "同步热门商品数据定时任务执行";

//    @Scheduled(cron = "0 0 0/12 * * ?")
    @Scheduled(cron = "0 0/5 * * * ?")//每 5 分钟执行一次
    public void syncHotProductRedisCache() {
        executorSchedulerCommon.execute(()->{
            log.info(JobScheduleConstant.PREFIX_SCHEDULED_EXECUTOR_TASK
                            + BUSINESS
                            + JobCommonConstant.THREAD_NAME + "{}"
                            + JobCommonConstant.THREAD_ID + "{}"
                    , Thread.currentThread().getName()
                    , Thread.currentThread().getId());
            // 索引不健康（缺失/空）就先自动重建，健康时只多一次探测
            productEsSyncService.ensureIndexHealthy();
            syncProductFromEsToRedisServiceImpl.syncHotProductCache();
        });
    }
}
