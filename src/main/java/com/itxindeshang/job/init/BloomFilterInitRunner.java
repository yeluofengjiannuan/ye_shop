package com.itxindeshang.job.init;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.itxindeshang.pojo.entity.Product;
import com.itxindeshang.pojo.enums.CommonStatus;
import com.itxindeshang.service.ProductService;
import com.itxindeshang.util.BloomFilterUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
public class BloomFilterInitRunner implements ApplicationRunner {

    @Resource
    private BloomFilterUtils bloomFilterUtils;

    @Resource
    private ProductService productService;


    @Override
    public void run(ApplicationArguments args) {
        log.info("初始化 布隆过滤器 ...");
        initBloomFilter();
    }


    private void initBloomFilter() {
        long start = System.currentTimeMillis();
        try {
            // 查询所有状态为启用的商品ID
            // 使用 listObjs 只查询 ID 字段，提高性能
            List<Object> ids = productService.listObjs(
                    new LambdaQueryWrapper<Product>()
                            .select(Product::getId)
                            .eq(Product::getStatus, CommonStatus.ACTIVE)
            );
            List<Long> productIds = ids == null ? List.of()
                    : ids.stream().filter(id -> id instanceof Long).map(id -> (Long) id).toList();

            if (productIds.isEmpty()) {
                log.info("暂无商品数据，跳过布隆过滤器初始化");
                return;
            }
            // 一次性批量写入：逐条 add 时 1.9 万个 ID 是 1.9 万次 Redis 往返（实测 22 秒）
            long added = bloomFilterUtils.addBatch(productIds);
            log.info("布隆过滤器初始化完成，共加载 {} 个商品ID，本次新增 {} 个，耗时 {} ms",
                    productIds.size(), added, System.currentTimeMillis() - start);
        } catch (Exception e) {
            // 布隆过滤器只是防穿透的前置挡板，初始化失败不应该让应用起不来（退化为直接查库）
            log.error("布隆过滤器初始化失败，防穿透暂时失效，耗时 {} ms", System.currentTimeMillis() - start, e);
        }
    }

}
