package com.itxindeshang.job.init;

import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.infrastructure.es.service.ProductDocumentService;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.infrastructure.redis.properties.RedisCacheCountProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;


/**
 * 初始化热门商品缓存
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class HotProductInitRunner implements ApplicationRunner {

    private final ProductDocumentService productDocumentService;

    private final RedisCacheCountProperties redisCacheCountProperties;

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void run(ApplicationArguments args) {
        log.info("初始化热门商品缓存... 初始化数量{}", redisCacheCountProperties.getHotProductCacheSize());
        try {
            List<ProductDocument> docs = productDocumentService
                    .searchLimitHotProductDocument(redisCacheCountProperties.getHotProductCacheSize());
            String mainKey = RedisKeyGenerator.hotProductKey();
            String copyKey = RedisKeyGenerator.copyHotProductKey();
            String ids = docs.stream()
                    .map(doc -> String.valueOf(doc.getId()))
                    .collect(Collectors.joining(","));
            RedisConnector.executePipelined(new SessionCallback<>() {
                @Override
                public <K, V> Object execute(RedisOperations<K, V> operations) {
                    RedisOperations raw = operations;
                    raw.delete(copyKey);
                    // 旧布局单独存 id 列表，这里一并清掉
                    raw.delete(RedisKeyGenerator.idListKey());
                    raw.opsForHash().put(copyKey, RedisKeyGenerator.HOT_PRODUCT_IDS_FIELD, ids);
                    for (ProductDocument doc : docs) {
                        raw.opsForHash().put(copyKey, RedisKeyGenerator.documentIdKey(doc.getId()), doc);
                    }
                    return null;
                }
            });
            // 同样用 RENAME 切换，避免启动期间读到空缓存
            RedisConnector.rename(copyKey, mainKey);
            log.info("初始化热门商品 redis缓存完成...");
        } catch (Exception e) {
            // 热门榜只是 ES 的派生视图，预热失败不该让整个应用起不来：
            // 商品详情走 MySQL 缓存仍可用，5 分钟定时任务会在 ES 恢复后重建热门榜
            log.error("初始化热门商品缓存失败，热门榜暂时为空，等待定时任务重建（旧值未被清空）", e);
        }
    }
}
