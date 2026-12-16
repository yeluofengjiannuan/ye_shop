<template>
  <div>
    <SiteHeader />

    <!-- ================= 面包屑 ================= -->
    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span v-if="product">{{ product.name }}</span>
        <span v-else>商品详情</span>
      </div>
    </div>

    <main class="wrap">
      <!-- 加载中 -->
      <div v-if="loading" class="detail-skeleton">
        <div class="sk" style="height: 460px; width: 460px"></div>
        <div class="sk" style="height: 460px; flex: 1"></div>
      </div>

      <!-- 出错 -->
      <div v-else-if="error" class="state" style="padding: 80px 0">
        {{ error }}<span class="retry" @click="load">重试</span>
      </div>

      <template v-else-if="product">
        <!-- ================= 主区 ================= -->
        <section class="pd">
          <!-- 图集 -->
          <div class="gallery">
            <div class="main-shot">
              <img :src="activeImage" :alt="product.name" @error="onMainError" />
            </div>
            <div class="thumbs">
              <div
                v-for="(img, i) in galleryImages"
                :key="i"
                class="th"
                :class="{ on: img === activeImage }"
                @click="activeImage = img"
              >
                <img :src="img" alt="" />
              </div>
            </div>
          </div>

          <!-- 信息 -->
          <div class="pd-info">
            <h1>{{ product.name }}</h1>
            <p class="sell">{{ product.sellPoint }}</p>

            <div class="price-box">
              <div class="row1">
                <span class="lab">价格</span>
                <span class="big"><i>¥</i>{{ money(currentPrice) }}</span>
                <span v-if="hasEnterprise" class="ent-tag">企业价 ¥{{ money(currentSpec?.enterprisePrice ?? product.enterprisePrice) }}</span>
              </div>
              <div class="row2">
                <span>已售 {{ product.salesCount }}</span>
                <i>|</i>
                <span>库存 {{ currentStock }}</span>
                <i>|</i>
                <span>浏览 {{ product.viewCount }}</span>
                <i>|</i>
                <span>编号 {{ product.id }}</span>
              </div>
            </div>

            <div v-if="specs.length" class="spec-block">
              <div class="lab">规格</div>
              <div class="chips">
                <span
                  v-for="(s, i) in specs"
                  :key="s.id"
                  class="chip"
                  :class="{ on: i === specIndex }"
                  @click="specIndex = i"
                >{{ s.specText }}</span>
              </div>
            </div>

            <div class="qty-block">
              <div class="lab">数量</div>
              <div class="stepper">
                <button :disabled="qty <= 1 || !canBuy" @click="qty > 1 && qty--">−</button>
                <span>{{ qty }}</span>
                <button :disabled="qty >= currentStock || !canBuy" @click="qty < currentStock && qty++">＋</button>
              </div>
              <span class="stock-hint" v-if="stockHint">{{ stockHint }}</span>
            </div>

            <div class="actions">
              <button
                class="btn ghost-btn"
                :title="collected ? '点击取消收藏' : '点击收藏'"
                @click="toggleCollect"
              >{{ collected ? '已收藏' : '收藏' }}</button>
              <button class="btn ghost-btn" @click="askService">联系客服</button>
              <button class="btn cart" :disabled="!canBuy" @click="addToCart">加入购物车</button>
              <button class="btn buy" :disabled="!canBuy" @click="buyNow">立即购买</button>
            </div>

            <div class="pd-service">
              <div><svg><use href="#i-truck" /></svg><span>48 小时发货</span></div>
              <div><svg><use href="#i-shield" /></svg><span>正品保障</span></div>
              <div><svg><use href="#i-box" /></svg><span>满 99 包邮</span></div>
              <div><svg><use href="#i-return" /></svg><span>7 天无理由</span></div>
            </div>
          </div>
        </section>

        <!-- ================= 详情 ================= -->
        <section class="block">
          <div class="blk-hd">
            <div>
              <h2>商品详情</h2>
              <span class="sub">商品介绍与规格说明</span>
            </div>
          </div>
          <div class="desc card">
            <div v-if="product.description" class="desc-html" v-html="product.description"></div>
            <div v-else class="state">这件商品还没有填写详情</div>
          </div>
        </section>

        <!-- ================= 相关推荐 ================= -->
        <section class="block">
          <div class="blk-hd">
            <div>
              <h2>相关推荐</h2>
              <span class="sub">同类商品推荐</span>
            </div>
          </div>
          <div v-if="related.length" class="grid5">
            <ProductCard v-for="p in related" :key="p.id" :product="p" :height="172" />
          </div>
          <div v-else class="state">暂时没有相关商品</div>
        </section>
      </template>
    </main>

    <!-- toast -->
    <transition name="fade">
      <div v-if="toast" class="toast">{{ toast }}</div>
    </transition>

    <!-- ================= 页脚 ================= -->
    <footer class="foot">
      <div class="wrap">
        <div class="f-bot" style="border-top: 0">
          <div class="l">
            <span>© 2026 野铺 YE SHOP</span><i>|</i>
            <span>前端联调版本 · 数据来自本地后端</span>
          </div>
          <div>Designed for ye_shop</div>
        </div>
      </div>
    </footer>
  </div>
</template>

<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import ProductCard from '../components/ProductCard.vue'
import SiteHeader from '../components/SiteHeader.vue'
import { fetchProductDetail, fetchRelatedProducts } from '../api/catalog'
import { addToCart as apiAddToCart } from '../api/cart'
import { addCollection, removeCollections } from '../api/user'
import { isLoggedIn, refreshCartCount } from '../store/auth'
import { USE_REMOTE_IMAGES, looksLikeUrl, coverFallback, COVER_PLACEHOLDER, SUPER_ADMIN } from '../config'
import { money } from '../utils/format'

const router = useRouter()
const props = defineProps({ id: { type: Number, required: true } })

const product = ref(null)
const related = ref([])
const loading = ref(true)
const error = ref('')
const specIndex = ref(0)
const qty = ref(1)
const activeImage = ref('')
const toast = ref('')
let toastTimer = null
let requestId = 0

const specs = computed(() => product.value?.specList || [])
const currentSpec = computed(() => specs.value[specIndex.value] || null)
const currentPrice = computed(() => currentSpec.value?.price ?? product.value?.price ?? 0)
const currentStock = computed(() => Number(currentSpec.value?.stock ?? product.value?.stock ?? 0))
const canBuy = computed(() => specs.value.length > 0 && currentStock.value > 0)
const collected = computed(() => Number(product.value?.isCollection) === 1)

const stockHint = computed(() => {
  if (!specs.value.length) return '暂无可售规格'
  if (currentStock.value <= 0) return '已售罄'
  if (currentStock.value <= 5) return `仅剩 ${currentStock.value} 件`
  return ''
})

const hasEnterprise = computed(() => {
  const v = currentSpec.value?.enterprisePrice ?? product.value?.enterprisePrice
  return v !== null && v !== undefined && Number(v) > 0
})

/** 图集：远程图开关关掉时，用同分类的占位图凑一组，视觉上像多图 */
const galleryImages = computed(() => {
  const p = product.value
  if (!p) return []
  if (USE_REMOTE_IMAGES) {
    const urls = (p.imageUrls || []).map((x) => x.imageUrl).filter(looksLikeUrl)
    const list = [...new Set(urls)]
    if (looksLikeUrl(p.image) && !list.includes(p.image)) list.unshift(p.image)
    if (list.length) return list
  }
  const cid = Number(p.categoryId) || 1
  return [coverFallback(cid), coverFallback(cid + 1), coverFallback(cid + 2), coverFallback(cid + 3)]
})

const onMainError = () => {
  if (activeImage.value !== COVER_PLACEHOLDER) activeImage.value = COVER_PLACEHOLDER
}

const showToast = (msg) => {
  toast.value = msg
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (toast.value = ''), 2200)
}

const requireLogin = () => {
  if (isLoggedIn.value) return true
  router.push({ path: '/login', query: { redirect: `/product/${props.id}` } })
  return false
}

async function addProductToCart({ notify = true } = {}) {
  if (!requireLogin()) return false
  if (!canBuy.value) {
    showToast(stockHint.value || '该商品暂时无法购买')
    return false
  }
  try {
    await apiAddToCart(product.value.id, currentSpec.value?.id ?? null, qty.value)
    await refreshCartCount()
    if (notify) showToast('已加入购物车')
    return true
  } catch (e) {
    showToast(e.message || '加入购物车失败')
    return false
  }
}

const addToCart = () => addProductToCart()

const buyNow = async () => {
  const ok = await addProductToCart({ notify: false })
  if (ok) router.push('/cart')
}

/** 带着商品去问客服：跳到 /chat，把商品 id 一起带过去 */
const askService = () => {
  if (!requireLogin()) return
  router.push({
    path: '/chat',
    query: {
      to: SUPER_ADMIN.contactId,
      productId: product.value?.id || props.id
    }
  })
}

async function toggleCollect() {
  if (!requireLogin()) return
  try {
    if (collected.value) {
      await removeCollections([product.value.id])
      product.value.isCollection = 0
      showToast('已取消收藏')
    } else {
      await addCollection(product.value.id)
      product.value.isCollection = 1
      showToast('已加入收藏')
    }
  } catch (e) {
    showToast(e.message || '收藏操作失败')
  }
}

async function load() {
  const request = ++requestId
  loading.value = true
  error.value = ''
  related.value = []

  try {
    let detail
    const withAuth = isLoggedIn.value
    try {
      detail = await fetchProductDetail(props.id, { withAuth })
    } catch (e) {
      // token 过期时：请求层已清掉登录态，这里退回匿名详情，避免公开商品页打不开
      if (withAuth && e.isUnauthorized) {
        detail = await fetchProductDetail(props.id, { withAuth: false })
      } else {
        throw e
      }
    }
    if (request !== requestId) return
    if (!detail) throw new Error('商品不存在')

    product.value = detail
    specIndex.value = 0
    qty.value = 1
    activeImage.value = galleryImages.value[0] || COVER_PLACEHOLDER

    // 相关推荐是次要内容：不阻塞主信息展示，失败也不影响购买流程
    fetchRelatedProducts(detail.name, 6)
      .then((list) => {
        if (request === requestId) {
          related.value = list.filter((x) => x.id !== detail.id).slice(0, 5)
        }
      })
      .catch(() => {
        if (request === requestId) related.value = []
      })
  } catch (e) {
    if (request !== requestId) return
    product.value = null
    error.value = e.message || '商品加载失败'
  } finally {
    if (request === requestId) loading.value = false
  }
}

watch(
  currentStock,
  (stock) => {
    if (qty.value > stock) qty.value = Math.max(1, stock)
  }
)

watch(() => props.id, load, { immediate: true })

onUnmounted(() => clearTimeout(toastTimer))
</script>
