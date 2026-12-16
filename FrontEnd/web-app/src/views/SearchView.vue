<template>
  <div>
    <SiteHeader :initial-keyword="keyword" />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>搜索 “{{ keyword }}”</span>
      </div>
    </div>

    <main class="wrap">
      <section class="search-page">
        <div class="cat-head">
          <div class="ttl">
            <h2>搜索 “{{ keyword }}”</h2>
            <span class="cnt" v-if="!loading && !error">
              {{ keyword ? (isEnd ? `找到 ${list.length} 件商品` : `已加载 ${list.length} 件`) : '' }}
            </span>
          </div>
          <div class="sort">
            <span
              v-for="s in sorts"
              :key="s.key"
              class="s"
              :class="{ on: sortKey === s.key }"
              @click="sortKey = s.key"
            >{{ s.label }}</span>
          </div>
        </div>

        <div v-if="loading" class="grid4">
          <div v-for="n in 8" :key="n" class="sk sk-card"></div>
        </div>

        <div v-else-if="error" class="state">
          {{ error }}<span class="retry" @click="load">重试</span>
        </div>

        <div v-else-if="list.length" class="grid4">
          <ProductCard
            v-for="p in list"
            :key="p.id"
            :product="p"
            :height="238"
          />
        </div>

        <div v-else class="empty-search">
          <div class="es-ico"><svg><use href="#i-search" /></svg></div>
          <p>{{ keyword ? `没有找到和 “${keyword}” 相关的商品` : '输入关键词开始搜索' }}</p>
          <div v-if="hotWords.length" class="hot-words">
            <span>换个词试试：</span>
            <a v-for="w in hotWords" :key="w" @click="go(w)">{{ w }}</a>
          </div>
        </div>

        <div v-if="!loading && !error && list.length" class="load-more">
          <button
            v-if="!isEnd"
            class="btn ghost-btn"
            :disabled="loadingMore"
            @click="loadMore"
          >{{ loadingMore ? '加载中…' : '加载更多' }}</button>
          <span v-else class="end">没有更多了</span>
          <span v-if="moreError" class="form-err">{{ moreError }}</span>
        </div>
      </section>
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
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SiteHeader from '../components/SiteHeader.vue'
import ProductCard from '../components/ProductCard.vue'
import { searchProducts, SORT_OPTIONS, SORT_TYPES } from '../api/catalog'
import { fetchHotKeywords } from '../api/home'

const route = useRoute()
const router = useRouter()

const keyword = computed(() => String(route.query.keyword || '').trim())
const list = ref([])
const loading = ref(true)
const error = ref('')
const sortKey = ref(SORT_TYPES.default)
const hotWords = ref([])
const cursor = ref(null)
const isEnd = ref(true)
const loadingMore = ref(false)
const moreError = ref('')

let requestId = 0

const sorts = SORT_OPTIONS

const go = (w) => router.push({ path: '/search', query: { keyword: w } })

async function load() {
  const kw = keyword.value
  const request = ++requestId
  loadingMore.value = false
  moreError.value = ''
  cursor.value = null
  isEnd.value = true

  if (!kw) {
    list.value = []
    loading.value = false
    error.value = ''
    return
  }

  loading.value = true
  error.value = ''
  try {
    const res = await searchProducts(kw, { sortType: sortKey.value, querySize: 20 })
    if (request !== requestId) return
    list.value = res.list
    cursor.value = res.cursor
    isEnd.value = res.isEnd || !res.cursor?.sortId
  } catch (e) {
    if (request !== requestId) return
    error.value = e.message || '搜索失败'
    list.value = []
  } finally {
    if (request === requestId) loading.value = false
  }
}

async function loadMore() {
  if (loading.value || loadingMore.value || isEnd.value) return
  const request = requestId
  loadingMore.value = true
  moreError.value = ''
  try {
    const res = await searchProducts(keyword.value, {
      sortType: sortKey.value,
      querySize: 20,
      sortId: cursor.value?.sortId,
      sortValue: cursor.value?.sortValue
    })
    if (request !== requestId) return
    const existing = new Set(list.value.map((p) => p.id))
    list.value = [...list.value, ...res.list.filter((p) => !existing.has(p.id))]
    cursor.value = res.cursor
    isEnd.value = res.isEnd || !res.cursor?.sortId
  } catch (e) {
    if (request === requestId) moreError.value = e.message || '加载更多失败'
  } finally {
    if (request === requestId) loadingMore.value = false
  }
}

fetchHotKeywords()
  .then((words) => {
    hotWords.value = words
  })
  .catch(() => {
    hotWords.value = []
  })

watch(keyword, load, { immediate: true })
watch(sortKey, load)
</script>

<style scoped>
.load-more {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 26px 0 8px;
}

.load-more .end {
  font-size: 12px;
  color: var(--muted);
}
</style>
