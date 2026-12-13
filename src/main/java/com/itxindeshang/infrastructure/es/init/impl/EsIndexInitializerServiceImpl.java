package com.itxindeshang.infrastructure.es.init.impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.mapping.Property;
import co.elastic.clients.elasticsearch.indices.CreateIndexRequest;
import co.elastic.clients.elasticsearch.indices.GetMappingResponse;
import co.elastic.clients.elasticsearch.indices.IndexSettings;
import co.elastic.clients.elasticsearch.indices.get_mapping.IndexMappingRecord;
import co.elastic.clients.util.ObjectBuilder;
import com.itxindeshang.common.exception.EsUnavailableException;
import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.infrastructure.es.enums.EsIndexEnum;
import com.itxindeshang.infrastructure.es.init.EsIndexInitializerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;
import java.util.function.Function;

@RequiredArgsConstructor
@Slf4j
@Component
public class EsIndexInitializerServiceImpl implements EsIndexInitializerService {

    /**
     * 历史遗留的 ingest pipeline：每次写入都用 _ingest.timestamp 覆盖 updateTime，
     * 导致「最新上架」排序变成「最近同步时间」排序。现在不再创建，只负责清理。
     */
    private static final String LEGACY_UPDATE_TIME_PIPELINE = "product_index_update_time";

    /**
     * ES 用来表示「不使用默认 pipeline」的特殊值
     */
    private static final String NO_PIPELINE = "_none";

    private static final String IK_MAX_WORD = "ik_max_word";

    private static final String IK_SMART = "ik_smart";

    private final ElasticsearchClient elasticsearchClient;

    @Override
    public boolean productIndexExists() {
        String indexName = EsIndexEnum.PRODUCT.getIndexName();
        try {
            return elasticsearchClient.indices().exists(e -> e.index(indexName)).value();
        } catch (IOException e) {
            throw new EsUnavailableException("es 商品索引存在性探测失败", e);
        }
    }

    @Override
    public boolean productIndexMappingMatches() {
        String indexName = EsIndexEnum.PRODUCT.getIndexName();
        try {
            GetMappingResponse response = elasticsearchClient.indices().getMapping(g -> g.index(indexName));
            IndexMappingRecord record = response.mappings().get(indexName);
            if (record == null) {
                return false;
            }
            Map<String, Property> properties = record.mappings().properties();
            Property name = properties.get(ProductDocument.Fields.name);
            Property price = properties.get(ProductDocument.Fields.price);
            Property status = properties.get(ProductDocument.Fields.status);

            boolean nameOk = name != null && name.isText()
                    && IK_MAX_WORD.equals(name.text().analyzer())
                    && IK_SMART.equals(name.text().searchAnalyzer());
            boolean priceOk = price != null && price.isScaledFloat();
            boolean statusOk = status != null && status.isKeyword();
            if (!nameOk || !priceOk || !statusOk) {
                log.warn("索引[{}] mapping 与代码定义不一致: nameOk={}, priceOk={}, statusOk={}",
                        indexName, nameOk, priceOk, statusOk);
            }
            return nameOk && priceOk && statusOk;
        } catch (IOException e) {
            throw new EsUnavailableException("es 商品索引 mapping 查询失败", e);
        }
    }

    @Override
    public void initProductIndex() {
        String indexName = EsIndexEnum.PRODUCT.getIndexName();
        try {
            boolean exists = productIndexExists();
            if (exists) {
                log.info("ES索引[{}]已存在，跳过初始化", indexName);
                // 老索引上可能还挂着覆盖 updateTime 的 pipeline，启动时顺带清掉
                disableLegacyUpdateTimePipeline(indexName);
                return;
            }
            Function<CreateIndexRequest.Builder, ObjectBuilder<CreateIndexRequest>> request = builder ->
                    builder.index(indexName)
                            .settings(IndexSettings.of(s -> s
                                    .numberOfShards("1")
                                    .numberOfReplicas("0")
                            ))
                            .mappings(m -> m
                                    .properties(ProductDocument.Fields.id, p -> p.long_(l -> l))
                                    .properties(ProductDocument.Fields.categoryId, p -> p.long_(l -> l))
                                    .properties(ProductDocument.Fields.name, p -> p.text(t -> t
                                            .analyzer(IK_MAX_WORD)
                                            .searchAnalyzer(IK_SMART)
                                            .fields("keyword", k -> k.keyword(kw -> kw.ignoreAbove(256)))
                                    ))
                                    .properties(ProductDocument.Fields.image, p -> p.keyword(k -> k.index(false)))
                                    .properties(ProductDocument.Fields.sellPoint, p -> p.text(t -> t
                                            .analyzer("ik_max_word")
                                            .searchAnalyzer("ik_smart")
                                    ))
                                    .properties(ProductDocument.Fields.price, p -> p.scaledFloat(f -> f.scalingFactor(100.0)))
                                    // 商品状态：枚举 字符串：
                                    .properties(ProductDocument.Fields.status, p -> p.keyword(k -> k))
                                    // 浏览量：排序、筛选
                                    .properties(ProductDocument.Fields.viewCount, p -> p.long_(l -> l))
                                    // 销量：排序、筛选
                                    .properties(ProductDocument.Fields.salesCount, p -> p.long_(l -> l))
                                    .properties(ProductDocument.Fields.createTime, p -> p.date(d -> d.format("date_optional_time||yyyy-MM-dd HH:mm:ss||epoch_millis")))
                                    .properties(ProductDocument.Fields.updateTime, p -> p.date(d -> d.format("date_optional_time||yyyy-MM-dd HH:mm:ss||epoch_millis")))
                            );
            elasticsearchClient.indices().create(request);
            log.info("ES索引[{}]初始化成功", indexName);
        } catch (IOException e) {
            log.error("ES索引[{}]初始化失败", indexName, e);
            throw new EsUnavailableException("商品 ES文档初始化异常", e);
        }
    }

    /**
     * 关闭默认 pipeline 并删除遗留 pipeline。
     * <p>
     * 顺序不能反：先确保索引不再引用它，再删；否则删除后写入会报 pipeline 不存在。
     */
    private void disableLegacyUpdateTimePipeline(String indexName) {
        try {
            elasticsearchClient.indices().putSettings(p -> p.index(indexName)
                    .settings(s -> s.defaultPipeline(NO_PIPELINE)));
            log.info("索引[{}]默认 pipeline 已置为 {}", indexName, NO_PIPELINE);
        } catch (Exception e) {
            log.error("索引[{}]关闭默认 pipeline 失败，updateTime 仍可能被覆盖成写入时间", indexName, e);
            return;
        }
        try {
            elasticsearchClient.ingest().deletePipeline(d -> d.id(LEGACY_UPDATE_TIME_PIPELINE));
            log.info("已删除不再使用的 pipeline[{}]", LEGACY_UPDATE_TIME_PIPELINE);
        } catch (Exception e) {
            log.info("pipeline[{}] 不存在，无需删除", LEGACY_UPDATE_TIME_PIPELINE);
        }
    }
}
