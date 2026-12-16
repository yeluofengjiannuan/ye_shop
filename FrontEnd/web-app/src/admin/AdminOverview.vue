<template>
  <div>
    <div class="stat-row">
      <div class="stat"><div class="sv">{{ stats.orders }}</div><div class="sl">当前账号订单</div></div>
      <div class="stat"><div class="sv" style="color:#A8631F">{{ stats.pendingPay }}</div><div class="sl">待支付</div></div>
      <div class="stat"><div class="sv" style="color:#3E6379">{{ stats.pendingShip }}</div><div class="sl">待发货</div></div>
      <div class="stat"><div class="sv">{{ stats.products }}</div><div class="sl">商品（前 100）</div></div>
      <div class="stat"><div class="sv">{{ stats.coupons }}</div><div class="sl">在架优惠券</div></div>
      <div class="stat"><div class="sv">{{ stats.banners }}</div><div class="sl">轮播图</div></div>
    </div>

    <!-- [BACKEND-TODO] 需要后端：全站订单统计、商品总数、轮播图全量列表；当前只能统计当前账号/已加载部分 -->
    <p class="ad-note" style="margin-top: -6px">
      订单相关数字只统计当前登录管理员名下的订单（后端未提供全站订单/全站统计接口）；
      商品数量只统计前 100 条（后端暂无总数接口）；轮播图只统计启用中的条目。
    </p>

    <div class="ad-card">
      <div class="ad-card-head"><h3>快捷操作</h3></div>
      <div class="quick-row">
        <button class="ad-btn" :disabled="rebuilding" @click="rebuildEs">
          {{ rebuilding ? '重建中…' : '重建商品 ES 索引' }}
        </button>
        <router-link class="ad-btn ghost" to="/admin/orders">看订单</router-link>
        <router-link class="ad-btn ghost" to="/admin/products">管商品</router-link>
        <router-link class="ad-btn ghost" to="/admin/banners">管轮播</router-link>
      </div>
      <p class="ad-note">重建索引走 <code>POST /api/admin/product-sync/rebuild/es</code>，MQ / 幂等由后端负责。</p>
    </div>

    <div class="ad-card">
      <div class="ad-card-head">
        <h3>最近订单（当前账号）</h3>
        <router-link class="ad-more" to="/admin/orders">全部 ›</router-link>
      </div>
      <div v-if="loading" class="ad-empty">加载中…</div>
      <div v-else-if="!recent.length" class="ad-empty">当前账号还没有订单</div>
      <table v-else class="ad-table">
        <thead><tr><th>订单号</th><th>金额</th><th>状态</th><th>下单时间</th></tr></thead>
        <tbody>
          <tr v-for="o in recent" :key="o.orderNo">
            <td class="mono">{{ o.orderNo }}</td>
            <td>¥{{ money(o.totalAmount) }}</td>
            <td><span class="pill" :class="tone(o.status)">{{ label(o.status) }}</span></td>
            <td class="muted">{{ formatDateTime(o.createTime) }}</td>
          </tr>
        </tbody>
      </table>
    </div>

    <transition name="fade"><div v-if="toast" class="toast">{{ toast }}</div></transition>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import {
  adminOrders,
  adminOrderCounts,
  adminScrollProducts,
  adminCouponList,
  adminBanners,
  adminRebuildEs
} from '../api/admin'
import { ORDER_PAGE, statusOf } from '../api/order'
import { formatDateTime, money } from '../utils/format'

const stats = reactive({ orders: 0, pendingPay: 0, pendingShip: 0, products: 0, coupons: 0, banners: 0 })
const recent = ref([])
const loading = ref(true)
const rebuilding = ref(false)
const toast = ref('')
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
    const [orders, counts, productPage, coupons, banners] = await Promise.all([
      adminOrders(1, 50).catch(() => ({ list: [] })),
      adminOrderCounts().catch(() => null),
      adminScrollProducts({ querySize: 100 }).catch(() => ({ list: [] })),
      adminCouponList().catch(() => []),
      adminBanners().catch(() => [])
    ])
    const list = orders?.list || []
    recent.value = list.slice(0, 5)
    stats.orders = counts?.[ORDER_PAGE.ALL] ?? orders?.total ?? list.length
    stats.pendingPay = counts?.[ORDER_PAGE.PENDING_PAY] ?? list.filter((o) => o.status === 'pendingPayment').length
    stats.pendingShip = counts?.[ORDER_PAGE.PACKAGING] ?? list.filter((o) => o.status === 'pendingShipment').length
    stats.products = (productPage?.list || []).length
    stats.coupons = (coupons || []).filter((c) => c.status === 'ON_SHELF').length
    stats.banners = (banners || []).length
  } finally {
    loading.value = false
  }
}

async function rebuildEs() {
  rebuilding.value = true
  try {
    await adminRebuildEs()
    showToast('已触发索引重建')
  } catch (e) {
    showToast(e.message || '重建失败')
  } finally {
    rebuilding.value = false
  }
}

onMounted(load)
</script>
