/**
 * 后台接口（统一带后台 token：auth: 'admin'）
 *
 * 后端 12/13 起：
 *   - /api/admin/** 与商品写接口都要求 jwt + ROLE_ADMIN
 *   - 后台登录时 adminAuth 已经校验过角色
 *
 * 订单：
 *   - 后台全站订单走 /api/admin/order/**
 *   - /api/order/page/list、/api/order/page/count 仍按当前账号过滤，后台概览继续使用
 */
import { get, post, put, del } from './request'
import { SORT_TYPES } from './catalog'
import { ORDER_PAGE } from './order'

/* ---------------- 订单 ---------------- */
// 后台概览仍使用当前账号口径的接口
export const adminOrders = (pageNum = 1, pageSize = 10, pageName = ORDER_PAGE.ALL) =>
  get('/api/order/page/list', { auth: 'admin', params: { pageName, pageNum, pageSize } })
export const adminOrderCounts = () =>
  get('/api/order/page/count', { auth: 'admin' })

/** 管理端全站订单：不按当前管理员过滤，可按状态/订单号/用户 ID 筛选 */
export const adminAllOrders = ({ pageNum = 1, pageSize = 10, status, orderNo, userId } = {}) => {
  const params = { pageNum, pageSize }
  if (status) params.status = status
  if (orderNo) params.orderNo = orderNo
  if (userId) params.userId = userId
  return get('/api/admin/order/page/list', { auth: 'admin', params })
}

/** 管理员取消：只允许取消待支付订单，不受用户归属限制 */
export const adminCancelOrder = (orderNo, reason = '后台取消') =>
  put('/api/admin/order/cancel', { auth: 'admin', params: { orderNo, cancelReason: reason } })

/** 管理员发货：待发货 -> 待收货，不做物流 */
export const adminShipOrder = (orderNo) =>
  put('/api/admin/order/ship', { auth: 'admin', params: { orderNo } })

/* ---------------- 商品 ---------------- */
/**
 * 商品列表（无关键词）：游标列表 /api/product/scroll/query/list（ES）
 * 下一页把下一页游标 nextBeginId 作为 beginId 传回。
 */
export async function adminScrollProducts({ querySize = 20, beginId } = {}) {
  const data = await get('/api/product/scroll/query/list', {
    auth: 'admin',
    params: { querySize, beginId }
  })
  return {
    list: data?.list || [],
    nextBeginId: data?.simpleCursorCommonEntity?.sortId,
    isEnd: data?.isEnd === true
  }
}

/**
 * 商品列表（有关键词）：ES 搜索 /api/product/search，返回 CursorCommonResult。
 * 下一页必须带 cursor.sortId + cursor.sortValue。
 */
export async function adminSearchProducts(keyword, { querySize = 20, sortId, sortValue } = {}) {
  const data = await get('/api/product/search', {
    auth: 'admin',
    params: { keyword, sortType: SORT_TYPES.newest, querySize, sortId, sortValue }
  })
  return {
    list: data?.list || [],
    cursor: data?.cursorCommonEntity || null,
    isEnd: data?.isEnd === true
  }
}

export const adminOffShelf = (productId) =>
  put('/api/product/offShelf', { auth: 'admin', params: { productId } })
export const adminOnShelf = (productId) =>
  put('/api/product/onShelf', { auth: 'admin', params: { productId } })

/* ---------------- 轮播 ---------------- */
// [BACKEND-TODO] 需要后端：后台轮播全量列表（含已停用），否则停用后刷新就消失，无法再启用
// 当前降级：/api/banner/list 只返回 active，本页只能看到启用中的轮播
export const adminBanners = () => get('/api/banner/list')
export const adminAddBanner = (body) => post('/api/admin/banner/add', { auth: 'admin', body })
export const adminUpdateBanner = (bannerId, body) =>
  put('/api/admin/banner/update', { auth: 'admin', params: { bannerId }, body })
export const adminDeleteBanner = (id) =>
  del('/api/admin/banner/delete', { auth: 'admin', params: { id } })
export const adminOnShelfBanner = (id) =>
  put('/api/admin/banner/onShelf', { auth: 'admin', params: { id } })
export const adminOffShelfBanner = (id) =>
  put('/api/admin/banner/offShelf', { auth: 'admin', params: { id } })

/* ---------------- 优惠券 ---------------- */
/** 管理端全量优惠券（草稿/上架/下架/过期），不受 activity 缓存影响。 */
export const adminCouponList = () => get('/api/admin/coupon/list', { auth: 'admin' })
export const adminCouponOnShelf = (couponId) =>
  put('/api/admin/coupon/onShelf', { auth: 'admin', params: { couponId } })
export const adminCouponOffShelf = (couponId) =>
  put('/api/admin/coupon/offShelf', { auth: 'admin', params: { couponId } })

/* ---------------- 运维 ---------------- */
export const adminRebuildEs = () =>
  post('/api/admin/product-sync/rebuild/es', { auth: 'admin' })
