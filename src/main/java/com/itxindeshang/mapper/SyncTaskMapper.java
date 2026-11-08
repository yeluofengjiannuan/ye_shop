package com.itxindeshang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.itxindeshang.pojo.entity.SyncTask;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SyncTaskMapper extends BaseMapper<SyncTask> {

    /**
     * 记录一条待同步任务。
     * <p>
     * 同一个业务对象被连续修改多次时只保留一条：命中 uk_biz 后把状态重置回待执行，
     * 已重试次数清零，下次立刻可跑（旧任务本来就还没跑，直接覆盖即可）。
     *
     * @param bizType 业务类型
     * @param bizId   业务主键
     * @return 影响行数
     */
    @Insert("insert into sync_task(biz_type, biz_id, status, retry_count, next_retry_time) "
            + "values(#{bizType}, #{bizId}, 0, 0, now()) "
            + "on duplicate key update status = 0, retry_count = 0, next_retry_time = now(), last_error = null")
    int upsertPending(@Param("bizType") String bizType, @Param("bizId") Long bizId);

    /**
     * 取到期的待执行任务
     *
     * @param limit 单批条数
     * @return 任务列表
     */
    @Select("select * from sync_task where status = 0 and next_retry_time <= now() "
            + "order by next_retry_time limit #{limit}")
    List<SyncTask> selectDue(@Param("limit") int limit);

    /**
     * 标记失败并按退避时间重排
     *
     * @param id            任务 id
     * @param status        目标状态
     * @param nextRetryTime 下次可执行时间
     * @param lastError     失败原因
     * @return 影响行数
     */
    @Update("update sync_task set retry_count = retry_count + 1, status = #{status}, "
            + "next_retry_time = #{nextRetryTime}, last_error = #{lastError} where id = #{id}")
    int markFailed(@Param("id") Long id,
                   @Param("status") int status,
                   @Param("nextRetryTime") LocalDateTime nextRetryTime,
                   @Param("lastError") String lastError);

    /**
     * 把重试耗尽的任务重新放回待执行队列。
     * <p>
     * 重置 retry_count 与 next_retry_time，worker 下一轮（5 秒内）就会重新处理；
     * last_error 一并清空，避免下次失败时误读上一次的原因。
     *
     * @param bizType 只重投某一类；null 表示全部
     * @return 影响行数
     */
    @Update("update sync_task set status = 0, retry_count = 0, next_retry_time = now(), last_error = null "
            + "where status = 2 and (#{bizType,jdbcType=VARCHAR} is null or biz_type = #{bizType,jdbcType=VARCHAR})")
    int requeueFailed(@Param("bizType") String bizType);
}
