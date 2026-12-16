<template>
  <div>
    <SiteHeader />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>客服会话</span>
      </div>
    </div>

    <main class="wrap">
      <div v-if="!isLoggedIn" class="state" style="padding: 80px 0">
        登录后才能联系客服
        <router-link class="retry" :to="{ path: '/login', query: { redirect: '/chat' } }">去登录</router-link>
      </div>

      <div v-else class="chat-layout">
        <!-- ============ 会话列表 ============ -->
        <aside class="chat-side">
          <div class="side-title">会话</div>

          <div v-if="loading" class="chat-side-sk">
            <div v-for="n in 3" :key="n" class="sk" style="height: 56px; margin: 8px 12px"></div>
          </div>

          <div v-else-if="!sessions.length" class="state" style="padding: 24px 0; font-size: 12.5px">
            还没有会话
          </div>

          <template v-else>
            <div
              v-for="s in sessions"
              :key="s.contactId"
              class="sess"
              :class="{ on: activeId === s.contactId }"
              @click="open(s)"
            >
              <div class="sess-avatar">{{ (s.contactNickname || '客').slice(0, 1) }}</div>
              <div class="sess-body">
                <div class="sess-top">
                  <span class="sess-name">{{ s.contactNickname }}</span>
                  <span class="sess-time">{{ formatShortDateTime(s.lastMsgTime) }}</span>
                </div>
                <div class="sess-last">{{ s.lastMsgContent || '暂无消息' }}</div>
              </div>
              <span v-if="s.unreadCount" class="sess-badge">{{ s.unreadCount }}</span>
            </div>
          </template>
        </aside>

        <!-- ============ 聊天窗口 ============ -->
        <section class="chat-main">
          <template v-if="!activeId">
            <div class="chat-empty">
              <div class="es-ico"><svg><use href="#i-msg" /></svg></div>
              <p>选择左侧会话开始查看</p>
            </div>
          </template>

          <template v-else>
            <div class="chat-head">
              <div>
                <div class="chat-title">{{ active?.contactNickname }}</div>
                <div class="chat-sub">消息实时同步</div>
              </div>
              <span class="ws-state" :class="wsStatus">
                {{ wsText }}
              </span>
            </div>

            <!-- 从商品详情带过来的商品：只是提示，发不发由用户决定 -->
            <div v-if="productId && !attached" class="attach-hint">
              <img class="ah-thumb" :src="coverOf(productId)" alt="" />
              <div class="ah-body">
                <div class="ah-name">{{ nameOf(productId) || `商品 #${productId}` }}</div>
                <div class="ah-tip">要把它作为商品卡片一起发过去吗？</div>
              </div>
              <button class="ah-add" @click="attached = true">附带商品</button>
            </div>

            <div class="chat-body" ref="bodyEl">
              <button
                v-if="historyHasOlder && !historyLoading"
                class="load-older"
                :disabled="historyLoadingOlder"
                @click="loadOlder"
              >{{ historyLoadingOlder ? '加载中…' : '加载更早消息' }}</button>

              <div v-if="historyLoading" class="state" style="padding: 40px 0">加载中…</div>
              <div v-else-if="!messages.length" class="state" style="padding: 40px 0">还没有聊天记录</div>
              <template v-else>
                <div
                  v-for="m in messages"
                  :key="m.id"
                  class="msg"
                  :class="{ mine: String(m.fromUserId) === myId }"
                >
                  <!-- msgType: 0 文本 / 1 图片 / 2 商品卡片 / 3 语音 -->
                  <router-link
                    v-if="m.msgType === MSG_TYPE.PRODUCT && m.productId"
                    class="msg-product"
                    :to="`/product/${m.productId}`"
                  >
                    <img :src="coverOf(m.productId)" alt="" />
                    <div class="mp-body">
                      <div class="mp-name">{{ nameOf(m.productId) || `商品 #${m.productId}` }}</div>
                      <div class="mp-price">¥{{ money(priceOf(m.productId)) }}</div>
                      <div class="mp-tip">点击查看商品</div>
                    </div>
                  </router-link>

                  <a
                    v-else-if="m.msgType === MSG_TYPE.IMAGE"
                    class="msg-image-link"
                    :href="mediaUrl(m)"
                    target="_blank"
                    rel="noopener"
                  >
                    <img class="msg-image" :src="mediaUrl(m)" alt="图片消息" @error="onImageError(m)" />
                  </a>

                  <div v-else-if="m.msgType === MSG_TYPE.VOICE && looksLikeUrl(m.content)" class="msg-audio">
                    <audio controls preload="none" :src="m.content"></audio>
                  </div>

                  <div v-else class="bubble">
                    {{ m.msgType === MSG_TYPE.VOICE ? `[语音] ${m.content}` : m.content }}
                  </div>
                  <div class="msg-time">{{ formatShortDateTime(m.createTime) }}</div>
                </div>
              </template>
            </div>

            <!-- 已附带：显示成草稿附件，可随时移除 -->
            <div v-if="attached" class="attach-chip">
              <img class="ac-thumb" :src="coverOf(productId)" alt="" />
              <span class="ac-name">{{ nameOf(productId) || `商品 #${productId}` }}</span>
              <span class="ac-price">¥{{ money(priceOf(productId)) }}</span>
              <span class="ac-x" title="移除" @click="attached = false">×</span>
            </div>

            <div class="chat-input">
              <input
                v-model="draft"
                :placeholder="wsStatus === 'open' ? '输入消息，回车发送' : '连接中，稍后可以发送…'"
                @keyup.enter="send"
              />
              <button class="send" :disabled="!canSend" @click="send">发送</button>
            </div>
            <p class="chat-note">
              消息通过 WebSocket 实时发送；断线会自动重连，并在恢复后补拉最近消息。
            </p>
          </template>
        </section>
      </div>
    </main>

    <transition name="fade">
      <div v-if="toast" class="toast">{{ toast }}</div>
    </transition>

    <footer class="foot">
      <div class="wrap">
        <div class="f-bot" style="border-top: 0">
          <div class="l">
            <span>© 2026 野铺 YE SHOP</span><i>|</i><span>前端联调版本 · 数据来自本地后端</span>
          </div>
          <div>Designed for ye_shop</div>
        </div>
      </div>
    </footer>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import SiteHeader from '../components/SiteHeader.vue'
import { auth, isLoggedIn } from '../store/auth'
import { setUnreadTotal, sumUnread } from '../store/chat'
import { fetchSessions, fetchHistory, clearUnread } from '../api/chat'
import { fetchProductBriefs } from '../api/home'
import { createChatSocket, MSG_TYPE } from '../api/chatSocket'
import {
  SUPER_ADMIN,
  USE_REMOTE_IMAGES,
  looksLikeUrl,
  coverFallback,
  COVER_PLACEHOLDER
} from '../config'
import { formatShortDateTime, money, nowDateTime } from '../utils/format'

const HISTORY_PAGE_SIZE = 50

const route = useRoute()

const sessions = ref([])
const activeId = ref(null)
const messages = ref([])
const loading = ref(true)
const historyLoading = ref(false)
const historyLoadingOlder = ref(false)
const historyHasOlder = ref(false)
const historyPage = ref(1)
const historyTotal = ref(0)
const draft = ref('')
// 商品是否作为卡片附带：默认 false，用户点「附带商品」才会发
const attached = ref(false)
const bodyEl = ref(null)
const toast = ref('')
const wsStatus = ref('closed')
let toastTimer = null
let socket = null
let historyRequestId = 0
let socketOpenedOnce = false

const myId = computed(() => String(auth.user?.id || ''))
const active = computed(() => sessions.value.find((s) => s.contactId === activeId.value) || null)

// 从商品详情页带过来的咨询上下文：/chat?to=6&productId=17&draft=…
const productId = route.query.productId ? Number(route.query.productId) : null
const initDraft = String(route.query.draft || '')

/* ---------------- 商品卡片 ---------------- */
const productMap = ref({}) // { [productId]: { id, name, price, image, categoryId } }

const nameOf = (pid) => productMap.value[pid]?.name || ''
const priceOf = (pid) => productMap.value[pid]?.price
const coverOf = (pid) => {
  const p = productMap.value[pid]
  return USE_REMOTE_IMAGES && looksLikeUrl(p?.image) ? p.image : coverFallback(p?.categoryId)
}

/** 图片消息内容就是图片地址；脏数据/已失效时退回统一占位图 */
const mediaUrl = (m) => (looksLikeUrl(m?.content) ? m.content : COVER_PLACEHOLDER)
const onImageError = (m) => {
  m.content = COVER_PLACEHOLDER
}

/** 批量把消息里出现的商品信息拉回来，用于渲染商品卡片 */
async function loadProducts(ids) {
  const need = [...new Set(ids.filter((id) => id && !productMap.value[id]))]
  if (!need.length) return
  try {
    const list = await fetchProductBriefs(need)
    const next = { ...productMap.value }
    list.forEach((p) => (next[p.id] = p))
    productMap.value = next
  } catch {
    /* 商品信息拿不到就退化成「商品 #id」 */
  }
}

/** 超级管理员永远置顶：没有历史会话时也要能发起咨询 */
function withAdmin(list) {
  const admin = list.find((s) => Number(s.contactId) === SUPER_ADMIN.contactId)
  const others = list.filter((s) => Number(s.contactId) !== SUPER_ADMIN.contactId)
  return [
    admin || {
      contactId: SUPER_ADMIN.contactId,
      contactNickname: SUPER_ADMIN.contactNickname,
      lastMsgContent: '开始咨询',
      lastMsgTime: '',
      unreadCount: 0
    },
    ...others
  ]
}

const wsText = computed(
  () => ({ open: '已连接', connecting: '连接中', closed: '已断开', error: '连接异常' }[wsStatus.value] || '未连接')
)
const canSend = computed(
  () => wsStatus.value === 'open' && !!activeId.value && (!!draft.value.trim() || attached.value)
)

const showToast = (msg) => {
  toast.value = msg
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (toast.value = ''), 2200)
}

async function scrollBottom() {
  await nextTick()
  const toBottom = () => {
    if (bodyEl.value) bodyEl.value.scrollTop = bodyEl.value.scrollHeight
  }
  toBottom()
  // flex 布局高度在首帧后才会确定，再补一次，避免打开会话时停在顶部
  setTimeout(toBottom, 60)
}

/** 刷新左侧会话列表（不改变当前打开的人）并同步全局未读角标 */
async function refreshSessions() {
  const list = (await fetchSessions()) || []
  sessions.value = withAdmin(list)
  setUnreadTotal(sumUnread(sessions.value))
}

/**
 * 标记某会话已读
 * - socket 已连接时优先用 READ_REPORT（后端会落库清未读）
 * - 否则退回 HTTP clearUnread
 */
async function markConversationRead(contactId, { viaSocket = false } = {}) {
  const s = sessions.value.find((x) => Number(x.contactId) === Number(contactId))
  if (s) s.unreadCount = 0
  setUnreadTotal(sumUnread(sessions.value))

  if (viaSocket && socket?.isOpen) {
    socket.send('READ_REPORT', { contactId })
    return
  }
  try {
    await clearUnread(contactId)
  } catch {
    /* 已读失败不阻塞聊天 */
  }
}

async function loadSessions() {
  loading.value = true
  try {
    await refreshSessions()

    // 指定了 to 就打开它，否则打开第一个（默认是超级管理员）
    const want = route.query.to ? Number(route.query.to) : null
    const target =
      sessions.value.find((s) => s.contactId === want) || sessions.value[0] || null

    if (target) await open(target)
    if (initDraft) draft.value = initDraft
    if (productId) loadProducts([productId])
  } catch (e) {
    showToast(e.message || '会话加载失败')
  } finally {
    loading.value = false
  }
}

async function open(s) {
  const contactId = s.contactId
  const request = ++historyRequestId
  activeId.value = contactId
  historyLoading.value = true
  historyLoadingOlder.value = false
  historyHasOlder.value = false
  historyPage.value = 1

  try {
    const data = await fetchHistory(contactId, 1, HISTORY_PAGE_SIZE)
    if (request !== historyRequestId) return

    // 接口按时间倒序返回，页面上要正序
    messages.value = [...(data?.list || [])].reverse()
    historyTotal.value = Number(data?.total ?? messages.value.length)
    historyHasOlder.value = HISTORY_PAGE_SIZE < historyTotal.value
    loadProducts(messages.value.filter((m) => m.productId).map((m) => m.productId))

    await markConversationRead(contactId)
    await scrollBottom()
  } catch (e) {
    if (request !== historyRequestId) return
    messages.value = []
    showToast(e.message || '聊天记录加载失败')
  } finally {
    if (request === historyRequestId) historyLoading.value = false
  }
}

/** 向上翻页；页面上已有更早消息时保留当前滚动位置 */
async function loadOlder() {
  if (historyLoadingOlder.value || !historyHasOlder.value || !activeId.value) return
  const contactId = activeId.value
  const request = historyRequestId
  const nextPage = historyPage.value + 1
  const beforeHeight = bodyEl.value?.scrollHeight || 0
  const beforeTop = bodyEl.value?.scrollTop || 0

  historyLoadingOlder.value = true
  try {
    const data = await fetchHistory(contactId, nextPage, HISTORY_PAGE_SIZE)
    if (request !== historyRequestId || contactId !== activeId.value) return

    const older = [...(data?.list || [])].reverse()
    const existing = new Set(messages.value.map((m) => m.id))
    messages.value = [...older.filter((m) => !existing.has(m.id)), ...messages.value]
    loadProducts(older.filter((m) => m.productId).map((m) => m.productId))

    historyPage.value = nextPage
    historyTotal.value = Number(data?.total ?? historyTotal.value)
    historyHasOlder.value = nextPage * HISTORY_PAGE_SIZE < historyTotal.value

    await nextTick()
    if (bodyEl.value) {
      bodyEl.value.scrollTop =
        bodyEl.value.scrollHeight - beforeHeight + beforeTop
    }
  } catch (e) {
    showToast(e.message || '加载更早消息失败')
  } finally {
    historyLoadingOlder.value = false
  }
}

/** 只重载最近一页，用在 WebSocket 重连后补齐断线期间的消息 */
async function reloadLatestHistory() {
  const contactId = activeId.value
  if (!contactId) return
  const request = ++historyRequestId
  try {
    const data = await fetchHistory(contactId, 1, HISTORY_PAGE_SIZE)
    if (request !== historyRequestId || contactId !== activeId.value) return
    messages.value = [...(data?.list || [])].reverse()
    historyTotal.value = Number(data?.total ?? messages.value.length)
    historyPage.value = 1
    historyHasOlder.value = HISTORY_PAGE_SIZE < historyTotal.value
    loadProducts(messages.value.filter((m) => m.productId).map((m) => m.productId))
    await markConversationRead(contactId, { viaSocket: true })
    await scrollBottom()
  } catch {
    /* 补拉失败保留当前页面，用户仍可继续发送 */
  }
}

async function refreshAfterReconnect() {
  try {
    await refreshSessions()
    await reloadLatestHistory()
    showToast('连接已恢复，消息已同步')
  } catch {
    showToast('连接已恢复，但消息同步失败')
  }
}

/** 收到 WebSocket 帧 */
function onSocketMessage(msg) {
  if (msg?.action !== 'PUSH_MSG') return
  const d = msg.data || {}
  const from = String(d.fromUserId)
  const msgType = Number(d.msgType ?? MSG_TYPE.TEXT)

  if (from === String(activeId.value)) {
    messages.value.push({
      id: `ws-${Date.now()}-${Math.random()}`,
      fromUserId: d.fromUserId,
      content: d.content,
      msgType,
      productId: d.productId,
      createTime: d.createTime || nowDateTime()
    })
    if (d.productId) loadProducts([d.productId])
    scrollBottom()
    markConversationRead(activeId.value, { viaSocket: true })
    return
  }

  // 别的会话来的消息：更新左侧列表的未读和最后一条；没有该联系人时重新拉会话
  const s = sessions.value.find((x) => String(x.contactId) === from)
  if (s) {
    s.unreadCount = Number(s.unreadCount || 0) + 1
    s.lastMsgContent = msgType === MSG_TYPE.PRODUCT ? `[商品] ${d.content}` : d.content
    s.lastMsgTime = d.createTime || nowDateTime()
    setUnreadTotal(sumUnread(sessions.value))
  } else {
    refreshSessions().catch(() => {})
  }
}

function connectSocket() {
  if (!auth.token) return
  socket = createChatSocket({
    token: auth.token,
    onStatus: (status) => {
      wsStatus.value = status
      if (status === 'open') {
        // 第一次连接时刚拉过历史；之后每次重连带一次补拉
        if (socketOpenedOnce) refreshAfterReconnect()
        socketOpenedOnce = true
      }
    },
    onMessage: onSocketMessage
  })
  socket.connect()
}

/**
 * 发送
 * - 只有文字：发文本消息
 * - 附带商品：文字（如果有）+ 一张商品卡片（msgType=2）
 * 商品卡片完全由用户点「附带商品」决定，点了客服不会自动发商品。
 */
function send() {
  const text = draft.value.trim()
  const wantProduct = attached.value && !!productId
  if (!activeId.value || (!text && !wantProduct)) return

  if (!socket?.isOpen) {
    showToast('连接还没就绪，稍等一下')
    return
  }

  let sent = false
  if (text) {
    const ok = socket.send('SEND_MSG', { toUserId: activeId.value, content: text, msgType: MSG_TYPE.TEXT })
    if (!ok) {
      showToast('连接还没就绪，稍等一下')
      return
    }
    messages.value.push({
      id: `local-${Date.now()}`,
      fromUserId: myId.value,
      content: text,
      msgType: MSG_TYPE.TEXT,
      createTime: nowDateTime()
    })
    const s = sessions.value.find((x) => x.contactId === activeId.value)
    if (s) {
      s.lastMsgContent = text
      s.lastMsgTime = nowDateTime()
    }
    draft.value = ''
    sent = true
  }

  if (wantProduct) {
    if (sendProductCard()) {
      attached.value = false
      sent = true
    } else {
      showToast('文字已发送，但商品卡片发送失败，请重试')
    }
  }

  if (sent) scrollBottom()
}

/** 商品卡片消息：msgType=2 + productId（0 文本 / 1 图片 / 2 商品卡片 / 3 语音） */
function sendProductCard() {
  const p = productMap.value[productId]
  const ok = socket?.send('SEND_MSG', {
    toUserId: activeId.value,
    content: p?.name || `商品 #${productId}`,
    msgType: MSG_TYPE.PRODUCT,
    productId
  })
  if (!ok) return false

  messages.value.push({
    id: `local-p-${Date.now()}`,
    fromUserId: myId.value,
    content: p?.name || '',
    msgType: MSG_TYPE.PRODUCT,
    productId,
    createTime: nowDateTime()
  })
  const s = sessions.value.find((x) => x.contactId === activeId.value)
  if (s) {
    s.lastMsgContent = `[商品] ${p?.name || ''}`
    s.lastMsgTime = nowDateTime()
  }
  return true
}

onMounted(async () => {
  if (!isLoggedIn.value) return
  await loadSessions()
  connectSocket()
})

onUnmounted(() => {
  socket?.close()
})
</script>

<style scoped>
.load-older {
  align-self: center;
  height: 30px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: 15px;
  background: #fff;
  color: var(--muted);
  font-family: inherit;
  font-size: 11.5px;
  cursor: pointer;
}

.load-older:disabled {
  opacity: .6;
  cursor: wait;
}

.msg-image-link {
  display: block;
  max-width: 62%;
}

.msg-image {
  display: block;
  max-width: 260px;
  max-height: 260px;
  border: 1px solid var(--line-2);
  border-radius: 12px;
  object-fit: cover;
  background: #fff;
}

.msg-audio {
  padding: 8px 10px;
  border: 1px solid var(--line-2);
  border-radius: 12px;
  background: #fff;
}

.msg-audio audio {
  display: block;
  width: 240px;
  max-width: 60vw;
}
</style>
