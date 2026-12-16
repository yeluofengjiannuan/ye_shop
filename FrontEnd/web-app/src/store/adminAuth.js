/**
 * 后台登录态
 *
 * 和商城端完全隔离：ye_admin_token / ye_admin_refresh_token / ye_admin_user / ye_admin_roles。
 * 登录仍走同一个接口，但必须额外确认账号拥有 ROLE_ADMIN：
 * 后端 12/13 起给 /api/admin/** 和商品写接口加了 @RequiresRoles(ROLE_ADMIN)，
 * 普通用户即使拿到 token 也会 403。
 */
import { computed, reactive } from 'vue'
import { get, post } from '../api/request'
import {
  STORAGE_KEYS,
  clearSession,
  readJson,
  readRefreshToken,
  readToken,
  writeJson,
  writeRefreshToken,
  writeToken
} from '../utils/storage'

const ADMIN_ROLE = 'ROLE_ADMIN'

const readRoles = () => {
  const roles = readJson(STORAGE_KEYS.adminRoles)
  return Array.isArray(roles) ? roles : []
}

export const adminAuth = reactive({
  token: readToken('admin'),
  user: readJson(STORAGE_KEYS.adminUser),
  roles: readRoles()
})

export const isAdminLoggedIn = computed(() => {
  return !!adminAuth.token && adminAuth.roles.includes(ADMIN_ROLE)
})

export async function adminLogin(username, password) {
  const data = await post('/api/user/login/account', { body: { username, password } })

  // 请求层从 localStorage 读 admin token，先写入才能校验角色
  writeToken('admin', data.accessToken)
  writeRefreshToken('admin', data.refreshToken)
  adminAuth.token = data.accessToken
  adminAuth.user = data.userInfo || null

  try {
    const profile = await get('/api/user/role/permission/get', { auth: 'admin' })
    const roles = (profile?.sysRoleList || [])
      .map((role) => role.roleCode)
      .filter(Boolean)
    if (!roles.includes(ADMIN_ROLE)) {
      throw new Error('该账号没有后台管理权限')
    }
    adminAuth.roles = roles
    writeJson(STORAGE_KEYS.adminRoles, roles)
    writeJson(STORAGE_KEYS.adminUser, adminAuth.user)
    return data
  } catch (e) {
    clearAdminSession()
    throw e
  }
}

/** 只清本机后台登录态，不请求后端；401 时由请求层使用 */
export function clearAdminSession() {
  clearSession('admin')
  adminAuth.token = ''
  adminAuth.user = null
  adminAuth.roles = []
}

/** 后台退出登录：先清本地，再调后端拉黑当前 token。 */
export async function adminLogout() {
  const token = adminAuth.token
  const refreshToken = readRefreshToken('admin')
  clearAdminSession()
  if (!token) return
  try {
    await post('/api/user/logout', { token, params: { refreshToken } })
  } catch {
    /* 本地已退出；后端不可用时不阻塞退出 */
  }
}

window.addEventListener('ye:unauthorized', (event) => {
  if (event.detail?.scope !== 'admin') return
  clearAdminSession()
})
