package com.itxindeshang.security.token;

import com.itxindeshang.common.constant.JWTTokenClaimsConstant;
import com.itxindeshang.util.JWTUtils;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("accessToken 黑名单指纹与 JWT 唯一性")
class LoginTokenBlacklistTest {

    private static final String TEST_SECRET = "test_secret_key_for_login_logout_unit_test_1234567890";

    @Test
    @DisplayName("指纹忽略 Bearer 前缀和空白，避免通过改写空白绕过黑名单")
    void fingerprint_normalizesBearerPrefixAndWhitespace() {
        String raw = "a.b.c";
        String expected = LoginTokenBlacklist.fingerprint(raw);

        assertThat(LoginTokenBlacklist.fingerprint("Bearer " + raw)).isEqualTo(expected);
        assertThat(LoginTokenBlacklist.fingerprint("Bearer   a. b.c ")).isEqualTo(expected);
    }

    @Test
    @DisplayName("同一秒连续签发的 accessToken 也不相同，重新登录不会被旧黑名单误伤")
    void createJwt_containsUniqueJti() {
        String first = JWTUtils.createJWT(
                TEST_SECRET, 7_200_000L, Map.of(JWTTokenClaimsConstant.SYS_USER_ID, "2"));
        String second = JWTUtils.createJWT(
                TEST_SECRET, 7_200_000L, Map.of(JWTTokenClaimsConstant.SYS_USER_ID, "2"));

        assertThat(first).isNotEqualTo(second);
        Claims claims = JWTUtils.parseJWT(TEST_SECRET, "Bearer " + first);
        assertThat(claims.getId()).isNotBlank();
    }
}
