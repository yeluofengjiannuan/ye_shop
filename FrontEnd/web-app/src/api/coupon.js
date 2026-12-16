/**
 * 优惠券（需要登录）
 * activity        -> 可领取的券模版（上架中）
 * receive         -> 领取，query 参数 couponId + quantity（quantity 必填，且必须等于 perUserQty）
 * myList          -> 我持有的券：unusedCount / lockedCount / expireTime + 模板范围、上限、状态和可用性
 */
import { get, post } from './request'

/**
 * 领券中心：返回当前用户维度的 receiveState / canReceive / remainingQty。
 */
export const fetchCouponActivity = () => get('/api/coupon/activity', { auth: true })

/**
 * myList 已直接返回 useScope / maxDiscount / couponStatus / usable；
 * 下架券只要用户券自身未过期、还有未使用数量，前端仍应允许选择。
 * 领券落库后的用户列表缓存由后端消费端清理。
 */
export const fetchMyCoupons = () => get('/api/coupon/myList', { auth: true })

/** quantity 必须传活动里的 perUserQty：后端要求整组领取，传 1 会直接返回 5008。 */
export const receiveCoupon = (couponId, quantity) =>
  post('/api/coupon/receive', { auth: true, params: { couponId, quantity } })

/** 券类型：1 满减 / 2 折扣 / 3 无门槛 */
export const COUPON_TYPE = { 1: '满减券', 2: '折扣券', 3: '无门槛券' }
export const couponTypeText = (type) => COUPON_TYPE[type] || '优惠券'

/** 券模板状态：后端 Coupon 实体里的枚举目前按名称序列化，这里同时兼容枚举名和数值码。 */
export const COUPON_STATUS = {
  0: '草稿', 1: '已上架', 2: '已下架', 3: '已过期',
  DRAFT: '草稿',
  ON_SHELF: '已上架',
  OFF_SHELF: '已下架',
  EXPIRED: '已过期'
}
export const couponStatusText = (status) => COUPON_STATUS[status] || '未知'

/** 使用范围：1 全场 / 2 指定商品 / 3 指定分类 */
export const COUPON_SCOPE = { 1: '全场通用', 2: '指定商品', 3: '指定分类' }
export const couponScopeText = (scope) => COUPON_SCOPE[scope] || '未知范围'

/** 面额展示文案 */
export function couponFace(c) {
  if (!c) return ''
  if (c.type === 2) {
    const d = Number(c.discountAmount || 0)
    // 0.80 这种是折扣率；如果是 80 这种百分数也兼容
    const zhe = d <= 1 ? d * 10 : d / 10
    return `${Number(zhe.toFixed(1))} 折`
  }
  return `¥${Number(c.discountAmount || 0)}`
}

/** 门槛文案 */
export function couponCond(c) {
  if (!c) return ''
  if (c.type === 3 || !Number(c.conditionAmount)) return '无门槛'
  return `满 ¥${Number(c.conditionAmount)} 可用`
}

/** 后端日期字符串转 Date：兼容 `yyyy-MM-dd HH:mm:ss` 和 ISO。 */
function parseCouponTime(value) {
  if (!value) return null
  const t = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(t.getTime()) ? null : t
}

/** 用户券是否已过期（expireTime）。 */
export const isExpired = (c) => {
  const t = parseCouponTime(c?.expireTime)
  return !!t && t.getTime() < Date.now()
}

/**
 * 用户券是否达到使用门槛。
 * 与后端计算规则对齐：满减券、折扣券配置了 conditionAmount 时都要校验。
 */
export const isCouponThresholdMet = (c, total) => {
  if (!c) return true
  const type = Number(c.type)
  if (type !== 1 && type !== 2) return true
  const threshold = Number(c.conditionAmount || 0)
  return threshold <= 0 || Number(total || 0) >= threshold
}

/**
 * 计算某张券对给定金额的抵扣
 * type 2 使用 myList 里的 maxDiscount
 */
export function calcDiscount(c, total) {
  const t = Number(total || 0)
  if (!c || t <= 0) return 0
  if (c.type === 3) return Math.min(Number(c.discountAmount || 0), t)
  if (c.type === 1) {
    return t >= Number(c.conditionAmount || 0) ? Math.min(Number(c.discountAmount || 0), t) : 0
  }
  if (c.type === 2) {
    const rate = Number(c.discountAmount || 1)
    const raw = t * (1 - rate)
    const cap = Number(c.maxDiscount || 0)
    const capped = cap > 0 ? Math.min(raw, cap) : raw
    return Math.min(Number(capped.toFixed(2)), t)
  }
  return 0
}

/** 领券时一次领取的数量：后端要求 quantity 必须等于 perUserQty，否则直接返回 5008。 */
export const couponReceiveQty = (activity) => {
  const n = Number(activity?.perUserQty)
  return Number.isFinite(n) && n > 0 ? n : 1
}
