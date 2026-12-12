package com.itxindeshang.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 布隆过滤器参数
 * <p>
 * 容量（expected_insertions）决定位数组大小：容量给小了，实际元素一多，误判率会按指数上涨。
 * 例如 expected=1 万、fpp=1% 时位数组约 95,850 bit；塞进 1.9 万个元素后误判率会变成
 * (1 - e^(-7×18983/95850))^7 ≈ 13%，防穿透基本失效。所以这里按「商品量上限」给足。
 */
@Data
@Component
@ConfigurationProperties(prefix = "bloom.product")
public class BloomFilterProperties {

    /**
     * 预计商品数量上限（不是当前数量，要给未来留余量）
     */
    private long expectedInsertions = 200_000L;

    /**
     * 允许的误判率，1% = 0.01
     */
    private double falseProbability = 0.01;
}
