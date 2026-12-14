package com.itxindeshang;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 启动整个 Spring 容器的冒烟测试：需要 MySQL / Redis / ES / RocketMQ 都在线。
 * 默认跳过，避免 mvn test 依赖外部中间件；本地中间件都起来时加 -Dintegration.env=true 再跑。
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "integration.env", matches = "true")
@DisplayName("Spring 容器启动冒烟（默认跳过，-Dintegration.env=true 开启）")
class YeShopApplicationTests {

    @Test
    void contextLoads() {
    }

}
