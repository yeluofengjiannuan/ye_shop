/**
 * 购物车接口（全部需要登录）
 * 注意：
 *   add            -> JSON body { productId, specId, quantity }
 *   list           -> 数组，元素字段见 API.md
 *   updateQuantity -> query 参数 cartId + quantity（不是 body）
 *   deleteBatch    -> query 参数 ids，逗号分隔
 *   clear          -> 清空当前用户购物车
 */
import { get, post, put, del } from './request'

export const fetchCart = () => get('/api/cart/list', { auth: true })

export const addToCart = (productId, specId, quantity = 1) =>
  post('/api/cart/add', {
    auth: true,
    body: { productId, specId: specId ?? null, quantity }
  })

export const updateCartQuantity = (cartId, quantity) =>
  put('/api/cart/updateQuantity', { auth: true, params: { cartId, quantity } })

export const removeCartItems = (ids) =>
  del('/api/cart/deleteBatch', { auth: true, params: { ids: ids.join(',') } })

export const clearCart = () => del('/api/cart/clear', { auth: true })
