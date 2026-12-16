<template>
  <div>
    <SiteHeader />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>优惠券</span>
      </div>
    </div>

    <main class="wrap">
      <div v-if="!isLoggedIn" class="state" style="padding: 80px 0">
        登录后才能领券
        <router-link class="retry" :to="{ path: '/login', query: { redirect: '/coupons' } }">去登录</router-link>
      </div>

      <template v-else>
        <div class="cat-head" style="margin-top: 24px">
          <div class="ttl">
            <h2>优惠券</h2>
            <span class="cnt" v-if="!loading">
              共 {{ activity.length }} 种 · 已持有 {{ myCouponCount }} 张
            </span>
          </div>
          <div class="sort">
            <span class="s" :class="{ on: tab === 'mine' }" @click="tab = 'mine'">我的优惠券</span>
            <span class="s" :class="{ on: tab === 'activity' }" @click="tab = 'activity'">领券中心</span>
          </div>
        </div>

        <div v-if="loading" class="cart-skeleton">
          <div v-for="n in 3" :key="n" class="sk" style="height: 96px; margin-bottom: 12px"></div>
        </div>

        <div v-else-if="error" class="state">
          {{ error }}<span class="retry" @click="load">重试</span>
        </div>

        <template v-else>
          <!-- ============ 我的券 ============ -->
          <div v-if="tab === 'mine'">
            <div v-if="!mine.length" class="empty-cart">
              <div class="es-ico"><svg><use href="#i-crown" /></svg></div>
              <p>还没有优惠券，去领券中心看看</p>
              <span class="btn cart" style="display:inline-grid;place-items:center" @click="tab = 'activity'">去领券</span>
            </div>

            <div v-else class="cp-list">
              <div
                v-for="c in mine"
                :key="c.couponUserId"
                class="cp-card"
                :class="{ expired: !isCouponUsable(c) }"
              >
                <div class="cp-left">
                  <div class="cp-amt">{{ couponFace(c) }}</div>
                  <div class="cp-cond">{{ couponCond(c) }}</div>
                </div>
                <div class="cp-div"></div>
                <div class="cp-mid">
                  <div class="cp-title">{{ c.couponName }}</div>
                  <div class="cp-sub">
                    {{ couponTypeText(c.type) }} · 剩余 {{ c.unusedCount }} 张 · 有效期至 {{ formatDateTime(c.expireTime) }}
                  </div>
                  <div class="cp-sub" v-if="c.lockedCount">锁定中 {{ c.lockedCount }} 张</div>
                </div>
                <div class="cp-right">
                  <span v-if="!isCouponUsable(c)" class="cp-flag">{{ couponFlagText(c) }}</span>
                  <span v-else class="cp-flag ok">可用</span>
                </div>
              </div>
            </div>
          </div>

          <!-- ============ 领券中心 ============ -->
          <div v-else>
            <div v-if="!activity.length" class="state" style="padding: 60px 0">暂时没有可领的券</div>
            <div v-else class="cp-list">
              <div v-for="a in activity" :key="a.id" class="cp-card">
                <div class="cp-left">
                  <div class="cp-amt">{{ couponFace(a) }}</div>
                  <div class="cp-cond">{{ couponCond(a) }}</div>
                </div>
                <div class="cp-div"></div>
                <div class="cp-mid">
                  <div class="cp-title">{{ a.name }}</div>
                  <div class="cp-sub">
                    {{ couponTypeText(a.type) }} · {{ couponScopeText(a.useScope) }} · 每人限领 {{ couponReceiveQty(a) }} 张
                  </div>
                  <div class="cp-sub">
                    已领 {{ a.receiveQty }}/{{ a.totalQty }} ·
                    {{ a.validMode === 2 ? `领取后 ${a.validDays} 天有效` : '固定有效期' }}
                    <span v-if="a.maxDiscount"> · 最高减 ¥{{ a.maxDiscount }}</span>
                  </div>
                </div>
                <div class="cp-right">
                  <button
                    class="cp-btn"
                    :disabled="receiving !== null || !a.canReceive"
                    @click="receive(a)"
                  >
                    {{ claimButtonText(a) }}
                  </button>
                </div>
              </div>
            </div>
          </div>
        </template>
      </template>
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
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import SiteHeader from '../components/SiteHeader.vue'
import { isLoggedIn } from '../store/auth'
import {
  fetchCouponActivity,
  fetchMyCoupons,
  receiveCoupon,
  couponFace,
  couponCond,
  couponTypeText,
  couponScopeText,
  isExpired,
  couponReceiveQty
} from '../api/coupon'
import { formatDateTime } from '../utils/format'

const route = useRoute()
// 支持 /coupons?tab=activity 直接打开领券中心
const tab = ref(route.query.tab === 'activity' ? 'activity' : 'mine')
watch(
  () => route.query.tab,
  (value) => {
    tab.value = value === 'activity' ? 'activity' : 'mine'
  }
)
const activity = ref([])
const mine = ref([])
const loading = ref(true)
const error = ref('')
const receiving = ref(null)
const toast = ref('')
let toastTimer = null

const myCouponCount = computed(() =>
  mine.value.reduce((sum, c) => sum + Number(c.unusedCount || 0) + Number(c.lockedCount || 0), 0)
)

const isCouponUsable = (c) => {
  if (typeof c?.usable === 'boolean') return c.usable
  return Number(c?.unusedCount || 0) > 0 && !isExpired(c)
}

const couponFlagText = (c) => {
  if (c?.unusableReason) return c.unusableReason
  if (typeof c?.usable === 'boolean' && !c.usable) return '不可用'
  if (isExpired(c)) return '已过期'
  return '已用完'
}

const showToast = (msg) => {
  toast.value = msg
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (toast.value = ''), 2200)
}

/** 后端 /coupon/activity 已返回当前用户领取状态，前端只负责展示 */
const CLAIM_LABELS = {
  CLAIMED: '已领取',
  PROCESSING: '领取中',
  NOT_STARTED: '未开始',
  ENDED: '已结束',
  SOLD_OUT: '已领完',
  LEVEL_MISMATCH: '等级不符'
}

function claimButtonText(a) {
  if (receiving.value === a.id) return '领取中…'
  if (a.canReceive) return `领取 ${couponReceiveQty(a)} 张`
  return CLAIM_LABELS[a.receiveState] || '不可领取'
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

/**
 * 领券接口在 MQ 落库前就会返回成功，立刻刷新 myList 可能查到旧数据；
 * 而后端 myList 缓存一旦写入旧列表会保留 30 分钟，所以先等片刻再轮询。
 */
async function waitForCouponArrival(couponId) {
  for (let attempt = 0; attempt < 6; attempt++) {
    await sleep(attempt === 0 ? 1000 : 500)
    try {
      const list = await fetchMyCoupons()
      mine.value = list || []
      if (mine.value.some((c) => c.couponId === couponId)) return true
    } catch {
      // 列表刷新失败不影响“领取成功”这一结果，继续轮询
    }
  }
  return false
}

function handleReceiveError(e, a) {
  const code = String(e.code || '')
  if (code === '5006') {
    a.receiveState = 'CLAIMED'
    a.canReceive = false
    showToast(e.message || '您已领取过该优惠券')
  } else if (code === '5005') {
    a.receiveState = 'SOLD_OUT'
    a.canReceive = false
    showToast(e.message || '优惠券已领完')
  } else {
    showToast(e.message || '领取失败')
  }
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [acts, my] = await Promise.all([fetchCouponActivity(), fetchMyCoupons()])
    activity.value = acts || []
    mine.value = my || []
  } catch (e) {
    error.value = e.message || '优惠券加载失败'
  } finally {
    loading.value = false
  }
}

async function receive(a) {
  if (receiving.value !== null || !a.canReceive) return
  const quantity = couponReceiveQty(a)
  receiving.value = a.id
  try {
    try {
      await receiveCoupon(a.id, quantity)
    } catch (e) {
      handleReceiveError(e, a)
      return
    }

    // 领取接口只代表 Redis 预扣成功；MQ 落库前显示“领取中”，到账由轮询补齐
    a.canReceive = false
    a.receiveState = 'PROCESSING'
    a.receiveQty = Number(a.receiveQty || 0) + quantity
    a.remainingQty = Math.max(Number(a.totalQty || 0) - Number(a.receiveQty || 0), 0)
    showToast(`领取已受理，共 ${quantity} 张`)

    try {
      const arrived = await waitForCouponArrival(a.id)
      if (arrived) {
        a.receiveState = 'CLAIMED'
        showToast(`领取成功，已领 ${quantity} 张`)
        tab.value = 'mine'
      } else {
        showToast('领取成功，券稍后到账，请稍后刷新')
      }
    } catch {
      showToast('领取成功，但列表刷新失败，请稍后刷新')
    }
  } finally {
    receiving.value = null
  }
}

onMounted(load)
onUnmounted(() => clearTimeout(toastTimer))
</script>
