/**
 * 客服会话（需要登录）
 * sessions                -> [{ contactId, contactNickname, contactAvatar, lastMsgContent, lastMsgTime, unreadCount }]
 * history/{contactId}     -> { list: [{ id, fromUserId, toUserId, content, msgType, isRead, createTime }], total, pageNum, pageSize }
 * clearUnread/{contactId} -> 清未读
 *
 * 发消息走 Netty WebSocket（见 api/chatSocket.js），不是 HTTP。
 */
import { get, post } from './request'

export const fetchSessions = () => get('/api/chat/sessions', { auth: true })

export const fetchHistory = (contactId, page = 1, size = 50) =>
  get(`/api/chat/history/${contactId}`, { auth: true, params: { page, size } })

export const clearUnread = (contactId) =>
  post(`/api/chat/clearUnread/${contactId}`, { auth: true })
