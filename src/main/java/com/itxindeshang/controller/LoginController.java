package com.itxindeshang.controller;

import com.itxindeshang.common.result.LoginInfo;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.dto.UserDTO;
import com.itxindeshang.pojo.entity.SysUser;
import com.itxindeshang.service.LoginService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/user")
@Tag(name ="登录注册管理")
public class LoginController {
    @Resource
    private LoginService loginService;

    /**
     * 用户使用账户密码登录
     *
     * @param userDTO
     * @return
     */
    @PostMapping("/login/account")
    public Result<LoginInfo> loginByAccount(@RequestBody @NotNull UserDTO userDTO) {
        return loginService.loginByAccount(userDTO);
    }

    /**
     * 刷新 token
     *
     * @param refreshToken
     * @return
     */
    @PostMapping("/refresh/token")
    public Result<Map<String, Object>> refreshToken(@RequestParam @NotBlank String refreshToken) {
        return loginService.refreshToken(refreshToken);
    }

    /**
     * 退出登录。
     * <p>
     * 需要当前 accessToken（走 jwt 过滤器）；refreshToken 可选，
     * 传入时会删除当前用户对应的 refreshToken。
     */
    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader("Authorization") String authorization,
                               @RequestParam(required = false) String refreshToken) {
        return loginService.logout(authorization, refreshToken);
    }

    /**
     * 获取登录用户信息
     *
     * @return
     */
    @GetMapping("/info")
    public Result<UserInfo> getUser() {
        return loginService.getUser();
    }

    /**
     * 注册
     * 测试成功
     */
    @PostMapping("/create/account")
    public Result<Void> register(@RequestParam @NotBlank String username,
                           @RequestParam @NotBlank String password,
                           @RequestParam @NotBlank String phone) {
        return loginService.register(username, password, phone);
    }

    /**
     * 获取用户角色权限详情
     */
    @GetMapping("/role/permission/get")
    public Result<SysUser> getRolePermission() {
        String userId = BaseContext.getUserId();
        SysUser sysUser = loginService.getSysUserByUserIdWithRolesAndPermissions(Long.valueOf(userId));
        return Result.success(sysUser);
    }
}
