package com.itxindeshang.common.constant;

/**
 * 角色常量
 * <p>
 * 值必须与 sys_role.role_code 完全一致：Shiro 的 @RequiresRoles 只做字符串相等比较，
 * 不会自动补 ROLE_ 前缀，也不会把 roleName（中文）当成角色。
 */
public final class RoleConstant {

    /**
     * 超级管理员
     */
    public static final String ADMIN = "ROLE_ADMIN";

    /**
     * 普通用户
     */
    public static final String USER = "ROLE_USER";

    /**
     * sys_role 表中 ROLE_USER 的主键，注册时用来绑定角色
     */
    public static final int USER_ROLE_ID = 2;

    private RoleConstant() {
    }
}
