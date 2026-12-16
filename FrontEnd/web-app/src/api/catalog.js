/**
 * 分类 / 搜索 / 商品详情的数据层
 *
 * 分类与搜索都走 ES 游标分页：
 *   sortType 只接受 default | priceAsc | priceDesc | newest（传错后端返回 1001）
 *   下一页把上一页的 cursorCommonEntity.sortId + sortValue 一起带回去
 *   （只带 sortId 不带 sortValue，后端无法定位价格/时间排序的断点）
 */
import { get } from './request'

/** 后端允许的排序值，页面 tab 直接用这套 key */
export const SORT_TYPES = Object.freeze({
  default: 'default',
  priceAsc: 'priceAsc',
  priceDesc: 'priceDesc',
  newest: 'newest'
})

export const SORT_OPTIONS = Object.freeze([
  { key: SORT_TYPES.default, label: '综合' },
  { key: SORT_TYPES.priceAsc, label: '价格 ↑' },
  { key: SORT_TYPES.priceDesc, label: '价格 ↓' },
  { key: SORT_TYPES.newest, label: '最新' }
])

/** 分类树（一级 + children） */
export const fetchCategoryTree = async () => {
  const tree = (await get('/api/category/tree')) || []
  return tree.filter((c) => c.parentId === 0 || c.parentId == null)
}

/**
 * 某个分类下的商品（服务端排序 + 游标分页）
 * @param {number} categoryId
 * @param {{ includeChildren?: boolean, sortType?: string, querySize?: number, sortId?: number, sortValue?: string }} options
 */
export async function fetchCategoryProducts(
  categoryId,
  {
    includeChildren = true,
    sortType = SORT_TYPES.default,
    querySize = 20,
    sortId,
    sortValue
  } = {}
) {
  const data = await get('/api/product/category/list', {
    params: {
      categoryId,
      isFirstCategoryId: includeChildren,
      sortType,
      querySize,
      sortId,
      sortValue
    }
  })
  return {
    list: data?.list || [],
    cursor: data?.cursorCommonEntity || null,
    isEnd: data?.isEnd === true
  }
}

/**
 * 关键词搜索（服务端走 ES）
 * @param {string} keyword
 * @param {{ sortType?: string, querySize?: number, sortId?: number, sortValue?: string }} options
 */
export async function searchProducts(
  keyword,
  { sortType = SORT_TYPES.default, querySize = 20, sortId, sortValue } = {}
) {
  const kw = (keyword || '').trim()
  if (!kw) return { list: [], cursor: null, isEnd: true }

  const data = await get('/api/product/search', {
    params: { keyword: kw, sortType, querySize, sortId, sortValue }
  })
  return {
    list: data?.list || [],
    cursor: data?.cursorCommonEntity || null,
    isEnd: data?.isEnd === true
  }
}

/** 商品详情；登录时带 token 并传 isLogin=true，后端才会返回 isCollection */
export function fetchProductDetail(productId, { withAuth = false } = {}) {
  return get('/api/product/detail', {
    auth: withAuth,
    params: { productId, isLogin: withAuth ? true : false }
  })
}

export async function fetchRelatedProducts(productName, limit = 6) {
  const list = await get('/api/product/related', { params: { productName, limit } })
  return Array.isArray(list) ? list : []
}
