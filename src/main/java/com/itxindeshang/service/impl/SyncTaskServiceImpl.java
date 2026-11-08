package com.itxindeshang.service.impl;

import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.infrastructure.mq.utils.MqProducerUtils;
import com.itxindeshang.mapper.ProductMapper;
import com.itxindeshang.mapper.SyncTaskMapper;
import com.itxindeshang.pojo.entity.Product;
import com.itxindeshang.pojo.entity.SyncTask;
import com.itxindeshang.pojo.enums.SyncBizTypeEnum;
import com.itxindeshang.service.SyncTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 本地消息表实现：写侧只落一行，读侧由 worker 消费
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SyncTaskServiceImpl implements SyncTaskService {

    /**
     * 单批最多处理条数，避免一次扫太多把 worker 卡住
     */
    private static final int BATCH_SIZE = 100;

    /**
     * 重试次数上限，超过后置为失败等人工处理
     */
    private static final int MAX_RETRY = 8;

    /**
     * 失败退避（秒）：5s / 30s / 2m / 5m / 10m / 30m / 1h
     */
    private static final long[] BACKOFF_SECONDS = {5, 30, 120, 300, 600, 1800, 3600};

    /**
     * last_error 列长度
     */
    private static final int LAST_ERROR_MAX_LENGTH = 512;

    private final SyncTaskMapper syncTaskMapper;

    private final ProductMapper productMapper;

    private final MqProducerUtils mqProducerUtils;

    private final CopyMapper copyMapper;

    @Override
    public void record(SyncBizTypeEnum bizType, Long bizId) {
        if (bizType == null || bizId == null) {
            return;
        }
        syncTaskMapper.upsertPending(bizType.getCode(), bizId);
    }

    @Override
    public void recordProduct(Long productId) {
        record(SyncBizTypeEnum.PRODUCT, productId);
    }

    @Override
    public int processDueTasks() {
        List<SyncTask> tasks = syncTaskMapper.selectDue(BATCH_SIZE);
        if (tasks.isEmpty()) {
            return 0;
        }
        int success = 0;
        for (SyncTask task : tasks) {
            try {
                dispatch(task);
                // 成功即删除，表里只保留待办和失败项
                syncTaskMapper.deleteById(task.getId());
                success++;
            } catch (Exception e) {
                handleFailure(task, e);
            }
        }
        log.info("同步任务处理完成, 取到={}, 成功={}", tasks.size(), success);
        return success;
    }

    private void dispatch(SyncTask task) {
        SyncBizTypeEnum bizType = SyncBizTypeEnum.getByCode(task.getBizType());
        switch (bizType) {
            case PRODUCT -> syncProduct(task.getBizId());
            default -> throw new IllegalStateException("未实现的同步类型: " + task.getBizType());
        }
    }

    /**
     * 以数据库为准重建该商品的文档，然后投递到 MQ，由 ProductSyncSaveESConsumer 落 ES。
     * <p>
     * 只有投递成功才返回，任务才会被删除；投递失败走退避重试，
     * 所以「事务提交了，事件一定最终会被投递」。消费端重复投递按 id 覆盖写，天然幂等。
     */
    private void syncProduct(Long productId) {
        Product product = productMapper.selectById(productId);
        if (product == null) {
            log.info("商品已不存在，跳过同步, productId={}", productId);
            return;
        }
        ProductDocument document = copyMapper.productToProductDocument(product);
        mqProducerUtils.sendSyncSaveProductDocument(List.of(document));
    }

    @Override
    public int requeueFailed(SyncBizTypeEnum bizType) {
        int count = syncTaskMapper.requeueFailed(bizType == null ? null : bizType.getCode());
        log.info("同步任务重新入队, bizType={}, 条数={}", bizType == null ? "ALL" : bizType.getCode(), count);
        return count;
    }

    private void handleFailure(SyncTask task, Exception e) {
        int retryCount = task.getRetryCount() == null ? 0 : task.getRetryCount();
        String error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (error.length() > LAST_ERROR_MAX_LENGTH) {
            error = error.substring(0, LAST_ERROR_MAX_LENGTH);
        }
        int status = SyncTask.STATUS_PENDING;
        LocalDateTime nextRetryTime;
        if (retryCount + 1 >= MAX_RETRY) {
            status = SyncTask.STATUS_FAILED;
            nextRetryTime = LocalDateTime.now();
            log.error("同步任务重试耗尽, id={}, bizType={}, bizId={}", task.getId(), task.getBizType(), task.getBizId(), e);
        } else {
            long backoff = BACKOFF_SECONDS[Math.min(retryCount, BACKOFF_SECONDS.length - 1)];
            nextRetryTime = LocalDateTime.now().plusSeconds(backoff);
            log.warn("同步任务失败, {}s 后重试, id={}, bizType={}, bizId={}, err={}",
                    backoff, task.getId(), task.getBizType(), task.getBizId(), error);
        }
        syncTaskMapper.markFailed(task.getId(), status, nextRetryTime, error);
    }
}
