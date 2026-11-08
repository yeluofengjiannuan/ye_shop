package com.itxindeshang.infrastructure.es.config;


import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Spring 专用 ES 配置绑定
 */
@Data
@Component
@ConfigurationProperties(prefix = "spring.elasticsearch")
public class EsProperties {
    /**
     * ES 连接地址
     */
    private String uris;

    private String username;

    private String password;

    /**
     * 建立连接超时：ES 主机不可达、连接被防火墙 DROP 时决定卡多久
     */
    private Duration connectionTimeout = Duration.ofSeconds(5);

    /**
     * 读超时：连接已建立但对端不回包时决定卡多久
     */
    private Duration socketTimeout = Duration.ofSeconds(10);
}