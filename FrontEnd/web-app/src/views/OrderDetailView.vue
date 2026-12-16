<template>
  <div>
    <SiteHeader />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <router-link to="/orders">我的订单</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>订单详情</span>
      </div>
    </div>

    <main class="wrap">
      <div v-if="loading" class="cart-skeleton" style="margin-top: 24px">
        <div class="sk" style="height: 200px"></div>
      </div>

      <div v-else-if="error" class="state" style="padding: 70px 0">
        {{ error }}<span class="retry" @click="load">重试</span>
      </div>

      <template v-else-if="order">
        <div class="od-head">
          <div>
            <h2>订单 {{ order.orderNo }}</h2>
            <p class="od-sub">下单时间 {{ formatDateTime(order.createTime) }}</p>
            <p class="od-sub" v-if="order.payTime">支付时间 {{ formatDateTime(order.payTime) }}</p>
            <p class="od-sub" v-if="order.deliverTime">发货时间 {{ formatDateTime(order.deliverTime) }}</p>
            <p class="od-sub" v-if="order.receiveTime">收货时间 {{ formatDateTime(order.receiveTime) }}</p>
            <p class="od-sub" v-if="order.cancelTime">取消时间 {{ formatDateTime(order.cancelTime) }}</p>
          </div>
          <span class="or-status" :class="statusOf(order.status).tone">{{ statusOf(order.status).label }}</span>
        </div>
        <p v-if="order.cancelReason" class="od-sub">取消原因：{{ order.cancelReason }}</p>

        <div class="od-grid">
          <div>
            <section class="co-card">
              <div class="co-head"><h3>收货信息</h3></div>
              <div v-if="order.address" class="od-addr">
                <b>{{ order.address.receiver }}</b>
                <span>{{ order.address.phone }}</span>
                <p>{{ order.address.province }} {{ order.address.city }} {{ order.address.district }} {{ order.address.detailAddress }}</p>
              </div>
            </section>

            <section class="co-card" style="margin-top: 16px">
              <div class="co-head"><h3>商品</h3><span class="co-sub">{{ order.orderItems?.length || 0 }} 种</span></div>
              <div v-for="(it, i) in order.orderItems" :key="i" class="co-item">
                <div class="ci-cover"><img :src="coverOf(it)" alt="" /></div>
                <div class="ci-main">
                  <div class="ci-name">{{ it.productName }}</div>
                  <div class="ci-spec">{{ it.specText || '默认规格' }}</div>
                </div>
                <div class="ci-price">¥{{ money(it.price) }} × {{ it.quantity }}</div>
                <div class="ci-sub" v-if="Number(it.discountAmount) > 0">
                  <span style="color: var(--accent); margin-right: 8px">优惠 -¥{{ money(it.discountAmount) }}</span>
                  <span>实付 ¥{{ money(it.payAmount) }}</span>
                </div>
                <div class="ci-sub" v-else>¥{{ money(Number(it.price) * Number(it.quantity)) }}</div>
              </div>
            </section>

            <section class="co-card" style="margin-top: 16px" v-if="order.remark">
              <div class="co-head"><h3>备注</h3></div>
              <p class="od-remark">{{ order.remark }}</p>
            </section>
          </div>

          <aside class="cart-sum">
            <h4>订单金额</h4>
            <div class="sum-row"><span>商品金额</span><b>¥{{ money(order.totalGoodsAmount) }}</b></div>
            <div class="sum-row"><span>运费</span><b>{{ Number(order.freight) === 0 ? '包邮' : '¥' + money(order.freight) }}</b></div>
            <div class="sum-row" v-if="Number(order.couponDiscountAmount) > 0">
              <span>优惠券</span><b class="minus">-¥{{ money(order.couponDiscountAmount) }}</b>
            </div>
            <div class="sum-row" v-if="order.payType && order.payType !== 'unpaid'">
              <span>支付方式</span><b>{{ payText(order.payType) }}</b>
            </div>
            <div class="sum-total">
              <span>应付</span>
              <b><i>¥</i>{{ money(order.totalAmount) }}</b>
            </div>

            <button
              v-if="order.status === 'pendingPayment'"
              class="btn buy"
              :disabled="paying"
              @click="pay"
            >{{ paying ? '预下单中…' : '去支付' }}</button>

            <button
              v-if="order.status === 'pendingPayment'"
              class="btn ghost-btn"
              style="width: 100%; margin-top: 10px"
              :disabled="cancelling"
              @click="cancel"
            >{{ cancelling ? '取消中…' : '取消订单' }}</button>

            <button
              v-if="order.status === 'pendingReceipt'"
              class="btn buy"
              :disabled="confirming"
              @click="confirmReceipt"
            >{{ confirming ? '确认中…' : '确认收货' }}</button>

            <p class="sum-tip" v-if="order.status === 'pendingPayment'">
              当前为联调支付：提交后订单会直接标记为已支付；正式环境应由微信支付回调更新状态。
            </p>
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
import { onMounted, ref } from 'vue'
import SiteHeader from '../components/SiteHeader.vue'
import { fetchOrderDetail, cancelOrder, statusOf, payText, paySuccess, confirmReceipt as confirmReceiptApi } from '../api/order'
import { wxPay } from '../api/pay'
import { USE_REMOTE_IMAGES, looksLikeUrl, coverFallback } from '../config'
import { formatDateTime, money } from '../utils/format'

const props = defineProps({ orderNo: { type: String, required: true } })

const order = ref(null)
const loading = ref(true)
const error = ref('')
const cancelling = ref(false)
const toast = ref('')
let toastTimer = null

const showToast = (msg) => {
  toast.value = msg
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (toast.value = ''), 2500)
}

const coverOf = (it) =>
  USE_REMOTE_IMAGES && looksLikeUrl(it.productImage) ? it.productImage : coverFallback(it.productId)

async function load() {
  loading.value = true
  error.value = ''
  try {
    order.value = await fetchOrderDetail(props.orderNo)
  } catch (e) {
    error.value = e.message || '订单加载失败'
  } finally {
    loading.value = false
  }
}

const paying = ref(false)
const confirming = ref(false)

/**
 * 支付
 * 1) 先调 /api/pay/wxpay 预下单（后端目前是桩，只打日志）
 * 2) 再调 /api/order/pay/success 回写支付成功，把订单从「待支付」推到「待发货」
 *
 * [BACKEND-TODO] 需要后端：真实微信支付预下单/回调；当前降级：第 2 步由前端调用
 */
async function pay() {
  paying.value = true
  try {
    await wxPay(props.orderNo)
    await paySuccess(props.orderNo)
    await load()
    showToast('支付成功')
  } catch (e) {
    showToast(e.message || '支付失败')
  } finally {
    paying.value = false
  }
}

async function cancel() {
  cancelling.value = true
  try {
    await cancelOrder(props.orderNo, '用户取消')
    await load()
    showToast('订单已取消')
  } catch (e) {
    showToast(e.message || '取消失败')
  } finally {
    cancelling.value = false
  }
}

async function confirmReceipt() {
  confirming.value = true
  try {
    await confirmReceiptApi(props.orderNo)
    await load()
    showToast('已确认收货')
  } catch (e) {
    showToast(e.message || '确认收货失败')
  } finally {
    confirming.value = false
  }
}

onMounted(load)
</script>
