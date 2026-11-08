package com.itxindeshang.service;

import com.itxindeshang.pojo.vo.EsRebuildResultVO;

/**
 * 商品数据同步到 ES 的运维服务
 */
public interface ProductEsSyncService {

    /**
     * 以数据库为准全量重建商品索引。
     * <p>
     * 幂等：文档按商品 id 覆盖写入，可重复执行。
     * 只处理「新增/更新」，不会删除 ES 中数据库已不存在的文档。
     *
     * @return 重建结果统计
     */
    EsRebuildResultVO rebuildAll();

    /**
     * 索引健康检查，由定时任务每轮调用。
     * <p>
     * 索引不存在、或存在但一条文档都没有（库里却有商品）时自动全量重建；
     * mapping 与代码定义不一致时只告警，因为删除索引会丢数据，这个决定留给人工。
     */
    void ensureIndexHealthy();
}
