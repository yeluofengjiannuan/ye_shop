/**
 * 支付（需要登录）
 * 后端现在是桩实现：只打一行日志就返回 success，不会真的拉起微信支付。
 * 真接微信支付时要换成返回 prepay_id / 二维码链接，前端再拿去做扫码。
 */
import { post } from './request'

export const wxPay = (orderNo) => post('/api/pay/wxpay', { auth: true, body: { orderNo } })
