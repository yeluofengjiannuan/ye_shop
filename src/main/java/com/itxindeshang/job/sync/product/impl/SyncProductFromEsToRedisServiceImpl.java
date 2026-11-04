package com.itxindeshang.job.sync.product.impl;

import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.infrastructure.es.service.ProductDocumentService;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.infrastructure.redis.properties.RedisCacheCountProperties;
import com.itxindeshang.job.sync.product.SyncProductFromEsToRedisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
@Slf4j
@RequiredArgsConstructor
public class SyncProductFromEsToRedisServiceImpl implements SyncProductFromEsToRedisService {

    private final ProductDocumentService productDocumentService;

    private final RedisCacheCountProperties redisCacheCountProperties;

    private static final String errorMessage = "es 查询热门数据异常 ... es -> redis 数据同步失败 ... , ";
    private static final String successMessage = "es -> redis 热门商品数据同步成功...";

    /**
     * es -> redis 同步热门商品数据。
     * 双缓冲：先整体写 copy key，再单 key RENAME 原子切换到主 key。
     * 读侧只需要一次 HGETALL（id 列表和文档在同一个 hash 里），永远看到完整快照。
     */
    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void syncHotProductCache() {
        List<ProductDocument> productDocuments =
                productDocumentService.searchLimitHotProductDocument(redisCacheCountProperties.getHotProductCacheSize());
        if (productDocuments.isEmpty()) {
            log.error(errorMessage + "es 查询热门商品文档为空 ");
            return;
        }
        String copyKey = RedisKeyGenerator.copyHotProductKey();
        String mainKey = RedisKeyGenerator.hotProductKey();
        String ids = productDocuments.stream()
                .map(doc -> String.valueOf(doc.getId()))
                .collect(Collectors.joining(","));
        try {
            RedisConnector.executePipelined(new SessionCallback<>() {
                @Override
                public <K, V> Object execute(RedisOperations<K, V> operations) {
                    if (operations == null) {
                        log.error(errorMessage + "Redis连接为空");
                        return null;
                    }
                    RedisOperations raw = operations;
                    raw.delete(copyKey);
                    raw.opsForHash().put(copyKey, RedisKeyGenerator.HOT_PRODUCT_IDS_FIELD, ids);
                    for (ProductDocument doc : productDocuments) {
                        raw.opsForHash().put(copyKey, RedisKeyGenerator.documentIdKey(doc.getId()), doc);
                    }
                    return null;
                }
            });
            // 单 key RENAME：读侧要么读到旧 hash，要么读到新 hash，不会读到半份
            RedisConnector.rename(copyKey, mainKey);
            log.info(successMessage + " size={}", productDocuments.size());
        } catch (Exception e) {
            log.error(errorMessage + "更新热门商品缓存异常", e);
        }
    }
}
