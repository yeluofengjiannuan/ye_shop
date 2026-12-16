<template>
  <div>
    <SiteHeader />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>{{ currentName }}</span>
      </div>
    </div>

    <main class="wrap">
      <div class="cat-page">
        <!-- ============ 左侧分类树 ============ -->
        <aside class="cat-side">
          <div class="side-title">商品分类</div>

          <template v-for="c in tree" :key="c.id">
            <div
              class="side-row"
              :class="{ on: c.id === categoryId || current?.parent?.id === c.id }"
              @click="go(c.id)"
            >
              <span>{{ c.name }}</span>
              <em v-if="c.children?.length">{{ c.children.length }}</em>
            </div>

            <!-- 二级分类：选中父类或它的子类时都展开 -->
            <div
              v-if="(c.id === categoryId || current?.parent?.id === c.id) && c.children?.length"
              class="side-sub"
            >
              <div
                v-for="s in c.children"
                :key="s.id"
                class="side-row sub"
                :class="{ on: s.id === categoryId }"
                @click="go(s.id)"
              >{{ s.name }}</div>
            </div>
          </template>
        </aside>

        <!-- ============ 右侧列表 ============ -->
        <section class="cat-main">
          <div class="cat-head">
            <div class="ttl">
              <h2>{{ currentName }}</h2>
              <span class="cnt" v-if="!loading && !error">
                {{ isEnd ? `共 ${list.length} 件` : `已加载 ${list.length} 件` }}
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
            {{ error }}<span class="retry" @click="init">重试</span>
          </div>
          <div v-else-if="list.length" class="grid4">
            <ProductCard
              v-for="p in list"
              :key="p.id"
              :product="p"
              :height="238"
            />
          </div>
          <div v-else class="state">这个分类下还没有商品</div>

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
      </div>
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
import { useRouter } from 'vue-router'
import SiteHeader from '../components/SiteHeader.vue'
import ProductCard from '../components/ProductCard.vue'
import { fetchCategoryTree, fetchCategoryProducts, SORT_OPTIONS, SORT_TYPES } from '../api/catalog'

const props = defineProps({ id: { type: Number, default: 0 } })

const router = useRouter()
const tree = ref([])
const list = ref([])
const loading = ref(true)
const error = ref('')
const sortKey = ref(SORT_TYPES.default)
const cursor = ref(null)
const isEnd = ref(true)
const loadingMore = ref(false)
const moreError = ref('')

let requestId = 0

const sorts = SORT_OPTIONS

/** 没传 id（/category）时默认第一个一级分类 */
const categoryId = computed(() => Number(props.id) || tree.value[0]?.id || 0)

/** 当前选中的可能是二级分类，要能找到父类 */
const current = computed(() => {
  const id = categoryId.value
  for (const c of tree.value) {
    if (c.id === id) return { node: c, parent: null }
    const child = (c.children || []).find((x) => x.id === id)
    if (child) return { node: child, parent: c }
  }
  return null
})

const currentName = computed(() => {
  if (!current.value) return '全部商品'
  const { node, parent } = current.value
  return parent ? `${parent.name} / ${node.name}` : node.name
})

const go = (id) => router.push(`/category/${id}`)

/** 加载首屏（也用于重试/换分类/换排序） */
async function load() {
  const id = categoryId.value
  const request = ++requestId
  loadingMore.value = false
  moreError.value = ''
  cursor.value = null
  isEnd.value = true

  if (!id) {
    list.value = []
    loading.value = false
    error.value = ''
    return
  }

  loading.value = true
  error.value = ''
  try {
    const includeChildren = !current.value?.parent
    const res = await fetchCategoryProducts(id, {
      includeChildren,
      sortType: sortKey.value,
      querySize: 20
    })
    if (request !== requestId) return
    list.value = res.list
    cursor.value = res.cursor
    isEnd.value = res.isEnd || !res.cursor?.sortId
  } catch (e) {
    if (request !== requestId) return
    error.value = e.message || '商品加载失败'
    list.value = []
  } finally {
    if (request === requestId) loading.value = false
  }
}

/** 首屏 + 重新拉分类树（分类接口失败时重试） */
async function init() {
  loading.value = true
  error.value = ''
  try {
    tree.value = await fetchCategoryTree()
  } catch (e) {
    tree.value = []
    error.value = e.message || '分类加载失败'
    loading.value = false
    return
  }
  await load()
}

async function loadMore() {
  if (loading.value || loadingMore.value || isEnd.value) return
  const request = requestId
  loadingMore.value = true
  moreError.value = ''
  try {
    const includeChildren = !current.value?.parent
    const res = await fetchCategoryProducts(categoryId.value, {
      includeChildren,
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

init()
watch(() => props.id, load)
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
