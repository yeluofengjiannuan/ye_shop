package com.itxindeshang.infrastructure.redis.connect;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Setter;
import org.springframework.data.redis.core.*;
import org.springframework.util.Assert;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Redis 连接工具类
 */
public class RedisConnector {

    // 由配置类注入
    @Setter
    private static RedisTemplate<String, Object> redisTemplate;
    
    // 保留 ObjectMapper 引用，以便在需要时进行复杂类型转换
    private static ObjectMapper objectMapper;

    /**
     * 初始化 HashMapper (实际仅初始化 ObjectMapper)
     */
    public static void initHashMapper(ObjectMapper objectMapper) {
        Assert.notNull(objectMapper, "ObjectMapper must not be null");
        RedisConnector.objectMapper = objectMapper;
    }
    
    // ===================== 对象 <-> Hash 转换操作 =====================

    /**
     * 将对象直接存为 Hash
     */
    public static void setHashObject(String key, Object object) {
        if (object == null || objectMapper == null) {
            return;
        }
        // 使用 ObjectMapper 转 Map，确保与 JSON 序列化行为一致
        Map<String, Object> map = objectMapper.convertValue(object, new TypeReference<>() {});
        redisTemplate.opsForHash().putAll(key, map);
    }

    /**
     * 将对象存为 Hash 并设置过期时间。
     * <p>
     * 注意：直接 putAll 不会给新 key 设 TTL，漏掉 ttl 会写出「永不过期」的缓存，
     * 所以带过期的写入统一走这个方法。
     *
     * @param key     缓存 key
     * @param object  对象
     * @param timeout 过期时间
     * @param unit    时间单位
     */
    public static void setHashObject(String key, Object object, long timeout, TimeUnit unit) {
        if (object == null || objectMapper == null) {
            return;
        }
        Map<String, Object> map = objectMapper.convertValue(object, new TypeReference<>() {});
        redisTemplate.opsForHash().putAll(key, map);
        redisTemplate.expire(key, timeout, unit);
    }

    /**
     * 将 Hash 直接转为对象
     */
    public static <T> T getHashObject(String key, Class<T> clazz) {
        if (objectMapper == null) return null;
        Map<Object, Object> rawMap = redisTemplate.opsForHash().entries(key);
        if (rawMap.isEmpty()) {
            return null;
        }
        // 直接使用 ObjectMapper 将 Map 转回对象
        return objectMapper.convertValue(rawMap, clazz);
    }

    /**
     * 获取 Hash 中的单个字段并自动转换类型
     */
    public static <T> T getHashField(String key, String field, Class<T> targetClass) {
        Object value = redisTemplate.opsForHash().get(key, field);
        if (value == null) return null;
        
        // 尝试直接转换
        try {
            return objectMapper.convertValue(value, targetClass);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 获取 Hash 中的单个字段并自动转换类型 (支持 TypeReference, 用于复杂泛型如 List<ProductSpec>)
     */
    public static <T> T getHashField(String key, String field, TypeReference<T> typeReference) {
        Object value = redisTemplate.opsForHash().get(key, field);
        if (value == null) return null;

        try {
            return objectMapper.convertValue(value, typeReference);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }


    // ===================== Set 安全操作 =====================

    /**
     * 安全封装 Redis Set 的 add 方法
     * 当 key 为空 / values 为null / values 数组长度为0时，直接跳过，不执行操作、不报错
     * @param key Redis key
     * @param values 要添加的元素（可变参数）
     */
    public static void safeAddToSet(String key, Object... values) {
        // 核心校验：空key / 空参数 直接返回，不执行Redis操作
        if (key == null || key.isBlank() || values == null || values.length == 0) {
            return;
        }
        // 校验通过，执行原生add方法
        opsForSet().add(key, values);
    }

    /**
     * 通用的管道执行方法，允许自定义多条命令打包
     */
    public static List<Object> executePipelined(SessionCallback<?> sessionCallback) {
        return redisTemplate.executePipelined(sessionCallback);
    }

    // ===================== 静态获取各种操作 =====================

    public static ValueOperations<String, Object> opsForValue() {
        return redisTemplate.opsForValue();
    }

    public static HashOperations<String, String, Object> opsForHash() {
        return redisTemplate.opsForHash();
    }

    public static ListOperations<String, Object> opsForList() {
        return redisTemplate.opsForList();
    }

    public static SetOperations<String, Object> opsForSet() {
        return redisTemplate.opsForSet();
    }

    public static ZSetOperations<String, Object> opsForZSet() {
        return redisTemplate.opsForZSet();
    }

    // ===================== 通用方法 =====================

    public static Boolean delete(String key) {
        return redisTemplate.delete(key);
    }

    /**
     * 原子重命名 key。热门商品缓存用它做“双缓冲切换”：
     * 先写 copy key，再 rename 成主 key，读侧不会看到半份数据。
     */
    public static void rename(String oldKey, String newKey) {
        redisTemplate.rename(oldKey, newKey);
    }

    public static Boolean hasKey(String key) {
        return redisTemplate.hasKey(key);
    }

    public static Boolean expire(String key, long timeout, java.util.concurrent.TimeUnit unit) {
        return redisTemplate.expire(key, timeout, unit);
    }

}
