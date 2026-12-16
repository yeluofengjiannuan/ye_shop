<template>
  <div class="ad-card">
    <div class="ad-card-head">
      <h3>商品</h3>
      <div class="ad-tools">
        <input v-model.trim="keyword" class="ad-input" placeholder="搜索商品名 / 关键词" @keyup.enter="search" />
        <button class="mini" :disabled="loading" @click="search">搜索</button>
        <button v-if="keyword" class="mini" :disabled="loading" @click="reset">重置</button>
        <span class="muted">{{ loadedLabel }}</span>
      </div>
    </div>

    <div v-if="loading" class="ad-empty">加载中…</div>
    <div v-else-if="!list.length" class="ad-empty">没有匹配的商品</div>
    <table v-else class="ad-table">
      <thead>
        <tr><th>ID</th><th>商品</th><th>价格</th><th>销量</th><th>状态</th><th>操作</th></tr>
      </thead>
      <tbody>
        <tr v-for="p in list" :key="p.id">
          <td class="mono">{{ p.id }}</td>
          <td>
            <div class="pd-name">{{ p.name }}</div>
            <div class="muted">{{ p.sellPoint }}</div>
          </td>
          <td>¥{{ money(p.price) }}</td>
          <td>{{ p.salesCount ?? 0 }}</td>
          <td>
            <span class="pill" :class="p.status === 'active' ? 'done' : 'muted'">
              {{ p.status === 'active' ? '在架' : '下架' }}
            </span>
          </td>
          <td class="ops">
            <button v-if="p.status === 'active'" class="mini danger" :disabled="busy === p.id" @click="toggle(p, false)">下架</button>
            <button v-else class="mini" :disabled="busy === p.id" @click="toggle(p, true)">上架</button>
          </td>
        </tr>
      </tbody>
    </table>

    <div v-if="!loading && list.length && !isEnd" class="ad-pager">
      <button class="mini" :disabled="loadingMore" @click="loadMore">
        {{ loadingMore ? '加载中…' : '加载更多' }}
      </button>
      <span class="muted">已加载 {{ list.length }} 条</span>
    </div>

    <p class="ad-note">
      无关键词走 <code>/api/product/scroll/query/list</code> 游标列表，有关键词走
      <code>/api/product/search</code>（ES）；下一页都用加载更多，不再一次拉 50 条。
      上下架/写入接口现在要求管理员 token（<code>ROLE_ADMIN</code>）。
    </p>

    <transition name="fade"><div v-if="toast" class="toast">{{ toast }}</div></transition>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { adminScrollProducts, adminSearchProducts, adminOnShelf, adminOffShelf } from '../api/admin'
import { money } from '../utils/format'

const keyword = ref('')
const currentKeyword = ref('')
const list = ref([])
const loading = ref(true)
const loadingMore = ref(false)
const isEnd = ref(true)
const busy = ref(null)
const toast = ref('')
// 无关键词时存 { beginId }；有关键词时存 { sortId, sortValue }
const cursor = ref(null)
let requestId = 0
let t = null

const loadedLabel = computed(() => {
  if (!list.value.length) return ''
  return currentKeyword.value ? `已加载 ${list.value.length} 条` : (isEnd.value ? `共 ${list.value.length} 条` : `已加载 ${list.value.length} 条`)
})

const showToast = (m) => {
  toast.value = m
  clearTimeout(t)
  t = setTimeout(() => (toast.value = ''), 2200)
}

async function loadFirst() {
  const request = ++requestId
  const kw = keyword.value.trim()
  currentKeyword.value = kw
  loading.value = true
  loadingMore.value = false
  list.value = []
  cursor.value = null
  isEnd.value = true

  try {
    if (kw) {
      const res = await adminSearchProducts(kw, { querySize: 20 })
      if (request !== requestId) return
      list.value = res.list
      cursor.value = res.cursor
        ? { sortId: res.cursor.sortId, sortValue: res.cursor.sortValue }
        : null
      isEnd.value = res.isEnd || !res.cursor?.sortId
    } else {
      const res = await adminScrollProducts({ querySize: 20, beginId: 0 })
      if (request !== requestId) return
      list.value = res.list
      cursor.value = res.nextBeginId ? { beginId: res.nextBeginId } : null
      isEnd.value = res.isEnd || !res.nextBeginId
    }
  } catch (e) {
    if (request !== requestId) return
    list.value = []
    showToast(e.message || '加载失败')
  } finally {
    if (request === requestId) loading.value = false
  }
}

async function loadMore() {
  if (loading.value || loadingMore.value || isEnd.value) return
  const request = requestId
  loadingMore.value = true
  try {
    let res
    if (currentKeyword.value) {
      res = await adminSearchProducts(currentKeyword.value, {
        querySize: 20,
        sortId: cursor.value?.sortId,
        sortValue: cursor.value?.sortValue
      })
    } else {
      res = await adminScrollProducts({
        querySize: 20,
        beginId: cursor.value?.beginId
      })
    }
    if (request !== requestId) return

    const existing = new Set(list.value.map((p) => p.id))
    list.value = [...list.value, ...res.list.filter((p) => !existing.has(p.id))]
    if (currentKeyword.value) {
      cursor.value = res.cursor
        ? { sortId: res.cursor.sortId, sortValue: res.cursor.sortValue }
        : null
      isEnd.value = res.isEnd || !res.cursor?.sortId
    } else {
      cursor.value = res.nextBeginId ? { beginId: res.nextBeginId } : null
      isEnd.value = res.isEnd || !res.nextBeginId
    }
  } catch (e) {
    showToast(e.message || '加载更多失败')
  } finally {
    if (request === requestId) loadingMore.value = false
  }
}

const search = () => loadFirst()

const reset = () => {
  keyword.value = ''
  loadFirst()
}

async function toggle(p, on) {
  busy.value = p.id
  try {
    if (on) await adminOnShelf(p.id)
    else await adminOffShelf(p.id)
    p.status = on ? 'active' : 'inactive'
    showToast(on ? '已上架' : '已下架')
  } catch (e) {
    showToast(e.message || '操作失败')
  } finally {
    busy.value = null
  }
}

onMounted(loadFirst)
</script>
