/**
 * 统一请求层（商城端、后台端共用）
 *
 * 后端返回体固定是 { success, code, message, data }，这里统一解包：
 *   - success=false 或 HTTP 非 2xx -> 抛出 ApiError（带 code / status）
 *   - 正常 -> 直接返回 data
 *
 * auth 选项：
 *   false / 不传  不带 token
 *   true          带商城端 token（ye_token）
 *   'admin'       带后台 token（ye_admin_token）
 *   token         显式指定 accessToken；退出登录时本地会话已经清掉，仍需带旧 token 调后端
 *
 * 带 token 的请求如果返回 401，会清掉对应端的登录态并广播
 * `ye:unauthorized`，由 main.js 决定是否需要跳登录页。
 *
 * [BACKEND-TODO] 需要后端：统一错误上报/埋点接口；当前降级：各页面 toast 提示，未集中收集。
 */
import { clearSession, readToken } from '../utils/storage'

export class ApiError extends Error {
  constructor(message, code, status) {
    super(message || '请求失败')
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }

  get isUnauthorized() {
    return this.status === 401 || this.code === 401
  }
}

const TIMEOUT = 10000

function authScope(auth) {
  if (auth === 'admin') return 'admin'
  return auth ? 'user' : ''
}

function tokenFor(scope) {
  return scope ? readToken(scope) : ''
}

function notifyUnauthorized(scope) {
  clearSession(scope)
  window.dispatchEvent(new CustomEvent('ye:unauthorized', { detail: { scope } }))
}

async function request(path, { method = 'GET', params, body, auth = false, token: explicitToken } = {}) {
  const url = new URL(path, window.location.origin)
  if (params) {
    Object.entries(params).forEach(([k, v]) => {
      if (v !== undefined && v !== null && v !== '') url.searchParams.append(k, v)
    })
  }

  const scope = authScope(auth)
  const headers = {}
  if (body) headers['Content-Type'] = 'application/json'
  const token = explicitToken || tokenFor(scope)
  if (token) headers.Authorization = token.startsWith('Bearer ') ? token : `Bearer ${token}`

  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), TIMEOUT)

  let res
  try {
    res = await fetch(url, {
      method,
      headers,
      body: body ? JSON.stringify(body) : undefined,
      signal: controller.signal
    })
  } catch (e) {
    throw new ApiError(e.name === 'AbortError' ? '请求超时' : '网络异常', 'NETWORK')
  } finally {
    clearTimeout(timer)
  }

  const text = await res.text()
  let payload = null
  try {
    payload = text ? JSON.parse(text) : null
  } catch {
    /* 非 JSON（比如 Shiro 的 401 空响应）就当没有 body */
  }

  if (!res.ok) {
    if (scope && (res.status === 401 || payload?.code === 2001)) {
      notifyUnauthorized(scope)
    }
    throw new ApiError(payload?.message || `HTTP ${res.status}`, payload?.code, res.status)
  }
  if (payload && payload.success === false) {
    if (scope && payload.code === 2001) notifyUnauthorized(scope)
    throw new ApiError(payload.message, payload.code, res.status)
  }
  return payload ? payload.data : null
}

export const get = (path, options) => request(path, { ...options, method: 'GET' })
export const post = (path, options) => request(path, { ...options, method: 'POST' })
export const put = (path, options) => request(path, { ...options, method: 'PUT' })
export const del = (path, options) => request(path, { ...options, method: 'DELETE' })
