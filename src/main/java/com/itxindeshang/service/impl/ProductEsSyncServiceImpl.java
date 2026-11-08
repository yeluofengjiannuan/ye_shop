package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.infrastructure.es.init.EsIndexInitializerService;
import com.itxindeshang.infrastructure.es.service.ProductDocumentService;
import com.itxindeshang.mapper.ProductMapper;
import com.itxindeshang.pojo.entity.Product;
import com.itxindeshang.pojo.vo.EsRebuildResultVO;
import com.itxindeshang.service.ProductEsSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 商品索引重建
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProductEsSyncServiceImpl implements ProductEsSyncService {

    /**
     * 单批扫描/写入条数，避免一次性把整表读进内存
     */
    private static final int BATCH_SIZE = 500;

    private final ProductMapper productMapper;

    private final ProductDocumentService productDocumentService;

    private final CopyMapper copyMapper;

    private final EsIndexInitializerService esIndexInitializerService;

    /**
     * 防止并发重建（单实例内足够；多实例部署时需换成分布式锁）
     */
    private final AtomicBoolean rebuilding = new AtomicBoolean(false);

    @Override
    public EsRebuildResultVO rebuildAll() {
        if (!rebuilding.compareAndSet(false, true)) {
            throw new IllegalStateException("商品索引重建正在执行中，请稍后再试");
        }
        long start = System.currentTimeMillis();
        // 只查索引需要的列，避免把富文本 description 读进内存
        long dbCount = productMapper.selectCount(null);
        long lastId = 0L;
        long scanned = 0L;
        long written = 0L;
        log.info("商品索引重建开始, 商品表行数={}", dbCount);
        try {
            // 索引不存在就先按这里的 mapping 建出来。否则 bulk 写入会让 ES 按动态映射自动建库，
            // name 没有 ik 分词、price 变成 float、status 变成 text，而接口照样返回 consistent=true
            esIndexInitializerService.initProductIndex();
            while (true) {
                List<Product> products = productMapper.selectList(
                        Wrappers.<Product>lambdaQuery()
                                .select(Product::getId, Product::getCategoryId, Product::getName,
                                        Product::getImage, Product::getSellPoint, Product::getPrice,
                                        Product::getStatus, Product::getViewCount, Product::getSalesCount,
                                        Product::getCreateTime, Product::getUpdateTime)
                                .gt(Product::getId, lastId)
                                .orderByAsc(Product::getId)
                                .last("LIMIT " + BATCH_SIZE));
                if (products.isEmpty()) {
                    break;
                }
                List<ProductDocument> documents = products.stream()
                        .map(copyMapper::productToProductDocument)
                        .toList();
                productDocumentService.batchSaveProductDocument(documents);
                scanned += products.size();
                written += documents.size();
                lastId = products.get(products.size() - 1).getId();
                log.info("商品索引重建进度, scanned={}, lastId={}", scanned, lastId);
            }
            // ES 默认 1s 才刷新一次，不先刷新的话核对结果会读到旧值
            productDocumentService.refreshProductIndex();
            long esCount = productDocumentService.countProductDocument();
            long duration = System.currentTimeMillis() - start;
            boolean consistent = dbCount == esCount;
            log.info("商品索引重建完成, dbCount={}, scanned={}, written={}, esCount={}, durationMs={}, consistent={}",
                    dbCount, scanned, written, esCount, duration, consistent);
            return EsRebuildResultVO.builder()
                    .dbCount(dbCount)
                    .scanned(scanned)
                    .written(written)
                    .esCountAfter(esCount)
                    .durationMs(duration)
                    .consistent(consistent)
                    .build();
        } finally {
            rebuilding.set(false);
        }
    }

    @Override
    public void ensureIndexHealthy() {
        try {
            if (!esIndexInitializerService.productIndexExists()) {
                rebuildFor("索引不存在");
                return;
            }
            long dbCount = productMapper.selectCount(null);
            long esCount = productDocumentService.countProductDocument();
            if (dbCount > 0 && esCount == 0) {
                rebuildFor("索引存在但文档数为 0，商品表 " + dbCount + " 条");
                return;
            }
            if (!esIndexInitializerService.productIndexMappingMatches()) {
                // 自动重建只会往现有索引里写文档，改不了 mapping；删索引是破坏性操作，交给人工
                log.warn("商品索引 mapping 与代码定义不一致，自动重建无法修正；"
                        + "请人工确认后删除索引，再调 POST /api/admin/product-sync/rebuild/es");
            }
        } catch (Exception e) {
            // 定时任务里不打堆栈，避免 ES 长时间不可用时每 5 分钟刷屏
            log.warn("商品索引健康检查失败，下一轮再试: {}", e.toString());
        }
    }

    /**
     * 索引不健康时自动补齐，调用方只关心"修好没有"。
     */
    private void rebuildFor(String reason) {
        log.warn("商品索引需要重建（{}），开始自动重建并回填", reason);
        EsRebuildResultVO result = rebuildAll();
        log.warn("商品索引自动重建完成, dbCount={}, esCount={}, consistent={}",
                result.getDbCount(), result.getEsCountAfter(), result.getConsistent());
    }
}
