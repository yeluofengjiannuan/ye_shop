import { roundMoney } from './format.js'

/**
 * 运费规则（购物车页与结算页共用，避免两边各写一套后改漏）。
 *
 * [BACKEND-TODO] 需要后端：按统一规则计算运费，并忽略客户端提交的 freight；
 * 当前降级：前端按「满 99 包邮，否则 10 元」算好后随订单提交，
 * 而后端 OrderServiceImpl.calculateOrderAmount() 目前会直接采信 DTO.freight。
 */
export const FREE_SHIPPING_THRESHOLD = 99
export const BASE_FREIGHT = 10

export function freightFor(goodsAmount) {
  return roundMoney(goodsAmount) >= FREE_SHIPPING_THRESHOLD ? 0 : BASE_FREIGHT
}
