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
}
