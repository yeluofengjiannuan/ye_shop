<template>
  <div>
    <SiteHeader />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <router-link to="/cart">购物车</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>确认订单</span>
      </div>
    </div>

    <main class="wrap">
      <div v-if="!isLoggedIn" class="state" style="padding: 80px 0">
        请先登录
        <router-link class="retry" :to="{ path: '/login', query: { redirect: '/checkout' } }">去登录</router-link>
      </div>

      <template v-else>
        <h2 class="page-title">确认订单</h2>

        <div v-if="loading" class="cart-skeleton">
          <div class="sk" style="height: 120px; margin-bottom: 16px"></div>
          <div class="sk" style="height: 220px"></div>
        </div>

        <div v-else-if="error" class="state">
          {{ error }}<span class="retry" @click="load">重试</span>
        </div>

        <div v-else-if="!items.length" class="state" style="padding: 70px 0">
          购物车是空的，先去挑点东西
          <router-link class="retry" to="/">去逛逛</router-link>
        </div>

        <div v-else class="checkout">
          <div class="co-main">
            <!-- 收货地址 -->
            <section class="co-card">
              <div class="co-head">
                <h3>收货地址</h3>
                <span class="co-link" @click="showAddrForm = !showAddrForm">
                  {{ showAddrForm ? '收起' : '＋ 新增地址' }}
                </span>
              </div>

              <div v-if="addresses.length" class="addr-list">
                <label
                  v-for="a in addresses"
                  :key="a.id"
                  class="addr"
                  :class="{ on: addressId === a.id }"
                >
                  <input v-model="addressId" type="radio" :value="a.id" />
                  <div class="addr-body">
                    <div class="addr-line1">
                      <b>{{ a.receiver }}</b>
                      <span>{{ a.phone }}</span>
                      <em v-if="a.isDefault">默认</em>
                    </div>
                    <div class="addr-line2">{{ a.province }} {{ a.city }} {{ a.district }} {{ a.detailAddress }}</div>
                  </div>
                </label>
              </div>
              <div v-else class="state" style="padding: 18px 0">还没有收货地址，先新增一个</div>

              <!-- 新增地址 -->
              <div v-if="showAddrForm" class="addr-form">
                <div class="row2">
                  <input v-model.trim="form.receiver" placeholder="收件人" />
                  <input v-model.trim="form.phone" placeholder="手机号（1[3-9] 开头 11 位）" />
                </div>
                <RegionPicker
                  v-model:province="form.province"
                  v-model:city="form.city"
                  v-model:district="form.district"
                />
                <input v-model.trim="form.detailAddress" placeholder="详细地址" />
                <div class="row-actions">
                  <span v-if="formError" class="form-err">{{ formError }}</span>
                  <button class="btn cart" :disabled="saving" @click="saveAddress">
                    {{ saving ? '保存中…' : '保存地址' }}
                  </button>
                </div>
              </div>
            </section>

            <!-- 商品清单 -->
            <section class="co-card">
              <div class="co-head"><h3>商品清单</h3><span class="co-sub">{{ items.length }} 种 / {{ totalQty }} 件</span></div>
              <div v-for="it in items" :key="it.id" class="co-item">
                <div class="ci-cover"><img :src="coverOf(it)" alt="" /></div>
                <div class="ci-main">
                  <div class="ci-name">{{ it.productName }}</div>
                  <div class="ci-spec">{{ it.specText || '默认规格' }}</div>
                </div>
                <div class="ci-price">¥{{ money(it.price) }} × {{ it.quantity }}</div>
                <div class="ci-sub">¥{{ money(it.price * it.quantity) }}</div>
              </div>
            </section>

            <!-- 优惠券 -->
            <section class="co-card" style="margin-top: 16px">
              <div class="co-head">
                <h3>优惠券</h3>
                <router-link class="co-link" to="/coupons">去领券</router-link>
              </div>
              <div v-if="!coupons.length" class="state" style="padding: 14px 0">
                没有可用优惠券
              </div>
              <div v-else class="coupon-pick">
                <label class="cp" :class="{ on: couponUserId === null }">
                  <input v-model="couponUserId" type="radio" :value="null" />
                  <div class="cp-body"><div class="cp-name">不使用优惠券</div></div>
                </label>
                <label
                  v-for="c in coupons"
                  :key="c.couponUserId"
                  class="cp"
                  :class="{ on: couponUserId === c.couponUserId, disabled: !isSelectable(c) }"
                >
                  <input
                    v-model="couponUserId"
                    type="radio"
                    :value="c.couponUserId"
                    :disabled="!isSelectable(c)"
                  />
                  <div class="cp-face">{{ couponFace(c) }}</div>
                  <div class="cp-body">
                    <div class="cp-name">{{ c.couponName }}</div>
                    <div class="cp-meta">
                      {{ couponCond(c) }}
                      <template v-if="isSelectable(c)"> · 本单可抵 ¥{{ money(calcDiscount(c, totalPrice)) }}</template>
                      <template v-else> · {{ unselectableText(c) }}</template>
                    </div>
                  </div>
                  <span v-if="!isSelectable(c)" class="cp-tag">{{ unselectableTag(c) }}</span>
                </label>
              </div>
            </section>

            <!-- 备注 -->
            <section class="co-card">
              <div class="co-head"><h3>订单备注</h3></div>
              <input v-model="remark" class="remark" placeholder="选填，比如：工作日白天送" />
            </section>
          </div>

          <!-- 结算侧栏 -->
          <aside class="cart-sum">
            <h4>结算</h4>
            <div class="sum-row"><span>商品件数</span><b>{{ totalQty }} 件</b></div>
            <div class="sum-row"><span>商品总价</span><b>¥{{ money(totalPrice) }}</b></div>
            <div class="sum-row"><span>运费</span><b>{{ freight === 0 ? '包邮' : '¥' + money(freight) }}</b></div>
            <div class="sum-row" v-if="discount > 0">
              <span>优惠券</span><b class="minus">-¥{{ money(discount) }}</b>
            </div>
            <div class="sum-total">
              <span>应付</span>
              <b><i>¥</i>{{ money(payTotal) }}</b>
            </div>
            <button class="btn buy" :disabled="submitting || !addressId" @click="submit">
              {{ submitting ? '提交中…' : '提交订单' }}
            </button>
            <p class="sum-tip">提交后会创建订单并占用库存；金额以服务端计算为准。</p>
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
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import SiteHeader from '../components/SiteHeader.vue'
import RegionPicker from '../components/RegionPicker.vue'
import { isLoggedIn, refreshCartCount } from '../store/auth'
import { fetchCart, clearCart } from '../api/cart'
import { fetchAddresses, addAddress } from '../api/address'
import { createOrder } from '../api/order'
import {
  fetchMyCoupons,
  calcDiscount,
  couponFace,
  couponCond,
  couponScopeText,
  isCouponThresholdMet,
  isExpired
} from '../api/coupon'
import { USE_REMOTE_IMAGES, looksLikeUrl, coverFallback } from '../config'
import { money, roundMoney } from '../utils/format'
import { freightFor } from '../utils/freight'
import { isPhone } from '../utils/validation'

const router = useRouter()
const items = ref([])
const addresses = ref([])
const addressId = ref(null)
const remark = ref('')
const loading = ref(true)
const error = ref('')
const submitting = ref(false)
const saving = ref(false)
const showAddrForm = ref(false)
const formError = ref('')
const toast = ref('')
let toastTimer = null

const form = reactive({
  receiver: '',
  phone: '',
  province: '',
  city: '',
  district: '',
  detailAddress: ''
})

const coverOf = (it) =>
  USE_REMOTE_IMAGES && looksLikeUrl(it.productImage) ? it.productImage : coverFallback(it.productId)

const totalQty = computed(() => items.value.reduce((s, it) => s + Number(it.quantity), 0))
const totalPrice = computed(() =>
  roundMoney(items.value.reduce((s, it) => s + Number(it.price) * Number(it.quantity), 0))
)
// 运费规则与购物车页共用 utils/freight.js
const freight = computed(() => freightFor(totalPrice.value))

// 优惠券：myList 已直接返回 useScope/maxDiscount/usable，不再依赖 activity 模板
const coupons = ref([])
const couponUserId = ref(null)
const selectedCoupon = computed(
  () => coupons.value.find((c) => c.couponUserId === couponUserId.value) || null
)
const discount = computed(() => roundMoney(calcDiscount(selectedCoupon.value, totalPrice.value)))
const payTotal = computed(() => Math.max(0, roundMoney(totalPrice.value + freight.value - discount.value)))

/**
 * 下架券仍可下单，是否可用以后端返回的 usable 为准。
 * useScope=2/3 仍无法在前端按商品判断适用金额，保持置灰。
 */
const isSelectable = (c) =>
  c.usable !== false && Number(c.useScope) === 1 && isCouponThresholdMet(c, totalPrice.value)

function unselectableText(c) {
  if (c.usable === false) return c.unusableReason || '优惠券不可用'
  if (Number(c.useScope) !== 1) return `${couponScopeText(c.useScope)}，本单无法自动判断`
  return `未满 ¥${money(c.conditionAmount)}，本单不可用`
}

function unselectableTag(c) {
  if (c.usable === false) return '不可用'
  if (Number(c.useScope) !== 1) return '范围不符'
  return '未达门槛'
}

const showToast = (msg) => {
  toast.value = msg
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (toast.value = ''), 2500)
}

async function loadCoupons() {
  try {
    coupons.value = ((await fetchMyCoupons()) || [])
      .filter((c) => Number(c.unusedCount || 0) > 0 && !isExpired(c) && c.usable !== false)
    // 之前选中的券如果变成不可用，取消选择
    if (selectedCoupon.value && !isSelectable(selectedCoupon.value)) couponUserId.value = null
  } catch {
    coupons.value = []
  }
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [cart, addrs] = await Promise.all([fetchCart(), fetchAddresses()])
    items.value = cart || []
    addresses.value = addrs || []
    const def = addresses.value.find((a) => a.isDefault) || addresses.value[0]
    addressId.value = def ? def.id : null
    await loadCoupons()
  } catch (e) {
    error.value = e.message || '加载失败'
  } finally {
    loading.value = false
  }
}

async function saveAddress() {
  formError.value = ''
  const f = form
  if (!f.receiver || !f.phone || !f.province || !f.city || !f.district || !f.detailAddress) {
    formError.value = '地址信息要填完整'
    return
  }
  if (!isPhone(f.phone)) {
    formError.value = '请输入正确的 11 位手机号'
    return
  }
  saving.value = true
  try {
    // isDefault 是 Boolean 枚举，传 true/false（传 "YES" 会 9001）
    const created = await addAddress({ ...f, isDefault: false })
    showAddrForm.value = false
    Object.assign(form, { receiver: '', phone: '', province: '', city: '', district: '', detailAddress: '' })
    addresses.value = (await fetchAddresses()) || []
    const picked = created?.id ? addresses.value.find((a) => a.id === created.id) : null
    const last = picked || addresses.value[addresses.value.length - 1]
    if (last) addressId.value = last.id
    showToast('地址已保存')
  } catch (e) {
    formError.value = e.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function submit() {
  if (!addressId.value) {
    showToast('先选一个收货地址')
    return
  }
  submitting.value = true
  try {
    const payload = {
      addressId: addressId.value,
      couponUserId: selectedCoupon.value?.couponUserId,
      remark: remark.value || undefined,
      freight: freight.value,
      totalAmount: payTotal.value,
      orderItems: items.value.map((it) => ({
        productId: it.productId,
        specId: it.specId,
        quantity: it.quantity,
        price: it.price,
        productName: it.productName,
        productImage: it.productImage,
        specText: it.specText
      }))
    }
    const vo = await createOrder(payload)
    // [BACKEND-TODO] 最理想仍由后端在创建订单事务里清掉本单购物车；
    // 当前降级：结算页提交的是购物车全部商品，下单成功后前端调 clear 补偿。
    // 用户立即关闭页面时仍可能残留，因此后端事务清理仍是待办。

    try {
      await clearCart()
    } catch {
      /* 清购物车失败不阻塞跳转 */
    }
    await refreshCartCount()
    router.replace(`/order/${vo.orderNo}`)
  } catch (e) {
    // 6012 = 优惠券范围不符；6017 = 订单金额未达优惠券使用门槛
    const code = String(e.code)
    if (code === '6012' || code === '6017') {
      couponUserId.value = null
      showToast(e.message || (code === '6017' ? '未达到优惠券使用门槛，已取消选择' : '该券不适用于本单商品，已取消选择'))
    } else {
      showToast(e.message || '下单失败')
    }
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>
