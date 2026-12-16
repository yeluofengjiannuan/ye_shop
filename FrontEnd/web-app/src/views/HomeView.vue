<template>
  <div>
    <SiteHeader nav :categories="categories" />

    <main class="wrap">
      <!-- ================= 首屏 ================= -->
      <section class="hero">
        <CategoryPanel :categories="categories" @select="onCatSelect" />

        <div
          class="banner"
          :class="{ clickable: !!bannerLink }"
          :role="bannerLink ? 'link' : undefined"
          :tabindex="bannerLink ? 0 : undefined"
          :aria-label="bannerLink ? `查看：${currentSlide.title || '轮播图'}` : undefined"
          @click="openBanner"
          @keydown.enter="openBanner"
          @mouseenter="pauseBanner"
          @mouseleave="resumeBanner"
        >
          <img class="b-img" :src="heroImage" :alt="currentSlide.title || ''" />
          <div class="b-inner">
            <div class="b-eyebrow">AUTUMN EDITION · 2026</div>
            <h1>山野器物</h1>
            <p>秋季特辑 · 满 199 减 40，新客再减 20</p>
            <div class="b-cta">进入专题 <svg><use href="#i-arrow" /></svg></div>
          </div>
          <div class="b-dots" @click.stop>
            <i
              v-for="n in slideCount"
              :key="n"
              :class="{ on: n - 1 === effectiveSlide }"
              @click="goToSlide(n - 1)"
            ></i>
          </div>
        </div>

        <div class="sidecards">
          <div class="sc">
            <div class="deco"></div>
            <h4>新客礼</h4>
            <p>首次下单立减</p>
            <div class="amt"><i>¥</i>30</div>
          </div>
          <div class="sc dark">
            <div class="deco"></div>
            <h4>周三会员日</h4>
            <p>积分翻倍 · 专属客服</p>
            <div class="pill">了解权益 <svg style="width: 12px; height: 12px"><use href="#i-arrow-sm" /></svg></div>
          </div>
        </div>
      </section>

      <!-- ================= 服务承诺 ================= -->
      <section class="promise">
        <div class="pi">
          <svg><use href="#i-truck" /></svg>
          <div><b>48 小时发货</b><span>当天下单，次日出库</span></div>
        </div>
        <div class="pi">
          <svg><use href="#i-shield" /></svg>
          <div><b>正品保障</b><span>品牌直供，假一赔十</span></div>
        </div>
        <div class="pi">
          <svg><use href="#i-box" /></svg>
          <div><b>满 99 包邮</b><span>顺丰 / 京东任选</span></div>
        </div>
        <div class="pi">
          <svg><use href="#i-return" /></svg>
          <div><b>7 天无理由</b><span>不喜欢直接退，运费我们出</span></div>
        </div>
      </section>

      <!-- ================= 本周精选 ================= -->
      <section class="block">
        <div class="blk-hd">
          <div>
            <h2>本周精选</h2>
            <span class="sub">编辑挑选 · 每周四更新</span>
          </div>
          <div class="tabs">
            <div
              v-for="tab in tabs"
              :key="tab.key"
              class="t"
              :class="{ on: tab.key === activeTab }"
              @click="activeTab = tab.key"
            >{{ tab.label }}</div>
          </div>
        </div>

        <div v-if="loading.hot" class="grid4">
          <div v-for="n in 4" :key="n" class="sk sk-card"></div>
        </div>
        <div v-else-if="error.hot" class="state">
          {{ error.hot }}<span class="retry" @click="loadHot">重试</span>
        </div>
        <div v-else-if="hot.length" class="grid4">
          <ProductCard
            v-for="(p, i) in hot"
            :key="p.id"
            :product="p"
            :height="238"
            :badge="badgeOf(p)"
            :soft="isNew(p)"
          />
        </div>
        <div v-else class="state">暂时没有商品</div>
      </section>

      <!-- ================= 会员横幅 ================= -->
      <section class="member">
        <div class="ring r1"></div>
        <div class="ring r2"></div>
        <div>
          <h3>周三会员日 · 双倍积分</h3>
          <p>专属客服 · 优先发货 · 每月 8 号免邮 · 积分可直接抵现</p>
        </div>
        <div class="cta">查看会员权益 <svg><use href="#i-arrow" /></svg></div>
      </section>

      <!-- ================= 猜你喜欢 ================= -->
      <section class="block">
        <div class="blk-hd">
          <div>
            <h2>猜你喜欢</h2>
            <span class="sub">根据浏览与收藏推荐</span>
          </div>
          <div class="more" @click="loadFeed({ next: true })">换一批 <svg><use href="#i-arrow-sm" /></svg></div>
        </div>

        <div v-if="loading.feed" class="grid5">
          <div v-for="n in 5" :key="n" class="sk sk-card"></div>
        </div>
        <div v-else-if="error.feed" class="state">
          {{ error.feed }}<span class="retry" @click="loadFeed()">重试</span>
        </div>
        <div v-else-if="feed.length" class="grid5">
          <ProductCard
            v-for="p in feed"
            :key="p.id"
            :product="p"
            :height="172"
          />
        </div>
        <div v-else class="state">暂时没有商品</div>
      </section>
    </main>

    <!-- ================= 页脚 ================= -->
    <footer class="foot">
      <div class="wrap">
        <div class="f-in">
          <div class="f-brand">
            <b>野铺</b>
            <p>一间只卖「用得久」的杂货铺。<br />茶器、香薰、手作器物与户外小物，<br />每一件都自己先用三个月。</p>
          </div>
          <div class="f-col">
            <h4>购物指南</h4>
            <a>购物流程</a><a>会员介绍</a><a>常见问题</a><a>联系客服</a>
          </div>
          <div class="f-col">
            <h4>配送方式</h4>
            <a>满 99 包邮</a><a>48 小时发货</a><a>偏远地区说明</a><a>海外直邮</a>
          </div>
          <div class="f-col">
            <h4>支付与售后</h4>
            <a>在线支付</a><a>发票说明</a><a>7 天无理由</a><a>退款流程</a>
          </div>
          <div class="f-col">
            <h4>关于野铺</h4>
            <a>品牌故事</a><a>实体店地址</a><a>加入我们</a><a>商家合作</a>
          </div>
        </div>
        <div class="f-bot">
          <div class="l">
            <span>© 2026 野铺 YE SHOP</span><i>|</i>
            <span>浙ICP备 0000000 号</span><i>|</i>
            <span>前端联调版本 · 数据来自本地后端</span>
          </div>
          <div>
            <router-link to="/admin" style="color: inherit">后台管理</router-link>
            <span style="margin: 0 8px; color: #4A463D">|</span>
            Designed for ye_shop
          </div>
        </div>
      </div>
    </footer>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import CategoryPanel from '../components/CategoryPanel.vue'
import SiteHeader from '../components/SiteHeader.vue'
import ProductCard from '../components/ProductCard.vue'
import { fetchBanners, fetchCategories, fetchHotProducts, fetchProductFeed } from '../api/home'
import { fetchCategoryProducts, SORT_TYPES } from '../api/catalog'
import { USE_REMOTE_BANNER, looksLikeUrl, bannerFallback } from '../config'

const LOCAL_BANNER_COUNT = 3
const BANNER_INTERVAL_MS = 5000

const banners = ref([])
const categories = ref([])
const hot = ref([])
const feed = ref([])
const activeTab = ref('all')
const slideIndex = ref(0)

const loading = reactive({ hot: true, feed: true })
const error = reactive({ hot: '', feed: '' })

let hotRequestId = 0
let feedRequestId = 0
let feedNextId = null
let feedIsEnd = false
let bannerTimer = null
let bannerPaused = false

const localSlides = Array.from({ length: LOCAL_BANNER_COUNT }, (_, index) => ({
  image: bannerFallback(index),
  link: '',
  title: ''
}))

/**
 * 后端 getBannerList 里的 linkUrl 目前是 /product/detail?productId=15272，
 * 前端商品详情路由是 /product/:id；统一转成站内路由，外链保持原样。
 */
const normalizeBannerLink = (raw) => {
  if (typeof raw !== 'string') return ''
  const value = raw.trim()
  if (!value) return ''
  if (/^https?:\/\//i.test(value)) return value
  if (!value.startsWith('/') || value.startsWith('//')) return ''
  let url
  try {
    url = new URL(value, window.location.origin)
  } catch {
    return ''
  }
  if (url.origin !== window.location.origin) return ''
  if (url.pathname === '/product/detail') {
    const productId = url.searchParams.get('productId')
    return /^\d+$/.test(productId || '') ? `/product/${productId}` : ''
  }
  return `${url.pathname}${url.search}${url.hash}`
}

/** 首页轮播：优先用后端启用的 banner，接口失败或没有数据时回退本地 3 张 */
const slides = computed(() => {
  if (!USE_REMOTE_BANNER || !banners.value.length) return localSlides
  return banners.value.map((banner, index) => ({
    image: looksLikeUrl(banner.imageUrl) ? banner.imageUrl : bannerFallback(index),
    link: normalizeBannerLink(banner.linkUrl),
    title: banner.title || ''
  }))
})

const slideCount = computed(() => slides.value.length)
const effectiveSlide = computed(() => Math.min(slideIndex.value, slideCount.value - 1))
const currentSlide = computed(() => slides.value[effectiveSlide.value] || localSlides[0])
const heroImage = computed(() => currentSlide.value.image)
const bannerLink = computed(() => currentSlide.value.link)

/** 轮播计时器：单张、悬停或页面不可见时不跑，避免后台标签页空转 */
const stopBannerTimer = () => {
  if (bannerTimer) {
    clearInterval(bannerTimer)
    bannerTimer = null
  }
}

const startBannerTimer = () => {
  stopBannerTimer()
  if (bannerPaused || slideCount.value <= 1 || document.hidden) return
  bannerTimer = setInterval(() => {
    slideIndex.value = (effectiveSlide.value + 1) % slideCount.value
  }, BANNER_INTERVAL_MS)
}

/** 手动点 dot 后重新计时，避免刚切完马上又自动跳走 */
const goToSlide = (index) => {
  slideIndex.value = index
  startBannerTimer()
}

const pauseBanner = () => {
  bannerPaused = true
  stopBannerTimer()
}

const resumeBanner = () => {
  bannerPaused = false
  startBannerTimer()
}

const onVisibilityChange = () => {
  if (document.hidden) stopBannerTimer()
  else startBannerTimer()
}

const router = useRouter()

/** 当前轮播有 linkUrl 时整张图可点；外链新窗口打开，站内链接走 vue-router */
const openBanner = () => {
  const target = bannerLink.value
  if (!target) return
  if (/^https?:\/\//i.test(target)) {
    window.open(target, '_blank', 'noopener,noreferrer')
    return
  }
  router.push(target)
}

const onCatSelect = (item) => {
  if (item?.id) router.push(`/category/${item.id}`)
  else router.push('/category')
}

const isNew = (p) => Number(p.viewCount || 0) === 0

/** 只给销量前二挂「热卖」，否则每张卡都是热卖，等于没有角标 */
const topSalesIds = computed(() =>
  [...hot.value]
    .sort((a, b) => Number(b.salesCount || 0) - Number(a.salesCount || 0))
    .slice(0, 2)
    .map((p) => p.id)
)

const badgeOf = (p) => {
  if (topSalesIds.value.includes(p.id)) return '热卖'
  if (isNew(p)) return '新品'
  return ''
}

/** 切品类 tab：全部 + 前 4 个分类；分类 tab 走分类商品接口 */
const tabs = computed(() => [
  { key: 'all', label: '全部' },
  ...categories.value.slice(0, 4).map((c) => ({ key: String(c.id), label: c.name }))
])

async function loadBanners() {
  // [BACKEND-TODO] linkUrl 可能指向已下架商品（当前 #2 -> 16710）；后端应在返回列表前按商品状态过滤
  try {
    banners.value = (await fetchBanners()) || []
  } catch {
    banners.value = []
  }
}

async function loadCategories() {
  try {
    const tree = (await fetchCategories()) || []
    categories.value = tree.filter((c) => c.parentId === 0 || c.parentId == null)
  } catch {
    categories.value = []
  }
}

async function loadHot() {
  const requestId = ++hotRequestId
  loading.hot = true
  error.hot = ''
  try {
    let list
    if (activeTab.value === 'all') {
      list = await fetchHotProducts(8)
    } else {
      const res = await fetchCategoryProducts(Number(activeTab.value), {
        includeChildren: true,
        sortType: SORT_TYPES.default,
        querySize: 8
      })
      list = res.list
    }
    if (requestId !== hotRequestId) return
    hot.value = list
  } catch (e) {
    if (requestId !== hotRequestId) return
    error.hot = e.message || '热销商品加载失败'
  } finally {
    if (requestId === hotRequestId) loading.hot = false
  }
}

/**
 * 猜你喜欢
 * 首次从头拿，换一批带上一次返回的 beginId；到末尾后自动重新开始。
 */
async function loadFeed({ next = false } = {}) {
  if (next && loading.feed) return
  const requestId = ++feedRequestId
  loading.feed = true
  error.feed = ''
  try {
    const beginId = next ? (feedIsEnd ? undefined : feedNextId) : undefined
    const { list, nextBeginId, isEnd } = await fetchProductFeed({ querySize: 10, beginId })
    if (requestId !== feedRequestId) return

    // 和「本周精选」错开，避免两栏重复；过滤后不足 5 条就不过滤
    const hotIds = new Set(hot.value.map((p) => p.id))
    const rest = list.filter((p) => !hotIds.has(p.id))
    feed.value = (rest.length >= 5 ? rest : list).slice(0, 10)
    feedNextId = nextBeginId || null
    feedIsEnd = isEnd || !nextBeginId
  } catch (e) {
    if (requestId !== feedRequestId) return
    error.feed = e.message || '推荐加载失败'
  } finally {
    if (requestId === feedRequestId) loading.feed = false
  }
}

watch(activeTab, loadHot)

watch(slideCount, () => {
  if (slideIndex.value >= slideCount.value) slideIndex.value = 0
  startBannerTimer()
})

onMounted(() => {
  document.addEventListener('visibilitychange', onVisibilityChange)
  loadBanners()
  loadCategories()
  loadHot()
  loadFeed()
  startBannerTimer()
})

onUnmounted(() => {
  stopBannerTimer()
  document.removeEventListener('visibilitychange', onVisibilityChange)
})
</script>
