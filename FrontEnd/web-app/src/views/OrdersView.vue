<template>
  <div>
    <SiteHeader />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>我的订单</span>
      </div>
    </div>

    <main class="wrap">
      <div v-if="!isLoggedIn" class="state" style="padding: 80px 0">
        登录后才能看订单
        <router-link class="retry" :to="{ path: '/login', query: { redirect: '/orders' } }">去登录</router-link>
      </div>

      <template v-else>
        <div class="cat-head" style="margin-top: 24px">
          <div class="ttl">
            <h2>我的订单</h2>
            <span class="cnt" v-if="!loading && !error">共 {{ total }} 笔</span>
          </div>
          <div class="sort">
            <span
              v-for="f in filters"
              :key="f.key"
              class="s"
              :class="{ on: statusFilter === f.key }"
              @click="changeFilter(f.key)"
            >
              {{ f.label }}
              <em v-if="counts[f.key] !== undefined" class="tab-count">{{ counts[f.key] }}</em>
            </span>
          </div>
        </div>

        <div v-if="loading" class="cart-skeleton">
          <div v-for="n in 3" :key="n" class="sk" style="height: 96px; margin-bottom: 12px"></div>
        </div>

        <div v-else-if="error" class="state">
          {{ error }}<span class="retry" @click="load">重试</span>
        </div>

        <div v-else-if="!list.length" class="state" style="padding: 70px 0">
          {{ statusFilter === filters[0].key ? '还没有订单' : '这个分类下没有订单' }}
          <router-link class="retry" to="/">去逛逛</router-link>
        </div>

        <div v-else class="order-list">
          <router-link
            v-for="o in list"
            :key="o.orderNo"
            class="order-row"
            :to="`/order/${o.orderNo}`"
          >
            <div class="or-top">
              <span class="or-no">订单号 {{ o.orderNo }}</span>
              <span class="or-status" :class="statusOf(o.status).tone">{{ statusOf(o.status).label }}</span>
            </div>
            <div class="or-mid">
              <span class="or-time">{{ formatDateTime(o.createTime) }}</span>
              <span class="or-pay">{{ payText(o.payType) }}</span>
            </div>
            <div class="or-bot">
              <span class="or-amount">合计 <b><i>¥</i>{{ money(o.totalAmount) }}</b></span>
              <span class="or-go">查看详情 <svg><use href="#i-arrow-sm" /></svg></span>
            </div>
          </router-link>
        </div>

        <div v-if="!loading && !error && totalPages > 1" class="pager">
          <button :disabled="page <= 1" @click="go(page - 1)">上一页</button>
          <span>第 {{ page }} / {{ totalPages }} 页</span>
          <button :disabled="page >= totalPages" @click="go(page + 1)">下一页</button>
        </div>
      </template>
    </main>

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
import { computed, onMounted, reactive, ref } from 'vue'
import SiteHeader from '../components/SiteHeader.vue'
import { isLoggedIn } from '../store/auth'
import {
  ORDER_PAGE,
  ORDER_PAGE_OPTIONS,
  fetchOrders,
  fetchOrderCounts,
  statusOf,
  payText
} from '../api/order'
import { formatDateTime, money } from '../utils/format'

const filters = ORDER_PAGE_OPTIONS
const list = ref([])
const total = ref(0)
const counts = reactive({})
const page = ref(1)
const pageSize = 10
const loading = ref(true)
const error = ref('')
const statusFilter = ref(ORDER_PAGE.ALL)

let requestId = 0

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize)))

async function load() {
  const request = ++requestId
  loading.value = true
  error.value = ''
  try {
    const [data, countMap] = await Promise.all([
      fetchOrders(statusFilter.value, page.value, pageSize),
      fetchOrderCounts().catch(() => null)
    ])
    if (request !== requestId) return

    if (countMap) {
      Object.assign(counts, countMap)
    }
    list.value = data?.list || []
    total.value = Number(data?.total ?? list.value.length)

    // 取消订单后当前页可能空了，退回最后一页
    if (page.value > totalPages.value) {
      page.value = totalPages.value
      return load()
    }
  } catch (e) {
    if (request !== requestId) return
    error.value = e.message || '订单加载失败'
    list.value = []
  } finally {
    if (request === requestId) loading.value = false
  }
}

function changeFilter(key) {
  if (statusFilter.value === key) return
  statusFilter.value = key
  page.value = 1
  load()
}

function go(nextPage) {
  if (nextPage < 1 || nextPage > totalPages.value) return
  page.value = nextPage
  load()
}

onMounted(load)
</script>

<style scoped>
.tab-count {
  margin-left: 3px;
  font-style: normal;
  font-size: 11px;
  opacity: .7;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
  margin-top: 24px;
  font-size: 12.5px;
  color: var(--muted);
}

.pager button {
  height: 34px;
  padding: 0 16px;
  border: 1px solid var(--line);
  border-radius: 17px;
  background: #fff;
  color: var(--ink-2);
  font-family: inherit;
  font-size: 12.5px;
  cursor: pointer;
}

.pager button:disabled {
  opacity: .45;
  cursor: not-allowed;
}
</style>
