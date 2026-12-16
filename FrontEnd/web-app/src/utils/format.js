/** 金额保留到分，避免前端汇总 1299.1 + 199.99 这类浮点误差。 */
export const roundMoney = (value) => {
  const n = Number(value || 0)
  return Math.round((n + Number.EPSILON) * 100) / 100
}

/** 页面金额显示：整数不带小数，其他保留两位。 */
export const money = (value) => {
  const n = roundMoney(value)
  return Number.isInteger(n) ? String(n) : n.toFixed(2)
}

/** 把后端 timestamp 统一成 `yyyy-MM-dd HH:mm`，不依赖具体分隔符。 */
export function formatDateTime(value) {
  if (!value) return '—'
  const s = String(value).replace('T', ' ')
  return s.length >= 16 ? s.slice(0, 16) : s
}

/** 聊天 / 会话列表用的短时间：`MM-dd HH:mm`。 */
export function formatShortDateTime(value) {
  if (!value) return ''
  const s = formatDateTime(value)
  return s === '—' ? '' : s.slice(5)
}

/** 本地时间字符串，WebSocket 推送没有带时间时兜底。 */
export function nowDateTime() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}
