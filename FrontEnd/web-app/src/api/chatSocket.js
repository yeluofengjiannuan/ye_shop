/**
 * 客服聊天 WebSocket 客户端
 *
 * 后端：infrastructure/netty/ChatNettyServer
 *   - 端口：netty.port（默认 8888，可用 VITE_WS_PORT 覆盖）
 *   - 路径：/ws/chat
 *   - 鉴权：握手 query 参数 token，值必须是 "Bearer <accessToken>"
 *           （JwtAuthHandler 用 JWTUtils.parseJWT 解析，它要求 Bearer 前缀）
 *
 * 协议（JSON 文本帧）：
 *   发送消息  {"action":"SEND_MSG","data":{"toUserId":6,"content":"hi","msgType":0}}
 *   发送回执  {"action":"MSG_ACK","data":{"msgId":123,"status":"SUCCESS"}}
 *   收到推送  {"action":"PUSH_MSG","data":{"fromUserId":6,"content":"hi","msgType":0,...}}
 *   心跳      {"action":"HEARTBEAT"}  ->  {"action":"PONG"}
 *   已读上报  {"action":"READ_REPORT","data":{"contactId":6}}
 *   消息类型  msgType：0 文本 / 1 图片 / 2 商品卡片 / 3 语音
 */
export const MSG_TYPE = Object.freeze({
  TEXT: 0,
  IMAGE: 1,
  PRODUCT: 2,
  VOICE: 3
})

const WS_PORT = import.meta.env.VITE_WS_PORT || 8888

const wsBase = () => {
  // 允许用环境变量覆盖（生产走 nginx 反代时一般配成 wss://域名）
  const custom = import.meta.env.VITE_WS_BASE
  if (custom) return custom
  const proto = location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${proto}//${location.hostname}:${WS_PORT}`
}

export function createChatSocket({ token, onMessage, onStatus }) {
  let ws = null
  let heartbeat = null
  let reconnectTimer = null
  let manualClose = false
  let retryCount = 0

  const status = (s) => onStatus && onStatus(s)

  const startHeartbeat = () => {
    stopHeartbeat()
    heartbeat = setInterval(() => {
      if (ws && ws.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify({ action: 'HEARTBEAT' }))
      }
    }, 45000)
  }
  const stopHeartbeat = () => {
    if (heartbeat) clearInterval(heartbeat)
    heartbeat = null
  }

  const scheduleReconnect = () => {
    if (manualClose) return
    // 3s、6s、12s… 最长 30s，避免后端刚重启时前端猛敲连接
    const delay = Math.min(30000, 3000 * 2 ** retryCount)
    retryCount += 1
    reconnectTimer = setTimeout(connect, delay)
  }

  const connect = () => {
    if (!token) return
    clearTimeout(reconnectTimer)
    status('connecting')
    const url = `${wsBase()}/ws/chat?token=${encodeURIComponent('Bearer ' + token)}`
    ws = new WebSocket(url)

    ws.onopen = () => {
      retryCount = 0
      status('open')
      startHeartbeat()
    }
    ws.onmessage = (e) => {
      try {
        const msg = JSON.parse(e.data)
        onMessage && onMessage(msg)
      } catch {
        /* 非 JSON 帧忽略 */
      }
    }
    ws.onerror = () => status('error')
    ws.onclose = () => {
      stopHeartbeat()
      status('closed')
      scheduleReconnect()
    }
  }

  const send = (action, data) => {
    if (!ws || ws.readyState !== WebSocket.OPEN) return false
    ws.send(JSON.stringify({ action, data }))
    return true
  }

  const close = () => {
    manualClose = true
    clearTimeout(reconnectTimer)
    stopHeartbeat()
    if (ws) ws.close()
  }

  return {
    connect,
    send,
    close,
    get isOpen() {
      return !!ws && ws.readyState === WebSocket.OPEN
    }
  }
}
