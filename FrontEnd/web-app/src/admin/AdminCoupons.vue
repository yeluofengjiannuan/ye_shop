<template>
  <div class="ad-card">
    <div class="ad-card-head">
      <h3>优惠券管理</h3>
      <div class="ad-tools">
        <span class="muted">
          全部 {{ list.length }} 张<template v-if="statusFilter"> · 当前 {{ filtered.length }} 张</template>
        </span>
        <select v-model="statusFilter" class="ad-input" aria-label="按状态筛选优惠券">
          <option value="">全部状态</option>
          <option value="DRAFT">草稿</option>
          <option value="ON_SHELF">已上架</option>
          <option value="OFF_SHELF">已下架</option>
          <option value="EXPIRED">已过期</option>
        </select>
        <button class="mini" :disabled="loading" @click="load">{{ loading ? '刷新中…' : '刷新' }}</button>
      </div>
    </div>

    <div v-if="loading" class="ad-empty">加载中…</div>
    <div v-else-if="!filtered.length" class="ad-empty">
      {{ list.length ? '当前筛选条件下没有优惠券' : '还没有优惠券' }}
    </div>
    <div v-else style="overflow-x: auto">
      <table class="ad-table">
        <thead>
          <tr>
            <th>ID</th>
            <th>券名</th>
            <th>类型 / 范围</th>
            <th>面额 / 门槛</th>
            <th>已领 / 总量</th>
            <th>有效期</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="c in filtered" :key="c.id">
            <td class="mono">{{ c.id }}</td>
            <td>
              <div>{{ c.name }}</div>
              <div class="muted">{{ c.activityName }}</div>
            </td>
            <td class="muted">
              <div>{{ couponTypeText(c.type) }}</div>
              <div>{{ couponScopeText(c.useScope) }}</div>
            </td>
            <td>
              <div>{{ face(c) }}</div>
              <div class="muted">{{ cond(c) }}</div>
            </td>
            <td>
              <div>{{ c.receiveQty }} / {{ c.totalQty }}</div>
              <div class="muted">每人限领 {{ c.perUserQty }} 张</div>
            </td>
            <td class="muted">{{ validText(c) }}</td>
            <td>
              <span class="pill" :class="statusTone(c.status)">{{ couponStatusText(c.status) }}</span>
            </td>
            <td>
              <div class="ops">
                <button
                  v-if="c.status === 'ON_SHELF'"
                  class="mini danger"
                  :disabled="busy === c.id"
                  @click="toggle(c)"
                >下架</button>
                <button
                  v-else-if="c.status === 'DRAFT' || c.status === 'OFF_SHELF'"
                  class="mini"
                  :disabled="busy === c.id"
                  @click="toggle(c)"
                >{{ c.status === 'OFF_SHELF' ? '重新上架' : '上架' }}</button>
                <span v-else class="muted">已结束</span>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <p class="ad-note">
      下架只停止新领取，用户已领取且未过期的券仍可使用；重新上架不会改变已发券的有效期或数量。
      领取、核销和过期状态由后端自动维护。
    </p>

    <transition name="fade"><div v-if="toast" class="toast">{{ toast }}</div></transition>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import {
  adminCouponList,
  adminCouponOnShelf,
  adminCouponOffShelf
} from '../api/admin'
import {
  couponFace,
  couponCond,
  couponTypeText,
  couponScopeText,
  couponStatusText
} from '../api/coupon'
import { formatDateTime } from '../utils/format'

const list = ref([])
const loading = ref(true)
const busy = ref(null)
const statusFilter = ref('')
const toast = ref('')
let toastTimer = null

const face = couponFace
const cond = couponCond

const filtered = computed(() =>
  statusFilter.value ? list.value.filter((c) => c.status === statusFilter.value) : list.value
)

const STATUS_TONE = {
  DRAFT: 'info',
  ON_SHELF: 'done',
  OFF_SHELF: 'muted',
  EXPIRED: 'warn'
}
const statusTone = (status) => STATUS_TONE[status] || 'muted'

function validText(c) {
  if (Number(c.validMode) === 2) return `领取后 ${c.validDays ?? '—'} 天有效`
  return `至 ${formatDateTime(c.validEnd)}`
}

const showToast = (message) => {
  toast.value = message
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (toast.value = ''), 2400)
}

async function load() {
  loading.value = true
  try {
    list.value = (await adminCouponList()) || []
  } catch (e) {
    showToast(e.message || '加载失败')
    list.value = []
  } finally {
    loading.value = false
  }
}

async function toggle(c) {
  if (busy.value !== null) return
  const goingOn = c.status !== 'ON_SHELF'
  busy.value = c.id
  try {
    if (goingOn) {
      await adminCouponOnShelf(c.id)
      showToast('已上架')
    } else {
      await adminCouponOffShelf(c.id)
      showToast('已下架，已领取的券仍可用')
    }
  } catch (e) {
    showToast(e.message || (goingOn ? '上架失败' : '下架失败'))
  } finally {
    busy.value = null
    await load()
  }
}

onMounted(load)
</script>
