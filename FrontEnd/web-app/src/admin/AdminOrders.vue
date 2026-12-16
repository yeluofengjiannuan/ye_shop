<template>
  <div class="ad-card">
    <div class="ad-card-head">
      <h3>订单</h3>
      <div class="ad-tools order-tools">
        <select v-model="filters.status" class="ad-input" @change="applyFilters">
          <option value="">全部状态</option>
          <option v-for="(v, k) in ORDER_STATUS" :key="k" :value="k">{{ v.label }}</option>
        </select>
        <input
          v-model.trim="filters.orderNo"
          class="ad-input"
          placeholder="订单号"
          @keyup.enter="applyFilters"
        />
        <input
          v-model.trim="filters.userId"
          class="ad-input"
          type="number"
          min="1"
          placeholder="用户 ID"
          @keyup.enter="applyFilters"
        />
        <button class="mini" :disabled="loading" @click="applyFilters">查询</button>
        <button v-if="hasFilters" class="mini" :disabled="loading" @click="resetFilters">重置</button>
        <span class="muted">共 {{ total }} 笔</span>
      </div>
    </div>

    <p class="ad-note" style="margin-top: -6px; margin-bottom: 12px">
      全站订单。管理员只能取消待支付订单；已支付订单可以发货，发货后由用户确认收货。
    </p>

    <div v-if="loading" class="ad-empty">加载中…</div>
    <div v-else-if="!list.length" class="ad-empty">
      没有匹配的订单
    </div>
    <table v-else class="ad-table">
      <thead>
        <tr><th>订单号</th><th>用户</th><th>金额</th><th>状态</th><th>支付</th><th>下单时间</th><th>操作</th></tr>
      </thead>
      <tbody>
        <tr v-for="o in list" :key="o.orderNo">
          <td class="mono">{{ o.orderNo }}</td>
          <td>{{ o.userId }}</td>
          <td>¥{{ money(o.totalAmount) }}</td>
          <td><span class="pill" :class="tone(o.status)">{{ label(o.status) }}</span></td>
          <td class="muted">{{ payText(o.payType) }}</td>
          <td class="muted">{{ formatDateTime(o.createTime) }}</td>
          <td class="ops">
            <button
              v-if="o.status === 'pendingPayment'"
              class="mini danger"
              :disabled="busy === o.orderNo"
              @click="cancel(o)"
            >取消</button>
            <button
              v-if="o.status === 'pendingShipment'"
              class="mini"
              :disabled="busy === o.orderNo"
              @click="ship(o)"
            >发货</button>
            <span
              v-if="o.status !== 'pendingPayment' && o.status !== 'pendingShipment'"
              class="muted"
            >—</span>
          </td>
        </tr>
      </tbody>
    </table>

    <div class="ad-pager">
      <button class="mini" :disabled="page <= 1 || loading" @click="go(page - 1)">上一页</button>
      <span class="muted">第 {{ page }} / {{ totalPages }} 页</span>
      <button class="mini" :disabled="page >= totalPages || loading" @click="go(page + 1)">下一页</button>
    </div>

    <transition name="fade"><div v-if="toast" class="toast">{{ toast }}</div></transition>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { adminAllOrders, adminCancelOrder, adminShipOrder } from '../api/admin'
import { ORDER_STATUS, statusOf, payText } from '../api/order'
import { formatDateTime, money } from '../utils/format'

const list = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const loading = ref(true)
const busy = ref('')
const toast = ref('')
const filters = reactive({ status: '', orderNo: '', userId: '' })
const totalPages = computed(() => Math.max(1, Math.ceil(total.value / size)))
const hasFilters = computed(() => !!(filters.status || filters.orderNo || filters.userId))
let t = null

const label = (s) => statusOf(s).label
const tone = (s) => statusOf(s).tone

const showToast = (m) => {
  toast.value = m
  clearTimeout(t)
  t = setTimeout(() => (toast.value = ''), 2200)
}

async function load() {
  loading.value = true
  try {
    const data = await adminAllOrders({
      pageNum: page.value,
      pageSize: size,
      status: filters.status || undefined,
      orderNo: filters.orderNo || undefined,
      userId: filters.userId || undefined
    })
    list.value = data?.list || []
    total.value = data?.total ?? list.value.length
    if (page.value > totalPages.value) {
      page.value = totalPages.value
      return load()
    }
  } catch (e) {
    showToast(e.message || '加载失败')
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function applyFilters() {
  page.value = 1
  load()
}

function resetFilters() {
  filters.status = ''
  filters.orderNo = ''
  filters.userId = ''
  applyFilters()
}

const go = (p) => {
  if (p < 1 || p > totalPages.value) return
  page.value = p
  load()
}

async function cancel(o) {
  busy.value = o.orderNo
  try {
    await adminCancelOrder(o.orderNo, '后台取消')
    showToast('订单已取消')
    await load()
  } catch (e) {
    showToast(e.message || '操作失败')
  } finally {
    busy.value = ''
  }
}

async function ship(o) {
  busy.value = o.orderNo
  try {
    await adminShipOrder(o.orderNo)
    showToast('订单已发货')
    await load()
  } catch (e) {
    showToast(e.message || '操作失败')
  } finally {
    busy.value = ''
  }
}

onMounted(load)
</script>

<style scoped>
.order-tools {
  flex-wrap: wrap;
  justify-content: flex-end;
}
.order-tools select.ad-input {
  width: 132px;
}
.order-tools input.ad-input {
  width: 132px;
}
</style>
