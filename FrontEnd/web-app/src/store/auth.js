/**
 * 商城端登录态
 * token / refreshToken / user 存在 localStorage 的 ye_token / ye_refresh_token / ye_user
 * （由 utils/storage.js 管理）。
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

export const auth = reactive({
  token: readToken('user'),
  user: readJson(STORAGE_KEYS.user),
  cartCount: 0
})

export const isLoggedIn = computed(() => !!auth.token)

/** 登录：返回 { accessToken, refreshToken, userInfo } */
export async function login(username, password) {
  const data = await post('/api/user/login/account', { body: { username, password } })
  writeToken('user', data.accessToken)
  writeRefreshToken('user', data.refreshToken)
  auth.token = data.accessToken
  setUser(data.userInfo || null)
  await refreshCartCount()
  return data
}

/** 更新全局缓存的用户信息，并同步 localStorage（昵称/头像修改后头部能立刻更新） */
export function setUser(user) {
  auth.user = user
  writeJson(STORAGE_KEYS.user, user)
}

/** 只改一部分用户字段，例如个人中心保存昵称后 */
export function updateCachedUser(patch) {
  setUser({ ...(auth.user || {}), ...patch })
}

/** 只清本机登录态，不请求后端；401 时由请求层使用 */
export function clearUserSession() {
  clearSession('user')
  auth.token = ''
  auth.user = null
  auth.cartCount = 0
}

/**
 * 退出登录：先清本地让界面立即退出，再带旧 token 调后端拉黑当前 accessToken、
 * 删除当前 refreshToken。网络失败不影响本地退出。
 */
export async function logout() {
  const token = auth.token
  const refreshToken = readRefreshToken('user')
  clearUserSession()
  if (!token) return
  try {
    await post('/api/user/logout', { token, params: { refreshToken } })
  } catch {
    /* 本地已退出；后端不可用时不阻塞退出 */
  }
}

/** 购物车角标：条数（不是件数），没登录直接归零 */
export async function refreshCartCount() {
  if (!auth.token) {
    auth.cartCount = 0
    return
  }
  try {
    const list = await get('/api/cart/list', { auth: true })
    auth.cartCount = Array.isArray(list) ? list.length : 0
  } catch {
    auth.cartCount = 0
  }
}

// 请求层已经清掉 localStorage，这里只负责把 reactive 状态同步成未登录
window.addEventListener('ye:unauthorized', (event) => {
  if (event.detail?.scope !== 'user') return
  clearUserSession()
})
