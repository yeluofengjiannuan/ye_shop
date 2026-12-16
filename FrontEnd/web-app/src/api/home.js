/**
 * 首页相关接口
 * 读接口（banner / category / product 查询）仍是 anon；
 * 商品写接口与 /api/product/admin/** 从 12/13 起要求 jwt，见 api/admin.js。
 * /api/coupon/activity 需要登录，所以带 auth。
 */
import { get } from './request'

/** 首页轮播 */
export const fetchBanners = () => get('/api/banner/list')

/** 分类树（一级分类 + children） */
export const fetchCategories = () => get('/api/category/tree')

/** 热销商品（用于「本周精选」） */
export const fetchHotProducts = async (limit = 8) => {
  const list = await get('/api/product/hot', { params: { limit } })
  return Array.isArray(list) ? list.slice(0, limit) : []
}

/** 游标分页列表（用于「猜你喜欢」，可继续加载） */
export const fetchProductFeed = async ({ querySize = 10, beginId } = {}) => {
  const data = await get('/api/product/scroll/query/list', { params: { querySize, beginId } })
  return {
    list: data?.list || [],
    nextBeginId: data?.simpleCursorCommonEntity?.sortId,
    isEnd: data?.isEnd === true
  }
}

/** 后端热搜词（最多 5 个），用于搜索框 placeholder 和空结果提示 */
let hotKeywordCache = null
export async function fetchHotKeywords() {
  if (hotKeywordCache) return hotKeywordCache
  const list = await get('/api/product/user/keyword/list')
  hotKeywordCache = Array.isArray(list) ? list.filter(Boolean) : []
  return hotKeywordCache
}

/** 按 id 批量取商品摘要（聊天里的商品卡片用） */
export const fetchProductBriefs = async (ids = []) => {
  const list = [...new Set(ids.filter(Boolean))]
  if (!list.length) return []
  const data = await get('/api/product/brief/list', { params: { productIds: list.join(',') } })
  return Array.isArray(data) ? data : []
}
