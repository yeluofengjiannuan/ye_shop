package com.itxindeshang.security.realm;

import com.itxindeshang.common.constant.JWTTokenClaimsConstant;
import com.itxindeshang.common.exception.InvalidCredentialsException;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.entity.SysPermission;
import com.itxindeshang.pojo.entity.SysRole;
import com.itxindeshang.pojo.entity.SysUser;
import com.itxindeshang.pojo.enums.CommonStatus;
import com.itxindeshang.security.token.JWTToken;
import com.itxindeshang.service.impl.LoginServiceImpl;
import io.jsonwebtoken.Claims;
import jakarta.annotation.Resource;
import lombok.Setter;
import org.apache.shiro.authc.*;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.authz.SimpleAuthorizationInfo;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.subject.PrincipalCollection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Setter
public class CustomRealm extends AuthorizingRealm {
    private static final Logger log = LoggerFactory.getLogger(CustomRealm.class);

    // @Lazy 必须加：CustomRealm 在 BeanPostProcessor 注册阶段就被创建，直接注入会让
    // LoginServiceImpl 也提前生成，从而拿不到事务/注解代理（register 的两次 insert 会各自自动提交）
    @Lazy
    @Resource
    private LoginServiceImpl loginServiceImpl;

    @Resource
    private CopyMapper copyMapper;

    /**
     * token类型必须是JWTToken
     * @param token the token being submitted for authentication.
     * @return
     */
    @Override
    public boolean supports(AuthenticationToken token) {
        return token instanceof JWTToken;
    }
    @Override
    protected AuthorizationInfo doGetAuthorizationInfo(PrincipalCollection principals) {
        SysUser user =(SysUser) principals.getPrimaryPrincipal();
        if (Objects.isNull(user)) {
            log.error("授权失败：用户不存在");
            throw new UnknownAccountException(ResultCode.ACCOUNT_NOT_FOUND.getMessage());
        }
        // Shiro 的 @RequiresRoles/@RequiresPermissions 只认编码：
        SimpleAuthorizationInfo authorizationInfo = new SimpleAuthorizationInfo();
        authorizationInfo.setRoles(codesOf(user.getSysRoleList(), SysRole::getRoleCode));
        authorizationInfo.setStringPermissions(codesOf(user.getSysPermissionList(), SysPermission::getPermCode));

        // 注意：doGetAuthorizationInfo 只有在鉴权（@RequiresRoles）时才会被调用
        // 对于普通接口，认证通过后并不会自动调用这里，所以 BaseContext 必须在认证阶段（doGetAuthenticationInfo）或 Filter 中设置
        return authorizationInfo;
    }

    /**
     * 取编码集合：集合为空或编码为 null 时跳过，避免脏数据把鉴权打成 500
     */
    private static <T> Set<String> codesOf(Collection<T> items, Function<T, String> getter) {
        if (items == null || items.isEmpty()) {
            return Collections.emptySet();
        }
        return items.stream()
                .map(getter)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    @Override
    protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) throws AuthenticationException {
        JWTToken jwtToken = (JWTToken) token;
        String tokenChecked = (String) jwtToken.getCredentials();
        String userId = (String) jwtToken.getPrincipal();
        Claims claims = jwtToken.getClaims(); // 直接获取 Filter 解析好的 Claims
        // 验证 userId 是否一致（双重校验）
        //TODO 此处可以优化为缓存,记得换常量
        String jwtUserId = claims.get(JWTTokenClaimsConstant.SYS_USER_ID).toString();
        if (!userId.equals(jwtUserId)) {
            log.error("Token篡改：传入userId={}，JWT解析userId={}", userId, jwtUserId);
              throw new InvalidCredentialsException(ResultCode.TOKEN_SIGNATURE_ERROR.getMessage());
        }
        //查询用户角色和权限，这里是查redis的，如果redis没有就查sql更新redis
        // 查询用户（带角色和权限）
        Map<String, Object> userMap = RedisConnector.opsForHash().entries(RedisKeyGenerator.loginUser(Long.parseLong(userId)));
        if (userMap.isEmpty()) {
            SysUser user = loginServiceImpl.getSysUserByUserIdWithRolesAndPermissions(Long.valueOf(userId));
            if (Objects.isNull(user)){
                throw new UnknownAccountException(ResultCode.NO_TOKEN.getMessage());
            }
            UserInfo userInfo = copyMapper.sysUserToUserInfo(user);
            //TODO:这里就是没有检验导致出问题
            loginServiceImpl.setUserInfoToRedis(user, userInfo);
            user.setUserInfo(userInfo);
            // 凭证必须是 token 字符串：Shiro 默认的 SimpleCredentialsMatcher 会把它和
            // 提交上来的 JWTToken.getCredentials()（String）做 equals，传 JWTToken 对象必然不相等
            return new SimpleAuthenticationInfo(user, tokenChecked, this.getName());
        }
        //TODO:为什么查到能出现isNotEnable
        if (!userMap.get(SysUser.Fields.isEnable).equals(CommonStatus.ACTIVE.getNumber())) {
            throw new DisabledAccountException(ResultCode.ACCOUNT_LOCKED.getMessage());

        }

        List<SysRole> sysRoleList = (List<SysRole>) userMap.get(SysUser.Fields.sysRoleList);
        List<SysPermission> sysPermissionList = (List<SysPermission>) userMap.get(SysUser.Fields.sysPermissionList);
        UserInfo userInfo = (UserInfo) userMap.get(SysUser.Fields.userInfo);

        //TODO：这里的校验其实是有问题，出现空集合还能通过，后续记得更改，现在可以通过方便测试而已
        if (Objects.isNull(sysRoleList) || Objects.isNull(sysPermissionList) || Objects.isNull(userInfo)) {
            throw new UnknownAccountException(ResultCode.NO_TOKEN.getMessage());

        }
        SysUser user = SysUser.builder()
                .id(Long.valueOf(userId))
                .sysRoleList(sysRoleList)
                .sysPermissionList(sysPermissionList)
                .userInfo(userInfo)
                .build();
        //TODO：检验是否有问题
        return new SimpleAuthenticationInfo(user, tokenChecked, this.getName());
    }
}
