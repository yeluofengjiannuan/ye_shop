/**
 * 订单接口（全部需要登录）
 * 创建：POST /api/order/create，JSON body 见 OrderDTO
 * 列表：GET /api/order/page/list?pageName=allPage&pageNum=1&pageSize=10
 * 计数：GET /api/order/page/count
 * 详情：GET /api/order/detail?orderNo=
 * 取消：PUT /api/order/cancel?orderNo=&cancelReason=
 */
import { get, post, put } from './request'

/** 与后端 OrderPageEnum.pageKey 对齐 */
export const ORDER_PAGE = Object.freeze({
  ALL: 'allPage',
  PENDING_PAY: 'pendingPayPage',
  PACKAGING: 'packagingPage',
  PENDING_RECEIPT: 'pendingReceiptPage',
  PENDING_EVAL: 'pendingEvalPage'
})

/** 列表页 tab；key 直接作为后端 pageName 传，不再在前端按状态过滤 */
export const ORDER_PAGE_OPTIONS = Object.freeze([
  { key: ORDER_PAGE.ALL, label: '全部' },
  { key: ORDER_PAGE.PENDING_PAY, label: '待付款' },
  { key: ORDER_PAGE.PACKAGING, label: '打包中' },
  { key: ORDER_PAGE.PENDING_RECEIPT, label: '待收货' },
  { key: ORDER_PAGE.PENDING_EVAL, label: '待评价' }
])

export const createOrder = (payload) => post('/api/order/create', { auth: true, body: payload })

export const fetchOrders = (pageName = ORDER_PAGE.ALL, pageNum = 1, pageSize = 10) =>
  get('/api/order/page/list', { auth: true, params: { pageName, pageNum, pageSize } })

/** 各 tab 的数量；后端一次返回，避免前端发 5 个 count */
export const fetchOrderCounts = () => get('/api/order/page/count', { auth: true })

export const fetchOrderDetail = (orderNo) =>
  get('/api/order/detail', { auth: true, params: { orderNo } })

export const cancelOrder = (orderNo, cancelReason = '用户取消') =>
  put('/api/order/cancel', { auth: true, params: { orderNo, cancelReason } })

// [BACKEND-TODO] 需要后端：真实支付回调；当前降级：前端调完 /api/pay/wxpay 立刻调本接口把订单推到待发货
/** 支付成功回写（联调环境直接把订单置为已支付） */
export const paySuccess = (orderNo) =>
  put('/api/order/pay/success', { auth: true, params: { orderNo } })

/** 用户确认收货：待收货 -> 已完成，只能操作自己的订单 */
export const confirmReceipt = (orderNo) =>
  put('/api/order/confirmReceipt', { auth: true, params: { orderNo } })

/** 订单状态 -> 中文（值见后端 OrderStatusEnum） */
export const ORDER_STATUS = {
  pendingPayment: { label: '待支付', tone: 'warn' },
  pendingConfirm: { label: '待确认', tone: 'warn' },
  pendingShipment: { label: '待发货', tone: 'info' },
  pendingReceipt: { label: '待收货', tone: 'info' },
  completed: { label: '已完成', tone: 'done' },
  cancelled: { label: '已取消', tone: 'muted' },
  afterSale: { label: '售后', tone: 'warn' },
  evaluated: { label: '已评价', tone: 'done' },
  reviewed: { label: '已追评', tone: 'done' }
}

export const statusOf = (v) => ORDER_STATUS[v] || { label: v || '未知', tone: 'muted' }

/** 支付方式（值见后端 PayTypeEnum） */
export const PAY_TYPE = {
  unpaid: '未支付',
  wechatPay: '微信支付',
  aliPay: '支付宝'
}

export const payText = (v) => PAY_TYPE[v] || '未支付'
