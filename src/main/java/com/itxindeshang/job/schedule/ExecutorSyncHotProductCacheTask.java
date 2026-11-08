package com.itxindeshang.job.schedule;

import com.itxindeshang.infrastructure.es.init.EsIndexInitializerService;
import com.itxindeshang.job.constant.common.JobCommonConstant;
import com.itxindeshang.job.constant.schedule.JobScheduleConstant;
import com.itxindeshang.job.sync.product.impl.SyncProductFromEsToRedisServiceImpl;
import com.itxindeshang.pojo.vo.EsRebuildResultVO;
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

    private final EsIndexInitializerService esIndexInitializerService;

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
            ensureProductIndex();
            syncProductFromEsToRedisServiceImpl.syncHotProductCache();
        });
    }

    /**
     * 商品索引自愈：索引被误删、或首次部署时 ES 不可用导致没建成，都在这里补回来。
     * <p>
     * 只有探测到"索引缺失"才会触发全量重建，正常情况下每轮只多一次 HEAD 探测。
     * 这样 ES 恢复后不需要任何人手动调重建接口，最多等一轮 cron（5 分钟）。
     */
    private void ensureProductIndex() {
        try {
            if (esIndexInitializerService.productIndexExists()) {
                return;
            }
            log.warn("检测到商品索引缺失，开始自动重建并回填");
            EsRebuildResultVO result = productEsSyncService.rebuildAll();
            log.warn("商品索引自动重建完成, dbCount={}, esCount={}, consistent={}",
                    result.getDbCount(), result.getEsCountAfter(), result.getConsistent());
        } catch (Exception e) {
            // ES 长时间不可用时不打堆栈，避免每 5 分钟刷一次屏
            log.warn("商品索引自愈失败，下一轮再试: {}", e.toString());
        }
    }
}
