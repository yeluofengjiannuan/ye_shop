package com.itxindeshang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.itxindeshang.common.result.LoginInfo;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.dto.UserDTO;
import com.itxindeshang.pojo.entity.SysUser;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

public interface LoginService extends IService<SysUser> {
    Result<LoginInfo> loginByAccount(@NotNull UserDTO userDTO);

    Result<Map<String, Object>> refreshToken(@NotBlank String refreshToken);

    /**
     * 退出当前会话：拉黑 accessToken，并删除属于当前用户的 refreshToken。
     *
     * @param accessToken  当前请求 Authorization 头（含 Bearer 前缀）
     * @param refreshToken 登录返回的 refreshToken；旧版前端可不传
     */
    Result<Void> logout(String accessToken, String refreshToken);

    SysUser getSysUserByUserIdWithRolesAndPermissions(Long userId);

    Result<Void> register(@NotBlank String username, @NotBlank String password, @NotBlank String phone);

    Result<UserInfo> getUser();
}
