/**
 * localStorage 访问统一收口。
 *
 * 商城端和后台端登录态必须隔离：
 *   ye_token / ye_refresh_token / ye_user                        商城
 *   ye_admin_token / ye_admin_refresh_token / ye_admin_user      后台
 *   ye_admin_roles                                               后台
 * 除了这个文件，其他代码不要直接拼这些 key。
 */
export const STORAGE_KEYS = Object.freeze({
  userToken: 'ye_token',
  userRefreshToken: 'ye_refresh_token',
  user: 'ye_user',
  adminToken: 'ye_admin_token',
  adminRefreshToken: 'ye_admin_refresh_token',
  adminUser: 'ye_admin_user',
  adminRoles: 'ye_admin_roles'
})

export function readJson(key) {
  try {
    const raw = localStorage.getItem(key)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

export function writeJson(key, value) {
  if (value === null || value === undefined) localStorage.removeItem(key)
  else localStorage.setItem(key, JSON.stringify(value))
}

export function readToken(scope = 'user') {
  const key = scope === 'admin' ? STORAGE_KEYS.adminToken : STORAGE_KEYS.userToken
  return localStorage.getItem(key) || ''
}

export function writeToken(scope, token) {
  const key = scope === 'admin' ? STORAGE_KEYS.adminToken : STORAGE_KEYS.userToken
  if (token) localStorage.setItem(key, token)
  else localStorage.removeItem(key)
}

export function readRefreshToken(scope = 'user') {
  const key = scope === 'admin' ? STORAGE_KEYS.adminRefreshToken : STORAGE_KEYS.userRefreshToken
  return localStorage.getItem(key) || ''
}

export function writeRefreshToken(scope = 'user', token) {
  const key = scope === 'admin' ? STORAGE_KEYS.adminRefreshToken : STORAGE_KEYS.userRefreshToken
  if (token) localStorage.setItem(key, token)
  else localStorage.removeItem(key)
}

/** 清掉某一端的全部登录态（退出成功、401 时调用） */
export function clearSession(scope = 'user') {
  if (scope === 'admin') {
    localStorage.removeItem(STORAGE_KEYS.adminToken)
    localStorage.removeItem(STORAGE_KEYS.adminRefreshToken)
    localStorage.removeItem(STORAGE_KEYS.adminUser)
    localStorage.removeItem(STORAGE_KEYS.adminRoles)
    return
  }
  localStorage.removeItem(STORAGE_KEYS.userToken)
  localStorage.removeItem(STORAGE_KEYS.userRefreshToken)
  localStorage.removeItem(STORAGE_KEYS.user)
}
