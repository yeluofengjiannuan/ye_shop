package com.itxindeshang.util;

import com.itxindeshang.properties.BloomFilterProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.util.Collection;

@Slf4j
@Component
public class BloomFilterUtils {

    /**
     * 商品ID布隆过滤器 Key
     */
    private static final String PRODUCT_BLOOM_FILTER = "product:bloom:filter";

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private BloomFilterProperties bloomFilterProperties;

    /**
     * 初始化失败（例如 Redis 不可用）时保持 null，此时 {@link #contains} 一律返回 true
     * （"可能存在"），请求继续走 DB —— 防穿透失效但商品详情仍然可用，和 ES 那边的降级思路一致。
     */
    private RBloomFilter<Long> productBloomFilter;

    @PostConstruct
    void init() {
        try {
            long expected = bloomFilterProperties.getExpectedInsertions();
            double fpp = bloomFilterProperties.getFalseProbability();
            RBloomFilter<Long> filter = redissonClient.getBloomFilter(PRODUCT_BLOOM_FILTER);
            if (filter.tryInit(expected, fpp)) {
                log.info("布隆过滤器初始化: key={}, 预计容量={}, 误判率={}", PRODUCT_BLOOM_FILTER, expected, fpp);
            } else if (filter.getExpectedInsertions() != expected
                    || Double.compare(filter.getFalseProbability(), fpp) != 0) {
                // tryInit 只在 key 不存在时生效：容量改了必须删 key 重建，否则新配置不生效。
                // Redisson 3.x 把配置存在 {name}:config 这个 hash 里，直接 del 裸 key 是删不掉的。
                log.warn("布隆过滤器已存在且参数与配置不一致: 现有容量={}, 误判率={}; 配置容量={}, 误判率={};"
                                + "如需按新容量重建，请删除 key {}:config 后重启",
                        filter.getExpectedInsertions(), filter.getFalseProbability(),
                        expected, fpp, PRODUCT_BLOOM_FILTER);
            }
            this.productBloomFilter = filter;
        } catch (Exception e) {
            log.error("布隆过滤器初始化失败，本次启动不启用防穿透（商品详情仍然可用）", e);
            this.productBloomFilter = null;
        }
    }

    /**
     * 判断 ID 是否可能存在
     *
     * @param id 商品 ID
     * @return true 可能存在, false 一定不存在
     */
    public boolean contains(Long id) {
        // 过滤器不可用时放行，让它走 DB，避免把正常商品误判成不存在
        return productBloomFilter == null || productBloomFilter.contains(id);
    }

    /**
     * 添加 ID 到布隆过滤器
     *
     * @param id 商品 ID
     * @return true 添加成功, false 已存在或过滤器不可用
     */
    public boolean add(Long id) {
        return productBloomFilter != null && productBloomFilter.add(id);
    }

    /**
     * 批量添加（Redisson 内部按批次发命令，比逐条 add 少大量往返）
     *
     * @param ids 商品 ID 集合
     * @return 本次新增的数量
     */
    public long addBatch(Collection<Long> ids) {
        if (productBloomFilter == null || ids == null || ids.isEmpty()) {
            return 0L;
        }
        return productBloomFilter.add(ids);
    }
}
