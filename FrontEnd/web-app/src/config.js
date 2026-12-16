/**
 * 前端图片开关
 *
 * 现状：后端已经改成相对路径存图（如 /images/product/p109.jpg），
 * 由 Spring Boot 静态资源提供（http://127.0.0.1:8080/images/product/p109.jpg）。
 * 开发/预览时 Vite 把 /images 也反代到后端（见 vite.config.js），生产走 nginx，
 * 所以前端直接用相对路径就行。
 *
 * 改成 false 会全部退回本地占位图（public/ph），联调时可临时切换。
 */
const envFlag = (value, fallback) => (value === undefined || value === '' ? fallback : value === 'true')

export const USE_REMOTE_IMAGES = envFlag(import.meta.env.VITE_USE_REMOTE_IMAGES, true)

/**
 * 判断后端返回的图片字段能不能用
 * - 绝对地址：https://… / http://…
 * - 站内相对路径：/images/product/p109.jpg
 * 排除 "https:dining-table-cover.jpg"（少斜杠）和占位字符串 "URL"
 */
export const looksLikeUrl = (u) => {
  if (typeof u !== 'string') return false
  const s = u.trim()
  if (!s || s === 'URL') return false
  return /^https?:\/\/[^\s]+$/i.test(s) || /^\/[^\s]+$/.test(s)
}

/** 本地占位图数量（public/ph/cover-01..08.svg） */
export const COVER_COUNT = 8

/** 按分类挑占位图：同一分类尽量同一张，视觉上不跳 */
export const coverFallback = (categoryId) => {
  const n = ((Number(categoryId) || 1) - 1) % COVER_COUNT
  return `/ph/cover-0${n + 1}.svg`
}

/** 兜底图：任何图挂了都落到它 */
export const COVER_PLACEHOLDER = '/ph/cover-00.svg'

/** 轮播占位图 */
export const bannerFallback = (index = 0) => `/ph/banner-0${(index % 3) + 1}.svg`

/**
 * 轮播图是否用后端图
 * 默认使用 /api/banner/list 的启用轮播（含图片和 linkUrl 跳转）；
 * 接口失败或没有数据时，HomeView 会回退到本地 3 张占位图。
 */
export const USE_REMOTE_BANNER = envFlag(import.meta.env.VITE_USE_REMOTE_BANNER, true)

/**
 * 超级管理员（客服）账号
 * 后端 sys_user 里 admin 的 id 是 6；换环境时用 .env 的 VITE_ADMIN_ID 覆盖。
 * 聊天页即使没有任何历史会话，也会把这个人固定显示在最上面。
 */
export const SUPER_ADMIN = {
  contactId: Number(import.meta.env.VITE_ADMIN_ID || 6),
  contactNickname: import.meta.env.VITE_ADMIN_NAME || '超级管理员'
}
