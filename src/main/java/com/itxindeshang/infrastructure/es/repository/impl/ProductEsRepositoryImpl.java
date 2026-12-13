package com.itxindeshang.infrastructure.es.repository.impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.itxindeshang.common.exception.EsUnavailableException;
import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.infrastructure.es.enums.EsIndexEnum;
import com.itxindeshang.infrastructure.es.repository.ProductEsRepository;
import com.itxindeshang.pojo.enums.CommonSortTypeEnum;
import com.itxindeshang.pojo.enums.CommonStatus;
import com.itxindeshang.pojo.enums.ProductSortTypeEnum;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class ProductEsRepositoryImpl implements ProductEsRepository {
    private final ElasticsearchClient esClient;

    /**
     * 根据查询种类和商品名 进行首次游标查询(无需开始游标)
     * @param productSortTypeEnum 商品排序格式
     * @param keyword 商品关键词
     * @param limit 查询数
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> searchLimitByProductSortTypeAndProductName(ProductSortTypeEnum productSortTypeEnum, String keyword, Integer limit) {
        //校验参数
        if (StringUtils.isBlank(keyword)) {
            return Collections.emptyList();
        }
        String sortField = productSortTypeEnum.getSortField();
        CommonSortTypeEnum commonSortTypeEnum = productSortTypeEnum.getCommonSortTypeEnum();
        SortOrder sortOrder = commonSortTypeEnum.isAsc() ? SortOrder.Asc :SortOrder.Desc;

        //构造请求参数
        SearchRequest searchRequest = new SearchRequest.Builder()
                .index(EsIndexEnum.PRODUCT.getIndexName())
                .sort(s -> s.field(f -> f.field(sortField).order(sortOrder)))
                .sort(s -> s.field(f -> f.field(ProductDocument.Fields.id).order(SortOrder.Asc)))
                .query(q -> q.bool(b -> b
                        .must(m -> m.multiMatch(mm -> mm
                                .query(keyword)
                                .fields(ProductDocument.Fields.name + "^3", ProductDocument.Fields.sellPoint)//名字分数权重3倍，这里查sellpoint和name
                                .type(co.elastic.clients.elasticsearch._types.query_dsl.TextQueryType.BestFields)
                                .fuzziness("AUTO")
                                .tieBreaker(0.3)
                        ))
                        .filter(m -> m.term(t -> t.field(ProductDocument.Fields.status).value(CommonStatus.ACTIVE.getValue())))
                ))
                .size(limit)
                .build();

        try {
            SearchResponse<ProductDocument> searchResponse = esClient.search(searchRequest, ProductDocument.class);
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("es 游标 limit 查询失败",e);
        }
    }

    /**
     * 根据查询种类和商品名 进行游标查询(需要开始游标)
     * @param productSortTypeEnum 商品排序格式
     * @param keyword 商品关键词
     * @param limit 查询数
     * @param sortValue 开始游标值
     * @param productId 开始商品 id
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> searchCursorByProductSortTypeAndProductName(ProductSortTypeEnum productSortTypeEnum, String keyword, Integer limit, String sortValue, Long productId) {
        //校验参数
        if (StringUtils.isBlank(keyword)) {
            return Collections.emptyList();
        }
        String sortField = productSortTypeEnum.getSortField();
        CommonSortTypeEnum commonSortTypeEnum = productSortTypeEnum.getCommonSortTypeEnum();
        SortOrder sortOrder = commonSortTypeEnum.isAsc() ? SortOrder.Asc :SortOrder.Desc;

        //构造请求参数
        SearchRequest searchRequest = new SearchRequest.Builder()
                .index(EsIndexEnum.PRODUCT.getIndexName())
                .sort(s -> s.field(f -> f.field(sortField).order(sortOrder)))
                .sort(s -> s.field(f -> f.field(ProductDocument.Fields.id).order(SortOrder.Asc)))
                .query(q -> q.bool(b -> b
                        .must(m -> m.multiMatch(mm -> mm
                                .query(keyword)
                                .fields(ProductDocument.Fields.name + "^3", ProductDocument.Fields.sellPoint)
                                .type(co.elastic.clients.elasticsearch._types.query_dsl.TextQueryType.BestFields)
                                .fuzziness("AUTO")
                                .tieBreaker(0.3)
                        ))
                        .filter(m -> m.term(t -> t.field(ProductDocument.Fields.status).value(CommonStatus.ACTIVE.getValue())))
                ))
                .searchAfter(Arrays.asList(
                        FieldValue.of(sortValue),
                        FieldValue.of(productId)
                ))
                .size(limit)
                .build();

        try {
            SearchResponse<ProductDocument> searchResponse = esClient.search(searchRequest, ProductDocument.class);
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("es 游标 limit 查询失败",e);
        }

    }

    /**
     * 根据字段指定排序 查询指定数量商品文档
     * @param limit 查询数
     * @param fieldName 字段名
     * @param commonSortTypeEnum 排序顺序
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> searchLimitOrderByField(Integer limit, String fieldName, CommonSortTypeEnum commonSortTypeEnum) {
        if (StringUtils.isBlank(fieldName) || Objects.isNull(limit) || Objects.isNull(commonSortTypeEnum)) {
            return Collections.emptyList();
        }
        try {
            //获取排序方式
            SortOrder sortOrder = commonSortTypeEnum.isAsc() ? SortOrder.Asc:SortOrder.Desc;
            SearchResponse<ProductDocument> searchResponse = esClient.search(s -> s.query(q -> q.term(
                                    t -> t.field(ProductDocument.Fields.status)
                                            .value(CommonStatus.ACTIVE.getValue())
                            ))
                            .sort(so -> so.field(f -> f.field(fieldName).order(sortOrder)))
                            .size(limit)
                    , ProductDocument.class);
            return searchResponse.hits().hits()
                    .stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("es 字段排序查询失败 ");
        }

    }

    /**
     * 根据商品文档名进行查询
     * @param name 商品文档名
     * @param limit 查询数量
     * @return 查询商品文档列表
     */
    @Override
    public List<ProductDocument> searchByName(String name, int limit) {
        if (StringUtils.isBlank(name)) {
            return List.of();
        }
        try {
            //匹配name以及过滤掉禁用状态的
            SearchResponse<ProductDocument> searchResponse = esClient.search(s -> s
                            .index(EsIndexEnum.PRODUCT.getIndexName())
                            .size(limit)
                            .query(q -> q.bool(b -> b
                                            .must(m -> m
                                                    .match(ma -> ma.field(ProductDocument.Fields.name)
                                                            .query(name)))
                                            .filter(f -> f.term(
                                                    t -> t.field(ProductDocument.Fields.status)
                                                            .value(CommonStatus.ACTIVE.getValue())
                                            ))
                                    )
                            ),
                    ProductDocument.class
            );
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("ES 按名称搜索商品失败", e);
        }
    }

    /**
     * 获取最大商品文档 id
     * @return 最大商品文档 id
     */
    @Override
    public Long getMaxId() {
        try {
            SearchResponse<ProductDocument> searchResponse = esClient.search(s -> s
                            .index(EsIndexEnum.PRODUCT.getIndexName())
                            .query(q -> q.bool(b -> b
                                    .must(m -> m.matchAll(ma -> ma))
                                    .filter(f -> f.term(t -> t
                                            .field(ProductDocument.Fields.status)
                                            .value(CommonStatus.ACTIVE.getValue())
                                    ))
                            ))
                            .sort(sort -> sort.field(f -> f.field(ProductDocument.Fields.id).order(SortOrder.Desc)))
                            .size(1)
                            .source(src -> src.filter(f -> f.includes(ProductDocument.Fields.id)))
                    , ProductDocument.class);
            if (searchResponse.hits().total() != null && searchResponse.hits().total().value() == 0) {
                throw new EsUnavailableException("es 商品数据数量为 0 ,未初始化数据...");
            }
            ProductDocument maxIdProductDocument = searchResponse.hits().hits().get(0).source();
            if (Objects.isNull(maxIdProductDocument)){
                throw new EsUnavailableException("es 最大id 商品文档数据异常 ");
            }
            return maxIdProductDocument.getId();
        } catch (IOException e) {
            throw new EsUnavailableException("查询ES最大ID失败", e);
        }

    }

    /**
     * 查询指定id后的指定数量的商品文档
     * @param limit
     * @param productId
     * @return
     */
    @Override
    public List<ProductDocument> searchLimitAfterId(Integer limit, Long productId) {
        try {
            SearchResponse<ProductDocument> searchResponse = esClient.search(s -> s
                            .index(EsIndexEnum.PRODUCT.getIndexName())
                            .size(limit)
                            .trackTotalHits(t -> t.enabled(false))
                            .query(q -> q.bool(b -> b.must(m -> m.range(r -> r.number(n -> n
                                            .field(ProductDocument.Fields.id).gt(Double.valueOf(productId)))))
                                    .filter(m -> m.term(t -> t.field(ProductDocument.Fields.status).value(CommonStatus.ACTIVE.getValue())))))
                            .sort(sort -> sort.field(f -> f.field(ProductDocument.Fields.id).order(SortOrder.Asc)))
                    , ProductDocument.class);

            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());

        } catch (IOException e) {
            throw new EsUnavailableException("ES商品查询异常", e);
        }

    }

    /**
     * 根据id集合查询商品
     * @param productIdList 商品id集合
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> searchByIdList(List<Long> productIdList) {
        if (productIdList == null || productIdList.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            // 把 Long 列表转为 FieldValue 列表
            List<FieldValue> fieldValues = productIdList.stream()
                    .map(FieldValue::of)
                    .collect(Collectors.toList());

            SearchRequest searchRequest = new SearchRequest.Builder()
                    .index(EsIndexEnum.PRODUCT.getIndexName())
                    .query(q -> q.terms(t -> t
                            .field(ProductDocument.Fields.id)
                            .terms(v -> v.value(fieldValues))
                    ))
                    .size(productIdList.size())
                    .build();

            SearchResponse<ProductDocument> searchResponse = esClient.search(searchRequest, ProductDocument.class);
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("ES 根据id集合查询商品失败", e);
        }
    }


    // 工具方法
    private long parseToMillis(String dateStr) {
        // 根据你实际的日期格式解析
        LocalDateTime ldt = LocalDateTime.parse(dateStr,
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
        return ldt.atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();
    }

    /**
     * 根据查询种类和分类 id 进行游标查询 (需要开始游标)
     * @param productSortTypeEnum 商品排序格式
     * @param categoryId 查询商品分类 id
     * @param limit 查询数
     * @param sortValue 开始游标值
     * @param productId 开始商品 id
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> searchCursorByProductSortTypeAndCategoryId(ProductSortTypeEnum productSortTypeEnum, Long categoryId, Integer limit, String sortValue, Long productId) {
        //或许需要空参校验
        String sortField = productSortTypeEnum.getSortField();
        CommonSortTypeEnum commonSortTypeEnum = productSortTypeEnum.getCommonSortTypeEnum();
        SortOrder sortOrder = commonSortTypeEnum.isAsc() ? SortOrder.Asc : SortOrder.Desc;

        SearchRequest.Builder request = new SearchRequest.Builder();
        SearchRequest searchRequest = request.index(EsIndexEnum.PRODUCT.getIndexName())
                .sort(s -> s.field(f -> f.field(sortField).order(sortOrder)))
                .sort(s -> s.field(f -> f.field(ProductDocument.Fields.id).order(SortOrder.Asc)))
                .query(q -> q.bool(b -> b
                        .filter(f -> f.term(t -> t.field(ProductDocument.Fields.categoryId).value(categoryId)))
                        .filter(f -> f.term(t -> t.field(ProductDocument.Fields.status).value(CommonStatus.ACTIVE.getValue())))
                ))
                .searchAfter(Arrays.asList(
                        FieldValue.of(sortValue),
                        FieldValue.of(productId)
                ))
                .size(limit)
                .build();
        try {
            SearchResponse<ProductDocument> searchResponse = esClient.search(searchRequest, ProductDocument.class);
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("es 游标 limit 查询失败");
        }

    }

    /**
     * 根据 id 列表获取商品文档列表
     * @param idList 商品 id 列表
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> getByIdList(List<Long> idList) {
        if (CollectionUtils.isEmpty(idList)) {
            return List.of();
        }

        try {
            //构造查询条件
            Query query = Query.of(q -> q.ids(i -> i.values(idList.stream().map(String::valueOf).collect(Collectors.toList()))));
            SearchResponse<ProductDocument> searchResponse = esClient.search(s -> s.index(EsIndexEnum.PRODUCT.getIndexName())
                            .query(query),
                    ProductDocument.class
            );
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("ES 批量根据ID查询失败", e);
        }


    }

    /**
     * 批量保存商品文档
     * @param documents 要批量保存的文档
     */
    @Override
    @SuppressWarnings("unchecked")
    public void batchSave(List<ProductDocument> documents) {
        if (CollectionUtils.isEmpty(documents)) {
            return;
        }
        try {
            BulkRequest.Builder bulkBuilder = new BulkRequest.Builder();
            for (ProductDocument doc : documents) {
                if (doc == null || doc.getId() == null) {
                    throw new IllegalArgumentException("商品文档 或 ID不能为空");
                }
                //指定索引库和文档id
                bulkBuilder.operations(op -> op
                        .index(idx -> idx
                                .index(EsIndexEnum.PRODUCT.getIndexName())
                                .id(doc.getId().toString())
                                .document(doc)
                        )
                );
            }
            BulkResponse response = esClient.bulk(bulkBuilder.build());
            // bulk 接口即使部分文档失败也返回 200，必须逐条检查，否则数据会静默丢失
            if (response.errors()) {
                List<String> failedIds = new ArrayList<>();
                for (BulkResponseItem item : response.items()) {
                    if (item.error() != null) {
                        failedIds.add(item.id());
                    }
                }
                log.error("ES 批量保存部分失败, 失败数={}, 失败 id={}", failedIds.size(), failedIds);
                throw new EsUnavailableException("ES 批量保存商品存在失败文档: " + failedIds);
            }
        } catch (IOException e) {
            throw new EsUnavailableException("ES 批量保存商品失败", e);
        }
    }

    /**
     * 统计索引中的商品文档数量（重建后用于核对 DB 与 ES）
     *
     * @return 文档数量
     */
    @Override
    public long count() {
        try {
            return esClient.count(c -> c.index(EsIndexEnum.PRODUCT.getIndexName())).count();
        } catch (IOException e) {
            throw new EsUnavailableException("ES 统计商品文档数量失败", e);
        }
    }

    /**
     * 刷新索引，让刚写入的文档立即可见
     */
    @Override
    public void refresh() {
        try {
            esClient.indices().refresh(r -> r.index(EsIndexEnum.PRODUCT.getIndexName()));
        } catch (IOException e) {
            throw new EsUnavailableException("ES 刷新商品索引失败", e);
        }
    }

    /**
     * 根据查询种类和分类 id 首次进行游标查询 (无需开始游标)
     * @param productSortTypeEnum 商品排序格式
     * @param categoryId 查询商品分类 id
     * @param limit 查询数
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> searchLimitByProductSortTypeAndCategoryId(ProductSortTypeEnum productSortTypeEnum, Long categoryId, Integer limit) {
        //准备参数
        String sortField = productSortTypeEnum.getSortField();
        CommonSortTypeEnum commonSortTypeEnum = productSortTypeEnum.getCommonSortTypeEnum();
        SortOrder sortOrder = commonSortTypeEnum.isAsc() ? SortOrder.Asc : SortOrder.Desc;
        //构造请求对象
        SearchRequest.Builder request = new SearchRequest.Builder();
        SearchRequest searchRequest = request.index(EsIndexEnum.PRODUCT.getIndexName())
                .sort(s -> s.field(f -> f.field(sortField).order(sortOrder)))
                .sort(s -> s.field(f -> f.field(ProductDocument.Fields.id).order(SortOrder.Asc)))
                .query(q -> q.bool(b -> b
                        .filter(f -> f.term(t -> t.field(ProductDocument.Fields.categoryId).value(categoryId)))
                        .filter(f -> f.term(t -> t.field(ProductDocument.Fields.status).value(CommonStatus.ACTIVE.getValue())))
                ))
                .size(limit)
                .build();
        try {
            SearchResponse<ProductDocument> searchResponse = esClient.search(searchRequest, ProductDocument.class);
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("es 首次游标 limit 查询失败");
        }

    }

    /**
     * 根据查询种类和分类 id 进行游标查询 (需要开始游标)
     * @param productSortTypeEnum 商品排序格式
     * @param categoryIdList 分类 id 集合
     * @param limit 查询数
     * @param sortValue 开始游标值
     * @param productId 开始商品 id
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> searchCursorByProductSortTypeAndCategoryIdList(ProductSortTypeEnum productSortTypeEnum,
                                                                                List<Long> categoryIdList,
                                                                                Integer limit,
                                                                                String sortValue,
                                                                                Long productId) {
        //准备参数
        String sortField = productSortTypeEnum.getSortField();  //排序字段
        CommonSortTypeEnum commonSortTypeEnum = productSortTypeEnum.getCommonSortTypeEnum();
        SortOrder sortOrder = commonSortTypeEnum.isAsc()? SortOrder.Asc :SortOrder.Desc;  //排序方式

        //构造请求对象
        SearchRequest searchRequest = new SearchRequest.Builder()
                .index(EsIndexEnum.PRODUCT.getIndexName())
                //根据传入排序字段和方式sort
                .sort(s -> s.field(f -> f.field(sortField).order(sortOrder)))
                //再根据id升序排
                .sort(s -> s.field(f -> f.field(ProductDocument.Fields.id).order(SortOrder.Asc)))
                //过滤条件，必须在分类当中
                .query(q -> q.bool(b -> b
                        .must(m -> m
                                        .terms(t -> t.field(ProductDocument.Fields.categoryId)
                                                .terms(f -> f.value(categoryIdList.stream().map(FieldValue::of).toList())
                                                ))
                                //商品必须是启用状态
                        ).must(m -> m.term(t -> t
                                .field(ProductDocument.Fields.status)
                                .value(CommonStatus.ACTIVE.getValue())
                        ))
                ))
                //深度分页（传入上一次分页的开始游标值和开始商品id）
                .searchAfter(Arrays.asList(FieldValue.of(sortValue),
                        FieldValue.of(productId)
                ))
                .size(limit)
                .build();

        //es查询
        try {
            SearchResponse<ProductDocument> searchResponse = esClient.search(searchRequest, ProductDocument.class);
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("es 游标 limit 查询失败");
        }

    }

    /**
     * 根据查询种类和分类 id 首次进行游标查询 (无需开始游标)
     * @param productSortTypeEnum 商品排序格式
     * @param categoryIdList 分类 id 集合
     * @param limit 查询数
     * @return 商品文档列表
     */
    @Override
    public List<ProductDocument> searchLimitByProductSortTypeAndCategoryIdList(ProductSortTypeEnum productSortTypeEnum,
                                                                               List<Long> categoryIdList,
                                                                               Integer limit) {
        //准备参数
        String sortField = productSortTypeEnum.getSortField();  //排序字段
        CommonSortTypeEnum commonSortTypeEnum = productSortTypeEnum.getCommonSortTypeEnum();
        SortOrder sortOrder = commonSortTypeEnum.isAsc()? SortOrder.Asc :SortOrder.Desc;  //排序方式

        //构造请求对象
        SearchRequest searchRequest = new SearchRequest.Builder()
                .index(EsIndexEnum.PRODUCT.getIndexName())
                //根据传入排序字段和方式sort
                .sort(s -> s.field(f -> f.field(sortField).order(sortOrder)))
                //再根据id升序排
                .sort(s -> s.field(f -> f.field(ProductDocument.Fields.id).order(SortOrder.Asc)))
                //过滤条件，必须在分类当中
                .query(q -> q.bool(b -> b
                        .must(m -> m
                                        .terms(t -> t.field(ProductDocument.Fields.categoryId)
                                                .terms(f -> f.value(categoryIdList.stream().map(FieldValue::of).toList())
                                                ))
                                //商品必须是启用状态
                        ).must(m -> m.term(t -> t
                                .field(ProductDocument.Fields.status)
                                .value(CommonStatus.ACTIVE.getValue())
                        ))
                ))
                .size(limit)
                .build();

        //es查询
        try {
            SearchResponse<ProductDocument> searchResponse = esClient.search(searchRequest, ProductDocument.class);
            return searchResponse.hits().hits().stream()
                    .map(Hit::source)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EsUnavailableException("es 首次游标 limit 查询失败");
        }


    }

}
