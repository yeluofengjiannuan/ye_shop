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

    SysUser getSysUserByUserIdWithRolesAndPermissions(Long userId);

    Result<Void> register(@NotBlank String username, @NotBlank String password, @NotBlank String phone);

    Result<UserInfo> getUser();
}
