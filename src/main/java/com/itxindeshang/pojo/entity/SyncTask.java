package com.itxindeshang.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 派生数据同步任务（本地消息表）
 * <p>
 * 业务写操作在同一个事务里插一行，事务提交后由 worker 异步消费；
 * 事务回滚则这行一起回滚，所以不会出现「库没改、ES 改了」。
 */
@Data
@TableName("sync_task")
public class SyncTask {

    /**
     * 待执行
     */
    public static final int STATUS_PENDING = 0;

    /**
     * 重试次数耗尽，等待人工处理
     */
    public static final int STATUS_FAILED = 2;

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 业务类型，见 SyncBizTypeEnum
     */
    private String bizType;

    /**
     * 业务主键，如商品 id
     */
    private Long bizId;

    /**
     * 0 待执行；2 已失败
     */
    private Integer status;

    /**
     * 已重试次数
     */
    private Integer retryCount;

    /**
     * 下次可执行时间
     */
    private LocalDateTime nextRetryTime;

    /**
     * 最后一次失败原因
     */
    private String lastError;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
