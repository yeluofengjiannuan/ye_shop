package com.itxindeshang.pojo.vo;

import lombok.Builder;
import lombok.Data;

/**
 * ES 全量重建结果
 */
@Data
@Builder
public class EsRebuildResultVO {

    /**
     * 商品表行数
     */
    private Long dbCount;

    /**
     * 实际扫描并构建的文档数
     */
    private Long scanned;

    /**
     * 成功写入 ES 的文档数
     */
    private Long written;

    /**
     * 重建完成后 ES 中的文档总数
     */
    private Long esCountAfter;

    /**
     * 耗时（毫秒）
     */
    private Long durationMs;

    /**
     * DB 行数与 ES 文档数是否一致
     */
    private Boolean consistent;
}
