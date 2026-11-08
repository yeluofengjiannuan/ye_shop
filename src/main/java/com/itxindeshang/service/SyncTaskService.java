package com.itxindeshang.service;

import com.itxindeshang.pojo.enums.SyncBizTypeEnum;

/**
 * 派生数据同步任务服务（本地消息表）
 */
public interface SyncTaskService {

    /**
     * 在业务事务内记录一条同步任务。
     * <p>
     * 只做一次本地 insert，不涉及任何网络调用，所以不会拉长事务；
     * 事务回滚时这条记录一起回滚。
     *
     * @param bizType 业务类型
     * @param bizId   业务主键
     */
    void record(SyncBizTypeEnum bizType, Long bizId);

    /**
     * 记录一条商品索引同步任务
     *
     * @param productId 商品 id
     */
    void recordProduct(Long productId);

    /**
     * 处理一批到期任务
     *
     * @return 本次成功处理的条数
     */
    int processDueTasks();

    /**
     * 把重试耗尽（status=2）的任务重新放回待执行队列，供运维在修复依赖后重投。
     *
     * @param bizType 只重投某一类；null 表示全部
     * @return 重投条数
     */
    int requeueFailed(SyncBizTypeEnum bizType);
}
