package com.itxindeshang.security.token;

import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

/**
 * accessToken 登出黑名单。
 * <p>
 * JWT 本身无状态，登出后只删除 refreshToken 仍会让当前 accessToken 在过期前继续可用，
 * 因此在 Redis 记录 token 指纹，TTL 与 token 剩余有效期一致。JWTFilter 和 Netty
 * 握手都会校验该黑名单；Redis 中只保存 SHA-256 指纹，不保存明文 token。
 */
public final class LoginTokenBlacklist {

    private LoginTokenBlacklist() {
    }

    public static boolean isBlacklisted(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        String key = RedisKeyGenerator.loginTokenBlacklist(fingerprint(token));
        return Boolean.TRUE.equals(RedisConnector.hasKey(key));
    }

    /**
     * 将 token 加入黑名单，TTL 取 token 的剩余有效期；已过期或 TTL 非正直接跳过。
     */
    public static void blacklist(String token, Date expiration) {
        if (token == null || token.isBlank() || expiration == null) {
            return;
        }
        long ttlMillis = expiration.getTime() - System.currentTimeMillis();
        if (ttlMillis <= 0) {
            return;
        }
        RedisConnector.opsForValue().set(
                RedisKeyGenerator.loginTokenBlacklist(fingerprint(token)),
                "1",
                ttlMillis,
                TimeUnit.MILLISECONDS
        );
    }

    /**
     * 与 JWTUtils.parseJWT 相同的归一化规则（去掉 Bearer 前缀和空白），
     * 防止通过插入空白构造出“解析结果相同、指纹不同”的绕过。
     */
    public static String fingerprint(String token) {
        String clean = token == null ? "" : token.trim();
        if (clean.startsWith("Bearer ")) {
            clean = clean.substring("Bearer ".length());
        }
        clean = clean.replaceAll("\\s", "");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(clean.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
