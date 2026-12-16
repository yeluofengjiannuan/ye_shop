<template>
  <div>
    <SiteHeader />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>购物车</span>
      </div>
    </div>

    <main class="wrap">
      <!-- 未登录（路由守卫已拦，这里作为兜底） -->
      <div v-if="!isLoggedIn" class="state" style="padding: 90px 0">
        登录后才能查看购物车
        <router-link class="retry" :to="{ path: '/login', query: { redirect: '/cart' } }">去登录</router-link>
      </div>

      <template v-else>
        <div class="cat-head" style="margin-top: 24px">
          <div class="ttl">
            <h2>购物车</h2>
            <span class="cnt" v-if="!loading">共 {{ items.length }} 种商品</span>
          </div>
          <div class="more" v-if="items.length" @click="clearAll">清空购物车</div>
        </div>

        <div v-if="loading" class="cart-skeleton">
          <div v-for="n in 2" :key="n" class="sk" style="height: 120px; margin-bottom: 12px"></div>
        </div>

        <div v-else-if="error" class="state">
          {{ error }}<span class="retry" @click="load">重试</span>
        </div>

        <div v-else-if="!items.length" class="empty-cart">
          <div class="es-ico"><svg><use href="#i-cart" /></svg></div>
          <p>购物车还是空的</p>
          <router-link class="btn cart" to="/">去逛逛</router-link>
        </div>

        <div v-else class="cart-layout">
          <div class="cart-list">
            <div v-for="it in items" :key="it.id" class="cart-row">
              <router-link class="ci-cover" :to="`/product/${it.productId}`">
                <img :src="coverOf(it)" alt="" @error="(e) => (e.target.src = COVER_PLACEHOLDER)" />
              </router-link>

              <div class="ci-main">
                <router-link class="ci-name" :to="`/product/${it.productId}`">{{ it.productName }}</router-link>
                <div class="ci-spec">{{ it.specText || '默认规格' }}</div>
              </div>

              <div class="ci-price">¥{{ money(it.price) }}</div>

              <div class="stepper">
                <button :disabled="it.quantity <= 1 || it.updating" @click="changeQty(it, -1)">−</button>
                <span>{{ it.quantity }}</span>
                <button :disabled="it.quantity >= stockOf(it) || it.updating" @click="changeQty(it, 1)">＋</button>
              </div>

              <div class="ci-sub">¥{{ money(it.price * it.quantity) }}</div>

              <div class="ci-del" @click="remove(it)">删除</div>
            </div>
          </div>

          <aside class="cart-sum">
            <h4>结算</h4>
            <div class="sum-row"><span>商品件数</span><b>{{ totalQty }} 件</b></div>
            <div class="sum-row"><span>商品总价</span><b>¥{{ money(totalPrice) }}</b></div>
            <div class="sum-row"><span>运费</span><b>{{ freight === 0 ? '包邮' : '¥' + money(freight) }}</b></div>
            <div class="sum-total">
              <span>应付</span>
              <b><i>¥</i>{{ money(payTotal) }}</b>
            </div>
            <button class="btn buy" :disabled="hasStockIssue" @click="checkout">去结算</button>
            <p v-if="hasStockIssue" class="sum-tip" style="color: var(--accent)">
              部分商品库存不足，请调整数量或移除后再结算。
            </p>
            <p class="sum-tip">满 ¥{{ FREE_SHIPPING_THRESHOLD }} 包邮，未满收 ¥{{ BASE_FREIGHT }} 运费。</p>
          </aside>
        </div>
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
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import SiteHeader from '../components/SiteHeader.vue'
import { isLoggedIn, refreshCartCount } from '../store/auth'
import { fetchCart, updateCartQuantity, removeCartItems, clearCart } from '../api/cart'
import { USE_REMOTE_IMAGES, looksLikeUrl, coverFallback, COVER_PLACEHOLDER } from '../config'
import { money, roundMoney } from '../utils/format'
import { BASE_FREIGHT, FREE_SHIPPING_THRESHOLD, freightFor } from '../utils/freight'

const items = ref([])
const loading = ref(true)
const error = ref('')
const toast = ref('')
const router = useRouter()
let toastTimer = null

const showToast = (msg) => {
  toast.value = msg
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (toast.value = ''), 2000)
}

const coverOf = (it) =>
  USE_REMOTE_IMAGES && looksLikeUrl(it.productImage)
    ? it.productImage
    : coverFallback(it.productId)

/** 后端没给库存时不要误判成 0；给了就按真实库存限制加号 */
const stockOf = (it) => (it.stock === null || it.stock === undefined ? Infinity : Number(it.stock))

const totalQty = computed(() => items.value.reduce((s, it) => s + Number(it.quantity), 0))
const totalPrice = computed(() =>
  roundMoney(items.value.reduce((s, it) => s + Number(it.price) * Number(it.quantity), 0))
)
const freight = computed(() => freightFor(totalPrice.value))
const payTotal = computed(() => roundMoney(totalPrice.value + freight.value))
const hasStockIssue = computed(() =>
  items.value.some((it) => Number(it.quantity) > stockOf(it))
)

async function load() {
  loading.value = true
  error.value = ''
  try {
    items.value = (await fetchCart()) || []
    refreshCartCount()
  } catch (e) {
    error.value = e.message || '购物车加载失败'
  } finally {
    loading.value = false
  }
}

async function changeQty(it, delta) {
  const next = Number(it.quantity) + delta
  if (next < 1 || next > stockOf(it)) return
  const prev = it.quantity
  it.quantity = next
  it.updating = true
  try {
    await updateCartQuantity(it.id, next)
    refreshCartCount()
  } catch (e) {
    it.quantity = prev
    showToast(e.message || '修改数量失败')
  } finally {
    it.updating = false
  }
}

async function remove(it) {
  try {
    await removeCartItems([it.id])
    items.value = items.value.filter((x) => x.id !== it.id)
    refreshCartCount()
    showToast('已删除')
  } catch (e) {
    showToast(e.message || '删除失败')
  }
}

async function clearAll() {
  try {
    await clearCart()
    items.value = []
    refreshCartCount()
    showToast('购物车已清空')
  } catch (e) {
    showToast(e.message || '清空失败')
  }
}

const checkout = () => {
  if (hasStockIssue.value) {
    showToast('请先处理库存不足的商品')
    return
  }
  router.push('/checkout')
}

onMounted(load)
</script>
