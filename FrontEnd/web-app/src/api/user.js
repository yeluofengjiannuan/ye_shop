/**
 * 用户资料 / 收藏 / 注册（登录后接口需要商城端 token）
 * detail/get     -> { id, nickname, avatar, phone }
 * detail/update  -> JSON body { nickname, avatar, phone }（phone 要匹配 ^1[3-9]\d{9}$）
 * collect/list   -> { simpleCursorCommonEntity, list: [商品], isEnd }
 * collect/add    -> query productId
 * collect/delete -> query productIds，逗号分隔
 */
import { get, post, put, del } from './request'

/** 注册走 query 参数（后端 LoginController.register），注册成功后调用方再登录 */
export const registerAccount = (username, password, phone) =>
  post('/api/user/create/account', { params: { username, password, phone } })

export const fetchUserDetail = () => get('/api/user/detail/get', { auth: true })

export const updateUserDetail = (payload) =>
  put('/api/user/detail/update', { auth: true, body: payload })

/**
 * 收藏分页（后端 CollectionServiceImpl 按 createTime + id 倒序游标）
 * 下一页必须同时带 sortValue + sortId，只带一个会被后端当成第一页。
 */
export async function fetchCollections({ querySize = 20, sortValue, sortId } = {}) {
  const data = await get('/api/user/collect/list', {
    auth: true,
    params: { querySize, sortValue, sortId }
  })
  return {
    list: data?.list || [],
    cursor: data?.simpleCursorCommonEntity || null,
    isEnd: data?.isEnd === true
  }
}

export const addCollection = (productId) =>
  post('/api/user/collect/add', { auth: true, params: { productId } })

export const removeCollections = (productIds) =>
  del('/api/user/collect/delete', {
    auth: true,
    params: { productIds: productIds.join(',') }
  })
