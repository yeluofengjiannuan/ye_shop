package com.itxindeshang.infrastructure.es.init;

public interface EsIndexInitializerService {
    /**
     * 初始化商品文档索引
     */
    void initProductIndex();

    /**
     * 商品文档索引是否存在（供定时任务做自愈探测）
     */
    boolean productIndexExists();

    /**
     * 商品索引的 mapping 是否与代码里定义的一致。
     * <p>
     * 只校验会直接影响查询结果的三个关键字段：name 的 ik 分词、
     * price 的 scaled_float、status 的 keyword。索引不存在时返回 false。
     */
    boolean productIndexMappingMatches();
}
