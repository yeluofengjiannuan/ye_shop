/**
 * 全局未读角标（头部「客服中心」用）
 *
 * 目前用 HTTP 会话列表轮询；实时消息仍由 ChatView 里的 WebSocket 处理。
 * 后续如果需要服务端推送，可以在现有基础上加一个全局推送通道。
 */
import { reactive } from 'vue'
import { fetchSessions } from '../api/chat'
import { auth } from './auth'

export const chatBadge = reactive({ unread: 0 })

export function setUnreadTotal(value) {
  chatBadge.unread = Math.max(0, Number(value) || 0)
}

/** 会话列表里所有联系人的未读之和 */
export function sumUnread(list) {
  return (list || []).reduce((sum, s) => sum + Number(s.unreadCount || 0), 0)
}

export function resetUnread() {
  setUnreadTotal(0)
}

export async function refreshUnread() {
  if (!auth.token) {
    resetUnread()
    return 0
  }
  try {
    const list = (await fetchSessions()) || []
    const total = sumUnread(list)
    setUnreadTotal(total)
    return total
  } catch {
    // 后台刷新失败不打扰用户，保留上一次角标
    return chatBadge.unread
  }
}
