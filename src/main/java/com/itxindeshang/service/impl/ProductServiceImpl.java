package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.itxindeshang.common.constant.DataConstant;
import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.*;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.infrastructure.es.service.ProductDocumentService;
import com.itxindeshang.infrastructure.mq.utils.MqProducerUtils;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.connect.StringRedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.infrastructure.redis.properties.RedisCacheCountProperties;
import com.itxindeshang.infrastructure.redis.properties.RedisCacheTtlProperties;
import com.itxindeshang.mapper.ProductImageMapper;
import com.itxindeshang.mapper.ProductMapper;
import com.itxindeshang.mapper.ProductSpecMapper;
import com.itxindeshang.pojo.dto.ProductDTO;
import com.itxindeshang.pojo.dto.ProductUpdateDTO;
import com.itxindeshang.pojo.entity.*;
import com.itxindeshang.pojo.enums.CommonStatus;
import com.itxindeshang.pojo.enums.ProductSortTypeEnum;
import com.itxindeshang.pojo.vo.ProductDynamic;
import com.itxindeshang.pojo.vo.ProductSpecVO;
import com.itxindeshang.pojo.vo.SimpleProductVO;
import com.itxindeshang.service.*;
import com.itxindeshang.util.BloomFilterUtils;
import com.itxindeshang.util.JacksonUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static java.lang.Thread.sleep;

@Slf4j
@Service
public class ProductServiceImpl extends ServiceImpl<ProductMapper, Product> implements ProductService {
    //TODO:查询商品浏览量提高在redis展示修改，身份唯一标识防止浏览量暴涨，后续补充redis相关
    //TODO:前端如果传个 "abc" productId 的校验就是问题了，要解决

    @Resource
    private ProductMapper productMapper;

    @Resource
    private CopyMapper copyMapper;

    @Resource
    private CategoryService categoryService;

    @Resource
    private  RedisCacheTtlProperties redisCacheTtlProperties;

    @Resource
    private CollectionService collectionService;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private ProductSpecService productSpecService;

    @Resource
    private ProductImageService productImageService;

    @Resource
    private ProductImageMapper productImageMapper;

    @Resource
    private ProductSpecMapper productSpecMapper;

    @Resource
    private SyncTaskService syncTaskService;

    @Resource
    private MqProducerUtils mqProducerUtils;

    @Resource
    private ProductDocumentService productDocumentService;

    @Resource
    private RedisCacheCountProperties redisCacheCountProperties;

    @Resource
    private BloomFilterUtils bloomFilterUtils;

    @Resource(name = "executorSchedulerCommon")
    private ThreadPoolTaskExecutor threadPoolExecutor;

    /**
     *  新增商品
     * @param productDTO
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Long> addProduct(ProductDTO productDTO) {
        Product product = copyMapper.productDTOToProduct(productDTO);

        Category category = categoryService.getById(product.getCategoryId());
        List<ProductImage> images =productDTO.getImageUrls();
        List<ProductSpec> specList = productDTO.getSpecList();
        if (CollectionUtils.isEmpty(images) || CollectionUtils.isEmpty(specList)) {
//            throw new ProductException(MessageConstant.PRODUCT_IMAGE_OR_SPEC_EMPTY);
            throw new BusinessException(ResultCode.PRODUCT_IMAGE_OR_SPEC_EMPTY.getCode(), ResultCode.PRODUCT_IMAGE_OR_SPEC_EMPTY.getMessage());
        }
        if (category == null) {
            throw new BusinessException(ResultCode.CATEGORY_NOT_FOUND.getCode(), ResultCode.CATEGORY_NOT_FOUND.getMessage());
        }
        Long categoryParentId = category.getParentId();
        //商品不得出现在第一级分类
        //TODO:这是二级分类下才能这样，后续考虑增加分级代码无法复用，考虑优化
        if (DataConstant.ZERO_LONG.equals(categoryParentId)) {
            //TODO:事务只认异常，这里要抛异常
            //业务异常，商品不得出现在第一级分类
            throw new BusinessException(ResultCode.PRODUCT_CATEGORY_INVALID.getCode(), ResultCode.PRODUCT_CATEGORY_INVALID.getMessage());
        }
        product.setStatus(CommonStatus.INACTIVE);
        product.setViewCount(DataConstant.ZERO_LONG);
        product.setSalesCount(DataConstant.ZERO_LONG);
        boolean isSuccess = save(product);
        if (!isSuccess) {
            //业务异常，商品新增失败
            throw new BusinessException(ResultCode.DB_SAVE_FAILED.getCode(), ResultCode.DB_SAVE_FAILED.getMessage());
        }
        Long productId = product.getId();
        images.forEach(image -> {
            image.setProductId(productId);
            image.setId(null);
        });
        specList.forEach(spec -> {
            spec.setProductId(productId);
            spec.setId(null);
        });
        isSuccess = productSpecService.saveBatch(specList);
        if (!isSuccess) {
//            throw new ProductException(MessageConstant.SQL_MESSAGE_SAVE_ERROR);
            throw new BusinessException(ResultCode.DB_SAVE_FAILED.getCode(), ResultCode.DB_SAVE_FAILED.getMessage());
        }
        isSuccess = productImageService.saveBatch(images);
        if (!isSuccess) {
//            throw new ProductException(MessageConstant.SQL_MESSAGE_SAVE_ERROR);
            throw new BusinessException(ResultCode.DB_SAVE_FAILED.getCode(), ResultCode.DB_SAVE_FAILED.getMessage());
        }
        lambdaUpdate()
                .eq(Product::getId, productId)
                // 让数据库自己求和，Java 一行代码搞定！
                .setSql("stock = (SELECT IFNULL(SUM(stock), 0) FROM product_spec WHERE product_id = " + productId + ")")
                // 让数据库自己求最低规格价
                .setSql("price = (SELECT IFNULL(MIN(price), 0) FROM product_spec WHERE product_id = " + productId + ")")
                .setSql("enterprise_price = (SELECT IFNULL(MIN(enterprise_price), 0) FROM product_spec WHERE product_id = " + productId + ")")
                .update();
        //改为写本地消息表，由 SyncTaskWorker 异步保存到 es：
        //事务回滚时任务一起回滚，不会出现「库没改、es 改了」
        //添加id布隆过滤器进
        bloomFilterUtils.add(productId);
        syncTaskService.recordProduct(productId);
        return Result.success(productId);
    }
    /**
     * 游标查询分类下所有商品列表
     * @return
     */
    @Override
    public Result<CursorCommonResult> getCategoryProductList(CursorCommonEntity cursorCommonEntity, Long categoryId,boolean isFirstCategoryId) {
        //在值相同时确保不重复
        Long sortId = cursorCommonEntity.getSortId();
        String sortType = cursorCommonEntity.getSortType();
        String sortValue = cursorCommonEntity.getSortValue();
        ProductSortTypeEnum productSortTypeEnum = parseSortType(sortType);
        //上一次查询的最后值/定位
        Integer querySize = cursorCommonEntity.getQuerySize();
        //通过es查询
        List<ProductDocument> productDocuments = productDocumentService.searchByCursorByCategoryId(
                querySize, productSortTypeEnum, sortValue, sortId, categoryId, isFirstCategoryId);
        List<SimpleProductVO> queryList =productDocuments.stream().map(copyMapper::ProductDocumentToSimpleProductVO).toList();
        return getCursorCommonResult(queryList,querySize, productSortTypeEnum, sortType);//FIXME：这里的游标记得处理
    }

    /**
     * 游标分类查询简介商品列表
     * @param cursorCommonEntity 分类游标通用实体
     * @param keyword 关键词
     * @return 分类游标通用实体
     */
    //TODO:空传判断AOP
    @Override
    public Result<CursorCommonResult> searchProductList(CursorCommonEntity cursorCommonEntity, String keyword) {
        Integer querySize = cursorCommonEntity.getQuerySize();
        String sortType = cursorCommonEntity.getSortType();
        Long sortId = cursorCommonEntity.getSortId();
        String sortValue = cursorCommonEntity.getSortValue();
        //将sortType转成枚举
        ProductSortTypeEnum productSortTypeEnum = parseSortType(sortType);
        //对sortValue进行格式化
        sortValue = ProductSortTypeEnum.filterFormatSortValue(productSortTypeEnum, sortValue);
        //es查询
        List<ProductDocument> productDocuments = productDocumentService.searchByCursorByName(
                querySize, productSortTypeEnum, sortValue, sortId, keyword);
        List<SimpleProductVO> queryList =productDocuments.stream().map(copyMapper::ProductDocumentToSimpleProductVO).toList();
        return getCursorCommonResult(queryList,querySize, productSortTypeEnum, sortType);
    }

    /**
     * 解析排序方式，非法值转成 1001 参数错误
     * <p>
     * ProductSortTypeEnum.getByValue 抛的是 IllegalArgumentException，
     * 不在这里接住就会掉进全局 500 兜底，前端看到「服务器异常」，实际只是参数传错。
     */
    private ProductSortTypeEnum parseSortType(String sortType) {
        try {
            return ProductSortTypeEnum.getByValue(sortType);
        } catch (IllegalArgumentException e) {
            throw ResultCode.PARAM_INVALID.exception("无效的排序方式: " + sortType);
        }
    }

    /**
     * 根据商品id查询商品详情
     * @param productId 商品id
     * TODO：后续看是否加事务
     * @return
     */
    @Override
    public Result<Product> getProductDetail(Long productId,boolean isLogin) {
        if (!bloomFilterUtils.contains(productId)) {
//            return Result.error(MessageConstant.PRODUCT_NOT_FOUND);
            throw new BusinessException(ResultCode.PRODUCT_NOT_FOUND.getCode(), ResultCode.PRODUCT_NOT_FOUND.getMessage());
        }
        //TODO:这里要增加浏览量的，redis储存加异步增加
        //方案：uv:product:{id}:{今天日期} {userId},ttl 7天吗，还要考虑异步存硬件如clickHouse，看来得后续rocketmq补充功能了,那现在就先在第一次查出redis的情况下先存sql
        //这个常量思考下
        /*if (StringUtils.isBlank(productId)) {
            return Result.error(MessageConstant.TOM_CAT_ERROR);
        }*/
        Long userIdLong = null;
        if (isLogin) {
            String userId  = BaseContext.getUserId();
            userIdLong = StringUtils.isNotBlank(userId) ? Long.valueOf(userId) : null;
        }
        //第一步：查商品缓存（静态信息 24h + 动态信息 60s，见 loadStaticProduct/applyDynamic）
        Product resultProduct = loadStaticProduct(productId);
        applyDynamic(resultProduct);

// 第二步：异步记录浏览量
//如果上面查不到数据，直接跳过后续逻辑
        if (resultProduct != null && userIdLong != null) {
            String productViewKey = RedisKeyGenerator.productView(productId, userIdLong);
            Boolean isFirstView = RedisConnector.opsForValue().setIfAbsent(productViewKey, "1", 7, TimeUnit.DAYS);
            if (Boolean.TRUE.equals(isFirstView)) {
                String countKey = RedisKeyGenerator.productViewCount(productId);
                RedisConnector.opsForValue().increment(countKey);
                // TODO: 后续异步更新数据库,这里的逻辑后续我再优化为异步，现在直接sql加一
                try {
                    lambdaUpdate()
                            .eq(Product::getId, productId)
                            .setSql("view_count = view_count + 1") // 【修复1】：正确的字段名
                            .update();
                } catch (Exception e) {
                    // 浏览量统计属于非核心业务，即使失败也不应阻断商品详情的返回,TODO：常量修改
                    log.error("更新商品浏览量失败, productId: {}", productId, e);
                }
            }
        }
// ================= 第三步：处理收藏状态 =================
// 【修复】：同样加上 null 保护，防止空指针异常 TODO：这里有那个缓存穿透问题
        // ================= 第三步：处理收藏状态 =================
        if (resultProduct != null) {
            resultProduct.setIsCollection(CommonStatus.INACTIVE.getNumber());
            if (userIdLong != null) {
                String collectionKey = RedisKeyGenerator.productCollection(productId);

                // 1. 先查 Redis
                Set<Object> userIdSet = RedisConnector.opsForSet().members(collectionKey);

                // 2. 如果 Redis 里没有，查库回填
                if (CollectionUtils.isEmpty(userIdSet)) {
                    List<ProductCollection> productCollectionList = collectionService.lambdaQuery()
                            .eq(ProductCollection::getProductId, productId)
                            .list();

                    if (!CollectionUtils.isEmpty(productCollectionList)) {
                        // 【关键】：统一转成 String 存储，避免类型问题
                        String[] userIdArray = productCollectionList.stream()
                                .map(pc -> String.valueOf(pc.getUserId()))
                                .toArray(String[]::new);
                        RedisConnector.opsForSet().add(collectionKey, userIdArray);
                    } else {
                        // 没人收藏：用字符串标记
                        RedisConnector.opsForSet().add(collectionKey, "EMPTY");
                    }
                    RedisConnector.expire(collectionKey, redisCacheTtlProperties.getProductCollectionTtl(), TimeUnit.SECONDS);

                    // 重新从 Redis 取
                    userIdSet = RedisConnector.opsForSet().members(collectionKey);
                }

                // 3. 判断当前用户是否在收藏集合中（统一用 String 比较）
                String currentUserIdStr = String.valueOf(userIdLong);
                if (userIdSet != null && userIdSet.contains(currentUserIdStr)) {
                    resultProduct.setIsCollection(CommonStatus.ACTIVE.getNumber());
                }
            }
            return Result.success(resultProduct);
        } else {
//            return Result.error(MessageConstant.DATA_ERROR);
            throw ResultCode.PRODUCT_NOT_FOUND.exception();
        }
    }

    /**
     * 读取商品静态信息（名称/图片/价格/描述/规格结构），缓存 24 小时。
     * <p>
     * 未命中时用 Redisson 锁防击穿；商品不存在时写一个 60s 的空对象防穿透。
     * 返回值里可能带着写入缓存那一刻的库存，调用方应当紧接着调用 {@link #applyDynamic} 覆盖。
     *
     * @param productId 商品 id
     * @return 商品，不存在返回 null
     */
    private Product loadStaticProduct(Long productId) {
        String key = RedisKeyGenerator.productDetail(productId);
        Map<String, Object> cached = RedisConnector.opsForHash().entries(key);
        // size > 1 是为了放过「防穿透空对象」（只有 id 一个字段）
        if (!cached.isEmpty() && cached.size() > 1) {
            return JacksonUtils.fromMap(cached, Product.class);
        }
        String lockKey = RedisKeyGenerator.lockProductDetail(productId);
        RLock lock = redissonClient.getLock(lockKey);
        try {
            boolean isLocked = lock.tryLock(5, -1, TimeUnit.SECONDS);
            if (!isLocked) {
                // 没抢到锁，休眠重试，等对方把缓存写好
                sleep(50);
                Map<String, Object> retryMap = RedisConnector.opsForHash().entries(key);
                if (!retryMap.isEmpty() && retryMap.size() > 1) {
                    return JacksonUtils.fromMap(retryMap, Product.class);
                }
                throw ResultCode.PRODUCT_NOT_FOUND.exception();
            }
            // 双重检查
            Map<String, Object> doubleCheck = RedisConnector.opsForHash().entries(key);
            if (!CollectionUtils.isEmpty(doubleCheck) && doubleCheck.size() > 1) {
                return JacksonUtils.fromMap(doubleCheck, Product.class);
            }
            Product product = productMapper.selectByProductId(productId);
            if (Objects.isNull(product)) {
                StringRedisConnector.opsForHash().putAll(key, Map.of(Product.Fields.id, String.valueOf(productId)));
                StringRedisConnector.expire(key, 60, TimeUnit.SECONDS);
                return null;
            }
            RedisConnector.setHashObject(key, product, redisCacheTtlProperties.getProductDetailTtl(), TimeUnit.SECONDS);
            // 顺手把动态部分也预热，避免紧接着再查一次库
            writeDynamic(productId, extractDynamic(product));
            return product;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ResultCode.LOCK_ERROR.getCode(), ResultCode.LOCK_ERROR.getMessage(), ResultCode.LOCK_ERROR.getDetail(), e);
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 把库存、销量、规格库存覆盖到商品对象上。
     * <p>
     * 这些字段会被下单/取消随时改动，单独放在短 TTL 的 key 里，最多 60 秒旧值，
     * 所以订单链路不需要删任何缓存。
     *
     * @param product 商品（可为 null）
     */
    private void applyDynamic(Product product) {
        if (product == null || product.getId() == null) {
            return;
        }
        ProductDynamic dynamic = readDynamic(product.getId());
        if (dynamic == null) {
            return;
        }
        product.setStock(dynamic.getStock());
        product.setSalesCount(dynamic.getSalesCount());
        if (product.getSpecList() != null && dynamic.getSpecStocks() != null) {
            for (ProductSpec spec : product.getSpecList()) {
                Integer stock = dynamic.getSpecStocks().get(spec.getId());
                if (stock != null) {
                    spec.setStock(stock);
                }
            }
        }
    }

    /**
     * 读取动态数据：先查缓存，未命中查库并回填
     *
     * @param productId 商品 id
     * @return 动态数据，商品不存在返回 null
     */
    private ProductDynamic readDynamic(Long productId) {
        String key = RedisKeyGenerator.productDynamic(productId);
        ProductDynamic cached = RedisConnector.getHashObject(key, ProductDynamic.class);
        if (cached != null) {
            return cached;
        }
        Product product = productMapper.selectByProductId(productId);
        if (product == null) {
            return null;
        }
        ProductDynamic dynamic = extractDynamic(product);
        writeDynamic(productId, dynamic);
        return dynamic;
    }

    private void writeDynamic(Long productId, ProductDynamic dynamic) {
        if (dynamic == null) {
            return;
        }
        RedisConnector.setHashObject(RedisKeyGenerator.productDynamic(productId), dynamic,
                redisCacheTtlProperties.getProductDynamicTtl(), TimeUnit.SECONDS);
    }

    /**
     * 从商品对象里抽出会被订单改动的字段
     *
     * @param product 商品
     * @return 动态数据
     */
    private ProductDynamic extractDynamic(Product product) {
        Map<Long, Integer> specStocks = new HashMap<>();
        if (product.getSpecList() != null) {
            for (ProductSpec spec : product.getSpecList()) {
                specStocks.put(spec.getId(), spec.getStock() == null ? 0 : spec.getStock());
            }
        }
        return ProductDynamic.builder()
                .stock(product.getStock())
                .salesCount(product.getSalesCount())
                .specStocks(specStocks)
                .build();
    }

    /**
     * 商品信息变更时清掉两个缓存：静态的（价格/名称/规格结构）和动态的（库存/销量）
     *
     * @param productId 商品 id
     */
    private void evictProductCache(Long productId) {
        RedisConnector.delete(RedisKeyGenerator.productDetail(productId));
        RedisConnector.delete(RedisKeyGenerator.productDynamic(productId));
    }

    /**
     * 下架商品
     * @param productId 商品id
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Void> offShelfProduct(Long productId) {
        // 更新数据库状态为下架（假设 0 为下架状态）
        boolean isSuccess =lambdaUpdate()
                .eq(Product::getId, productId)
                .eq(Product::getStatus,CommonStatus.ACTIVE.getNumber())
                .set(Product::getStatus, CommonStatus.INACTIVE.getNumber())
                .update();
        if (!isSuccess) {
//            return Result.error(MessageConstant.DATA_ERROR);
            throw new BusinessException(ResultCode.DB_SAVE_FAILED.getCode(), ResultCode.DB_SAVE_FAILED.getMessage(), ResultCode.DB_SAVE_FAILED.getDetail());
        }
        // 下架后静态信息和库存都要重查，两个缓存一起清
        evictProductCache(productId);
        //多余的key采取ttl自然过期策略
        syncTaskService.recordProduct(productId);
        return Result.success();
    }

    /**
     * 上架商品
     * @param productId 商品id
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Void> onShelfProduct(Long productId) {
        boolean isSuccess = lambdaUpdate()
                .eq(Product::getId, productId)
                .eq(Product::getStatus,CommonStatus.INACTIVE.getNumber())
                .set(Product::getStatus, CommonStatus.ACTIVE.getNumber())
                .update();
        if (!isSuccess) {
//            return Result.error(MessageConstant.DATA_ERROR);
            throw new BusinessException(ResultCode.DB_SAVE_FAILED.getCode(), ResultCode.DB_SAVE_FAILED.getMessage(), ResultCode.DB_SAVE_FAILED.getDetail());
        }
        syncTaskService.recordProduct(productId);
        return Result.success();
    }

    /**
     * 更新商品信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<?> updateProduct(ProductUpdateDTO productUpdateDTO) {
        Product existProduct = this.getById(productUpdateDTO.getId());
        if (existProduct == null) {
//            throw new ProductException(MessageConstant.PRODUCT_NOT_FOUND);
            throw ResultCode.PRODUCT_NOT_FOUND.exception();
        }
        Product updateProduct = copyMapper.productUpdateDTOToProduct(productUpdateDTO);
        Long productId =updateProduct.getId();
        List<ProductImage> imageUrls = productUpdateDTO.getImageUrls();
        List<ProductSpec> specList = productUpdateDTO.getSpecList();
        boolean isSuccess = updateById(updateProduct);
        if (!isSuccess) {
            throw new BusinessException(ResultCode.DB_SAVE_FAILED.getCode(), ResultCode.DB_SAVE_FAILED.getMessage(), ResultCode.DB_SAVE_FAILED.getDetail());
        }
        if (!CollectionUtils.isEmpty(imageUrls)) {
            productImageMapper.delete(new LambdaQueryWrapper<ProductImage>()
                    .eq(ProductImage::getProductId, updateProduct.getId()));
            imageUrls.forEach(imageUrl -> {
                imageUrl.setId(null);
                imageUrl.setProductId(updateProduct.getId());
            });
            isSuccess = productImageService.saveBatch(imageUrls);
            if (!isSuccess) {
//                throw new ProductException(MessageConstant.SQL_MESSAGE_SAVE_ERROR);
                throw new BusinessException(ResultCode.DB_SAVE_FAILED.getCode(), ResultCode.DB_SAVE_FAILED.getMessage(), ResultCode.DB_SAVE_FAILED.getDetail());
            }
        }
        if (!CollectionUtils.isEmpty(specList)) {
            productSpecMapper.delete(new LambdaQueryWrapper<ProductSpec>()
                    .eq(ProductSpec::getProductId, updateProduct.getId()));
            specList.forEach(spec -> {
                spec.setId(null);
                spec.setProductId(updateProduct.getId());
            });
            isSuccess = productSpecService.saveBatch(specList);
            if (!isSuccess) {
//                throw new ProductException(MessageConstant.SQL_MESSAGE_SAVE_ERROR);
                throw new BusinessException(ResultCode.DB_SAVE_FAILED.getCode(), ResultCode.DB_SAVE_FAILED.getMessage(), ResultCode.DB_SAVE_FAILED.getDetail());
            }
            lambdaUpdate()
                    .eq(Product::getId,productId)
                    // 让数据库自己求和，Java 一行代码搞定！
                    .setSql("stock = (SELECT IFNULL(SUM(stock), 0) FROM product_spec WHERE product_id = " + productId + ")")
                    // 让数据库自己求最低规格价
                    .setSql("price = (SELECT IFNULL(MIN(price), 0) FROM product_spec WHERE product_id = " + productId + ")")
                    .setSql("enterprise_price = (SELECT IFNULL(MIN(enterprise_price), 0) FROM product_spec WHERE product_id = " + productId + ")")
                    .update();
        }

        // 编辑后价格/规格/库存都可能变，两个缓存一起清
        evictProductCache(updateProduct.getId());
        //异步更新es：worker 会按 id 重新查库，避免把旧对象推给 es
        syncTaskService.recordProduct(productId);
        return Result.success();
    }

    /**
     * 根据id查看符合的商品数量
     * @param productIds 商品id集合
     */
    @Override
    public int countByIds(List<Long> productIds) {
        return productMapper.countByIds(productIds);
    }

    /**
     * 获取热门商品
     */
    @Override
    public Result<List<SimpleProductVO>> getHotProduct(Integer limit) {
        if (limit > redisCacheCountProperties.getHotProductCacheSize()) {
//            throw new RuntimeException(MessageConstant.EXCEED_MAX_HOT_PRODUCT_LIMIT);
            throw new BusinessException(ResultCode.HOT_PRODUCT_LIMIT_EXCEEDED.getCode(), ResultCode.HOT_PRODUCT_LIMIT_EXCEEDED.getMessage());
        }
        //从redis里取出热门商品及其id
        HotCacheSnapshot snapshot = readHotCache();
        Map<Long, ProductDocument> docMap = new HashMap<>(snapshot.docs().size());
        for (ProductDocument productDocument : snapshot.docs()) {
            docMap.put(productDocument.getId(), productDocument);
        }
        // 热门商品本身无序，按 id 列表排序；id 和文档来自同一次 HGETALL，不会错位
        List<SimpleProductVO> list = snapshot.ids().stream()
                .map(docMap::get)
                .filter(Objects::nonNull)
                .limit(limit)
                .map(copyMapper::ProductDocumentToSimpleProductVO)
                .toList();
        return Result.success(list);
    }

    /**
     * 根据商品id和规格id查询商品规格价格
     * @param productId 商品id
     * @param specId 规格id
     */
    @Override
    public Result<?> getProductSpecPrice(Long productId, Long specId) {
        //布隆过滤器防止缓存穿透
        if (!bloomFilterUtils.contains(productId)) {
//            return Result.error(MessageConstant.DATA_ERROR);
            throw ResultCode.PRODUCT_NOT_FOUND.exception();
        }
        // 静态信息（含规格价格）+ 动态库存（短 TTL，下单后最多 60s 旧值）
        Product product = loadStaticProduct(productId);
        if (product == null) {
            throw ResultCode.PRODUCT_NOT_FOUND.exception();
        }
        applyDynamic(product);
        List<ProductSpec> productSpecList = product.getSpecList();
        if (CollectionUtils.isEmpty(productSpecList)) {
//            return Result.error(MessageConstant.DATA_ERROR);
            throw ResultCode.PRODUCT_NOT_FOUND.exception();
        }
        //初始化返回结果
        ProductSpec resultProductSpec = null;
        for (ProductSpec productSpec : productSpecList) {
            if (productSpec.getId().equals(specId)){
                resultProductSpec = productSpec;
                break;
            }
        }
        //判断是否存在这个规格
        if (Objects.isNull(resultProductSpec)) {
            //商品与规格有改动
//            return Result.error(MessageConstant.DATA_ERROR);
            throw ResultCode.PRODUCT_NOT_FOUND.exception();
        }
        //处理为VO
        ProductSpecVO productSpecVO = copyMapper.productSpecToProductSpecVO(resultProductSpec);
        productSpecVO.setProductName(product.getName());
        productSpecVO.setProductStatus(product.getStatus().getNumber());
        return Result.success(productSpecVO);
    }

    /**
     * 查询相关商品
     * @param productName 商品名称
     * @param limit 查询数量
     * @return
     */
    @Override
    public Result<List<SimpleProductVO>> getProductRelated(String productName, Integer limit) {
        List<ProductDocument> allMatchProductDocument = productDocumentService.getProductDocumentByProductNameKeyword(productName,limit +1);
        if (CollectionUtils.isEmpty(allMatchProductDocument)) {
            //后续考虑要怎么返回好点
            return Result.success();
        }
        //遍历去除同名商品
        for (ProductDocument productDocument : allMatchProductDocument) {
            if(productDocument.getName().equals(productName)){
                allMatchProductDocument.remove(productDocument);
                break;
            }
        }
        List<SimpleProductVO> result = allMatchProductDocument.stream().map(copyMapper::ProductDocumentToSimpleProductVO).toList();
        return Result.success(result);
    }

    /**
     * 滚动查询商品列表
     * @param beginId 开始查询id
     * @param querySize 查询数量
     */
    @Override
    public Result<SimpleCursorCommonResult> getSimpleProductByScrollQuery(Long beginId, Integer querySize) {
        //判断beginId是否为null，是的话给定一个随机开始查询id
        if (Objects.isNull(beginId)) {
            Long maxProductId = getMaxProductId();

            //round:将传入值+0.5并向下取整
            long maxBeginId = Math.round(maxProductId * DataConstant.QUERY_SECURITY_NUMBER);
            //max:将传入的两个值比较并返回大的值
            maxBeginId = Math.max(maxBeginId, 2);
            beginId = ThreadLocalRandom.current().nextLong(1, maxBeginId);
        }
        //es查询
        List<SimpleProductVO> resultList = productDocumentService.searchLimitAfterProductId(querySize, beginId).stream()
                .map(copyMapper::ProductDocumentToSimpleProductVO)
                .collect(Collectors.toList());

        //如果没有结果返回空集合
        if (resultList.isEmpty()) {
            return Result.success(SimpleCursorCommonResult.builder()
                    .list(Collections.emptyList())
                    .isEnd(true)
                    .build());
        }
        //查询末尾id
        Long endId = resultList.get(resultList.size() - 1).getId();
        boolean isEnd = resultList.size() < querySize;
        //打乱结果
        Collections.shuffle(resultList);
        SimpleCursorCommonEntity simpleCursorCommonEntity = SimpleCursorCommonEntity.builder()
                .sortId(endId)
                .querySize(querySize)
                .build();

        return Result.success(SimpleCursorCommonResult.builder()
                .simpleCursorCommonEntity(simpleCursorCommonEntity)
                .list(resultList)
                .isEnd(isEnd)
                .build());
    }

    /**
     * 获取es最大商品id
     */
    public Long getMaxProductId() {
        String maxProductIdKey = RedisKeyGenerator.maxProductId();
        Object maxProductIdObject = RedisConnector.opsForValue().get(maxProductIdKey);

        //如果查询结果为null
        if (Objects.isNull(maxProductIdObject)) {
            //开启线程任务查询es
            threadPoolExecutor.execute(this::initMaxProductId);
            //直接查询es返回数据
            return productDocumentService.getMaxProductDocumentId();
        }

        return Long.valueOf(maxProductIdObject.toString());
    }

    /**
     * 初始化最大商品id es -> redis
     */
    @Override
    public void initMaxProductId() {
        //查询es
        Long maxProductDocumentId = productDocumentService.getMaxProductDocumentId();
        String maxProductIdKey = RedisKeyGenerator.maxProductId();
        RedisConnector.opsForValue().set(maxProductIdKey,maxProductDocumentId);
    }

    /**
     * 获取商品简单介绍
     * @param productIds 商品id
     * @return 商品简单介绍列表
     */
    @Override
    public Result<List<SimpleProductVO>> getBriefProduct(List<Long> productIds) {
        Map<Long, SimpleProductVO> resultMap = new HashMap<>(productIds.size());
        List<SimpleProductVO> resultList = new ArrayList<>(productIds.size());
        //先进行初始化,后续value为null查询数据库数据
        for (Long id : productIds) {
            resultMap.put(id, null);
        }
        //查询es
        List<SimpleProductVO> simpleProductVOListByEs = productDocumentService.getProductDocumentByIdList(productIds).stream().map(copyMapper::ProductDocumentToSimpleProductVO).toList();
        //将es查询结果放入map
        for (SimpleProductVO s : simpleProductVOListByEs) {
            resultMap.put(s.getId(), s);
        }
        //如果es查询结果与商品id数量一致,则直接返回
        if (productIds.size() == simpleProductVOListByEs.size()) {
            for (Long id : productIds) {
                SimpleProductVO simpleProductVO = resultMap.get(id);
                resultList.add(simpleProductVO);
            }
            return Result.success(resultList);
        }
        //查询es中没有的数据库数据
        List<Long> needQueryBySQLIdList = new ArrayList<>();
        resultMap.forEach((key, value) -> {
            if (Objects.isNull(value)) {
                needQueryBySQLIdList.add(key);
            }
        });
        //查询数据库
        List<Product> list = productMapper.getBriefProduct(needQueryBySQLIdList);
        //将数据库查询结果放入map
        List<ProductDocument> productDocumentList = list.stream().map(copyMapper::productToProductDocument).toList();
        //异步通知 mq 同步商品文档到 es(防御性编程)
        if (CollectionUtils.isEmpty(productDocumentList)) {
            return Result.success(resultList);
        }
        mqProducerUtils.sendSyncSaveProductDocument(productDocumentList);

        list.stream().map(copyMapper::productToSimpleProductVO)
                .forEach(simpleProductVO -> resultMap.put(simpleProductVO.getId(), simpleProductVO));
        for (int i = 0; i < productIds.size(); i++) {
            Long id = productIds.get(i);
            SimpleProductVO simpleProductVO = resultMap.get(id);
            resultList.add(i, simpleProductVO);
        }
        return Result.success(resultList);
    }

    /**
     * 游标结果封装
     * @param queryList 查询列表
     * @param querySize 查询数量
     * @param productSortTypeEnum 商品排序种类枚举
     * @param sortType 排序种类字符串
     * @return 游标结果
     */
    private Result<CursorCommonResult> getCursorCommonResult(List<SimpleProductVO> queryList, Integer querySize, ProductSortTypeEnum productSortTypeEnum, String sortType) {
        boolean isEnd = false;
        if (CollectionUtils.isEmpty(queryList)) {
            CursorCommonResult result = CursorCommonResult.builder()
                    .isEnd(true)
                    .list(Collections.emptyList())
                    .build();
            return Result.success(result);
        }
        if (querySize > queryList.size()) {
            isEnd = true;
        }
        SimpleProductVO simpleProductVO = queryList.get(queryList.size() - 1);
//        Product endProduct = getById(productVO.getId());
        String sortValueByProduct = ProductSortTypeEnum.getSortValueByProduct(productSortTypeEnum, simpleProductVO);
        CursorCommonEntity cursorCommonEntityResult = CursorCommonEntity.builder()
                .sortType(sortType)
                .querySize(querySize)
                .sortId(simpleProductVO.getId())
                .sortValue(sortValueByProduct)
                .build();
        CursorCommonResult result = CursorCommonResult.builder()
                .isEnd(isEnd)
                .list(queryList)
                .cursorCommonEntity(cursorCommonEntityResult)
                .build();
        return Result.success(result);
    }

        /**
     * 读取热门商品快照：id 列表和文档放在同一个 hash 里，一次 HGETALL 拿到，天然原子。
     * 写入方先写 copy key，再用 RENAME 原子切换，读侧只会看到完整的旧数据或完整的新数据。
     */
    private HotCacheSnapshot readHotCache() {
        Map<String, Object> entries = RedisConnector.opsForHash().entries(RedisKeyGenerator.hotProductKey());
        if (entries.isEmpty()) {
            return new HotCacheSnapshot(Collections.emptyList(), Collections.emptyList());
        }
        // 先移除 __ids 字段，避免后续处理时被错误解析
        String idsStr = (String) entries.remove(RedisKeyGenerator.HOT_PRODUCT_IDS_FIELD);
        List<ProductDocument> docs = entries.values().stream()
                .filter(ProductDocument.class::isInstance)
                .map(ProductDocument.class::cast)
                .toList();
        List<Long> ids = new ArrayList<>(docs.size());
        if (StringUtils.isNotBlank(idsStr)) {
            for (String id : idsStr.split(",")) {
                try {
                    ids.add(Long.valueOf(id.trim()));
                } catch (NumberFormatException ignored) {
                    // 脏数据跳过
                }
            }
        }
        // 兼容旧布局：__ids 还没写入时退化成文档顺序，避免接口短暂返回空
        if (ids.isEmpty()) {
            ids = docs.stream().map(ProductDocument::getId).toList();
        }
        return new HotCacheSnapshot(ids, docs);
    }

    private record HotCacheSnapshot(List<Long> ids, List<ProductDocument> docs) {
    }
}