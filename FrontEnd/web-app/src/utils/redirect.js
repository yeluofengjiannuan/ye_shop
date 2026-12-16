/** 登录后只允许回跳站内路径，防止 query.redirect 被用来跳到外站。 */
export function safeRedirect(value, fallback = '/') {
  const target = String(value || '')
  return target.startsWith('/') && !target.startsWith('//') ? target : fallback
}
