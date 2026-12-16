package com.itxindeshang.service.impl;

import com.itxindeshang.common.constant.JWTTokenClaimsConstant;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.mapper.UserMapper;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.properties.JWTProperties;
import com.itxindeshang.util.JWTUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mockStatic;

/**
 * 退出登录单元测试：验证 accessToken 拉黑、refreshToken 归属校验和删除行为。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("退出登录")
class LoginLogoutTest {

    private static final String TEST_SECRET = "test_secret_key_for_login_logout_unit_test_1234567890";
    private static final String REFRESH_TOKEN = "3f9d57b0-0d56-4c6a-8f31-28b9cb0d6c47";

    @Mock
    private UserMapper userMapper;

    @Mock
    private JWTProperties jwtProperties;

    @Mock
    private CopyMapper copyMapper;

    @InjectMocks
    private LoginServiceImpl loginService;

    @BeforeEach
    void setUp() {
        BaseContext.setUserInfo(UserInfo.builder().id("2").build());
    }

    @AfterEach
    void tearDown() {
        BaseContext.removeUserInfo();
    }

    @Test
    @DisplayName("退出：拉黑当前 accessToken，并删除当前用户的 refreshToken")
    void logout_blacklistsAccessToken_andDeletesOwnRefreshToken() {
        when(jwtProperties.getUserSecretKey()).thenReturn(TEST_SECRET);
        HashOperations<String, String, Object> hashOps = mock(HashOperations.class);
        ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
        String refreshKey = RedisKeyGenerator.loginRefreshToken(REFRESH_TOKEN);
        String authorization = "Bearer " + JWTUtils.createJWT(
                TEST_SECRET, 7_200_000L, Map.of(JWTTokenClaimsConstant.SYS_USER_ID, "2"));
        when(hashOps.entries(refreshKey)).thenReturn(Map.of(JWTTokenClaimsConstant.SYS_USER_ID, "2"));

        try (MockedStatic<RedisConnector> redis = mockStatic(RedisConnector.class)) {
            redis.when(RedisConnector::opsForHash).thenReturn(hashOps);
            redis.when(RedisConnector::opsForValue).thenReturn(valueOps);

            Result<Void> result = loginService.logout(authorization, REFRESH_TOKEN);

            assertThat(result.getSuccess()).isTrue();
            redis.verify(() -> RedisConnector.delete(refreshKey));
            ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
            verify(valueOps).set(keyCaptor.capture(), eq("1"), anyLong(), eq(TimeUnit.MILLISECONDS));
            assertThat(keyCaptor.getValue()).startsWith("login:blacklist:");
        }
    }

    @Test
    @DisplayName("退出：refreshToken 属于其他用户时不删除，但仍拉黑当前 accessToken")
    void logout_doesNotDeleteAnotherUsersRefreshToken() {
        when(jwtProperties.getUserSecretKey()).thenReturn(TEST_SECRET);
        HashOperations<String, String, Object> hashOps = mock(HashOperations.class);
        ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
        String refreshKey = RedisKeyGenerator.loginRefreshToken(REFRESH_TOKEN);
        String authorization = "Bearer " + JWTUtils.createJWT(
                TEST_SECRET, 7_200_000L, Map.of(JWTTokenClaimsConstant.SYS_USER_ID, "2"));
        when(hashOps.entries(refreshKey)).thenReturn(Map.of(JWTTokenClaimsConstant.SYS_USER_ID, "3"));

        try (MockedStatic<RedisConnector> redis = mockStatic(RedisConnector.class)) {
            redis.when(RedisConnector::opsForHash).thenReturn(hashOps);
            redis.when(RedisConnector::opsForValue).thenReturn(valueOps);

            Result<Void> result = loginService.logout(authorization, REFRESH_TOKEN);

            assertThat(result.getSuccess()).isTrue();
            redis.verify(() -> RedisConnector.delete(refreshKey), never());
            verify(valueOps).set(anyString(), eq("1"), anyLong(), eq(TimeUnit.MILLISECONDS));
        }
    }
}
