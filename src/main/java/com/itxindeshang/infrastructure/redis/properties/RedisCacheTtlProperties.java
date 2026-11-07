package com.itxindeshang.infrastructure.redis.properties;


import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "redis.cache.ttl")
@Data
public class RedisCacheTtlProperties {

    private long productDetailTtl;

    private long productDynamicTtl;

    private long productViewTtl;

    private long productCollectionTtl;

    private long cartTtl;

    private long orderTtl;

    private long orderUserTtl;

    private long couponUserTtl;
}
