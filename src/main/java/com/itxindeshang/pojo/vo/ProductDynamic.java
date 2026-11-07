package com.itxindeshang.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 商品动态数据缓存（单独一个短 TTL 的 key）
 * <p>
 * 库存和销量会被订单随时改变，不适合和商品静态信息放在同一个 24 小时的缓存里，
 * 否则下单后详情页最长一天看不到新库存。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductDynamic {

    /**
     * 商品总库存
     */
    private Long stock;

    /**
     * 销量
     */
    private Long salesCount;

    /**
     * 各规格库存：规格 id -> 库存
     */
    private Map<Long, Integer> specStocks;
}
