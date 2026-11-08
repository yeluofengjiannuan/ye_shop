package com.itxindeshang.infrastructure.es.init;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Slf4j
@Component
public class EsIndexInitializerRunner implements CommandLineRunner {
    private final EsIndexInitializerService esIndexInitializerService;

    @Override
    public void run(String... args) {
        log.info("开始执行 ES 索引初始化...");
        try {
            esIndexInitializerService.initProductIndex();
            log.info("ES 索引初始化完成");
        } catch (Exception e) {
            // 索引不存在只影响搜索、热门榜这类派生能力，不该让应用起不来
            log.error("ES 索引初始化失败，商品搜索/热门榜不可用；ES 恢复后重启应用重建索引，再调 "
                    + "POST /api/admin/product-sync/rebuild/es 回填数据", e);
        }
    }
}
