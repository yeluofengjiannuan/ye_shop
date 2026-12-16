<template>
  <div>
    <SiteHeader />

    <div class="crumb">
      <div class="wrap">
        <router-link to="/">首页</router-link>
        <svg><use href="#i-arrow-sm" /></svg>
        <span>个人中心</span>
      </div>
    </div>

    <main class="wrap">
      <div v-if="!isLoggedIn" class="state" style="padding: 80px 0">
        登录后才能进入个人中心
        <router-link class="retry" :to="{ path: '/login', query: { redirect: '/account' } }">去登录</router-link>
      </div>

      <div v-else class="account">
        <!-- ============ 左侧 ============ -->
        <aside class="acc-side">
          <div class="acc-me">
            <div class="acc-avatar">{{ initial }}</div>
            <div class="acc-name">{{ profile.nickname || auth.user?.nickname || '用户' }}</div>
            <div class="acc-phone">{{ profile.phone || auth.user?.phone }}</div>
            <div v-if="auth.user?.level" class="acc-level">{{ levelText(auth.user.level) }}</div>
          </div>
          <div class="acc-nav">
            <div
              v-for="t in tabs"
              :key="t.key"
              class="acc-item"
              :class="{ on: tab === t.key }"
              @click="tab = t.key"
            >{{ t.label }}</div>
            <router-link class="acc-item" to="/orders">我的订单</router-link>
            <router-link class="acc-item" to="/coupons">我的优惠券</router-link>
            <div class="acc-item quit" @click="onLogout">退出登录</div>
          </div>
        </aside>

        <!-- ============ 右侧 ============ -->
        <section class="acc-main">
          <div v-if="loading" class="cart-skeleton">
            <div class="sk" style="height: 260px"></div>
          </div>

          <div v-else-if="error" class="state">{{ error }}<span class="retry" @click="loadAll">重试</span></div>

          <!-- 资料 -->
          <template v-else-if="tab === 'profile'">
            <div class="co-card">
              <div class="co-head"><h3>个人资料</h3><span class="co-sub">用户 ID {{ profile.id }}</span></div>
              <div class="pf-form">
                <div class="field">
                  <label>昵称</label>
                  <input v-model.trim="form.nickname" placeholder="昵称" />
                </div>
                <div class="field">
                  <label>手机号</label>
                  <input v-model.trim="form.phone" placeholder="11 位手机号" />
                </div>
                <div class="field">
                  <label>头像</label>
                  <input v-model.trim="form.avatar" placeholder="头像地址（可留空）" />
                </div>
                <div class="pf-actions">
                  <span v-if="saveMsg" class="form-err" :class="{ ok: saveOk }">{{ saveMsg }}</span>
                  <button class="btn cart" :disabled="saving" @click="saveProfile">
                    {{ saving ? '保存中…' : '保存资料' }}
                  </button>
                </div>
              </div>
            </div>
          </template>

          <!-- 收藏 -->
          <template v-else-if="tab === 'collect'">
            <div class="co-card">
              <div class="co-head">
                <h3>我的收藏</h3>
                <span class="co-sub">
                  {{ collectionsEnd ? `共 ${collections.length} 件` : `已加载 ${collections.length} 件` }}
                </span>
              </div>

              <div v-if="!collections.length" class="state" style="padding: 40px 0">
                还没有收藏的商品
                <router-link class="retry" to="/">去逛逛</router-link>
              </div>

              <div v-else class="fav-grid">
                <div v-for="p in collections" :key="p.id" class="fav">
                  <router-link class="fav-cover" :to="`/product/${p.id}`">
                    <img :src="coverOf(p)" alt="" />
                  </router-link>
                  <router-link class="fav-name" :to="`/product/${p.id}`">{{ p.name }}</router-link>
                  <div class="fav-bot">
                    <span class="fav-price"><i>¥</i>{{ money(p.price) }}</span>
                    <span class="fav-del" @click="uncollect(p)">取消收藏</span>
                  </div>
                </div>
              </div>

              <div v-if="!collectionsEnd" class="fav-more">
                <button class="btn ghost-btn" :disabled="collectionsLoadingMore" @click="loadMoreCollections">
                  {{ collectionsLoadingMore ? '加载中…' : '加载更多' }}
                </button>
                <span v-if="collectionsMoreError" class="form-err">{{ collectionsMoreError }}</span>
              </div>
            </div>
          </template>

          <!-- 地址 -->
          <template v-else>
            <div class="co-card">
              <div class="co-head">
                <h3>收货地址</h3>
                <span class="co-link" @click="showAddrForm ? cancelAddrForm() : (showAddrForm = true, editingId = null)">
                  {{ showAddrForm ? '收起' : '＋ 新增地址' }}
                </span>
              </div>

              <div v-if="!addresses.length" class="state" style="padding: 30px 0">还没有收货地址</div>
              <div v-else class="addr-list">
                <div v-for="a in addresses" :key="a.id" class="addr-item">
                  <div class="addr-body">
                    <div class="addr-line1">
                      <b>{{ a.receiver }}</b>
                      <span>{{ a.phone }}</span>
                      <em v-if="a.isDefault">默认</em>
                    </div>
                    <div class="addr-line2">{{ a.province }} {{ a.city }} {{ a.district }} {{ a.detailAddress }}</div>
                  </div>
                  <span class="addr-op" @click="editAddr(a)">编辑</span>
                  <span class="addr-op danger" @click="removeAddr(a)">删除</span>
                </div>
              </div>

              <div v-if="showAddrForm" class="addr-form">
                <div class="addr-form-title">{{ editingId ? '编辑地址' : '新增地址' }}</div>
                <div class="row2">
                  <input v-model.trim="addrForm.receiver" placeholder="收件人" />
                  <input v-model.trim="addrForm.phone" placeholder="手机号（1[3-9] 开头 11 位）" />
                </div>
                <RegionPicker
                  v-model:province="addrForm.province"
                  v-model:city="addrForm.city"
                  v-model:district="addrForm.district"
                />
                <input v-model.trim="addrForm.detailAddress" placeholder="详细地址" />
                <label class="addr-default">
                  <input v-model="addrForm.isDefault" type="checkbox" />
                  <span>设为默认地址</span>
                </label>
                <div class="row-actions">
                  <span v-if="addrErr" class="form-err">{{ addrErr }}</span>
                  <button class="btn ghost-btn" style="height: 40px" @click="cancelAddrForm">取消</button>
                  <button class="btn cart" :disabled="addrSaving" @click="saveAddr">
                    {{ addrSaving ? '保存中…' : '保存地址' }}
                  </button>
                </div>
              </div>
            </div>
          </template>
        </section>
      </div>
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
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SiteHeader from '../components/SiteHeader.vue'
import RegionPicker from '../components/RegionPicker.vue'
import { auth, isLoggedIn, logout, updateCachedUser } from '../store/auth'
import { resetUnread } from '../store/chat'
import { fetchUserDetail, updateUserDetail, fetchCollections, removeCollections } from '../api/user'
import { fetchAddresses, addAddress, updateAddress, removeAddress } from '../api/address'
import { USE_REMOTE_IMAGES, looksLikeUrl, coverFallback } from '../config'
import { money } from '../utils/format'
import { isPhone } from '../utils/validation'

const router = useRouter()
const route = useRoute()

const COLLECTION_PAGE_SIZE = 20
const USER_LEVELS = { 1: '新人', 2: '普通用户', 3: '会员' }

const tabs = [
  { key: 'profile', label: '个人资料' },
  { key: 'collect', label: '我的收藏' },
  { key: 'address', label: '收货地址' }
]
const resolveTab = (value) =>
  tabs.some((t) => t.key === value) ? String(value) : 'profile'

// 支持 /account?tab=collect 直接落到某个 tab
const tab = ref(resolveTab(route.query.tab))

const profile = ref({})
const form = reactive({ nickname: '', phone: '', avatar: '' })
const collections = ref([])
const collectionsCursor = ref(null)
const collectionsEnd = ref(true)
const collectionsLoadingMore = ref(false)
const collectionsMoreError = ref('')
const addresses = ref([])

const loading = ref(true)
const error = ref('')
const saving = ref(false)
const saveMsg = ref('')
const saveOk = ref(false)
const addrSaving = ref(false)
const addrErr = ref('')
// 深链：/account?tab=address&new=1 直接展开新增地址表单
const showAddrForm = ref(route.query.new === '1')
const toast = ref('')
let toastTimer = null

const addrForm = reactive({
  receiver: '',
  phone: '',
  province: '',
  city: '',
  district: '',
  detailAddress: '',
  isDefault: false
})

const editingId = ref(null)

/** 头像先用昵称首字，避免默认头像地址 404 时留一个白圈 */
const initial = computed(() => {
  const n = profile.value.nickname || auth.user?.nickname || '野'
  return String(n).trim().slice(0, 1).toUpperCase()
})

const levelText = (level) => USER_LEVELS[Number(level)] || '普通用户'

const coverOf = (p) =>
  USE_REMOTE_IMAGES && looksLikeUrl(p.image) ? p.image : coverFallback(p.categoryId)

const showToast = (msg) => {
  toast.value = msg
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (toast.value = ''), 2200)
}

async function loadAll() {
  loading.value = true
  error.value = ''
  try {
    const [detail, favPage, addrs] = await Promise.all([
      fetchUserDetail(),
      fetchCollections({ querySize: COLLECTION_PAGE_SIZE }),
      fetchAddresses()
    ])
    profile.value = detail || {}
    Object.assign(form, {
      nickname: detail?.nickname || '',
      phone: detail?.phone || '',
      avatar: detail?.avatar || ''
    })
    collections.value = favPage.list || []
    collectionsCursor.value = favPage.cursor
    collectionsEnd.value = favPage.isEnd || !favPage.cursor
    collectionsMoreError.value = ''
    addresses.value = addrs || []
  } catch (e) {
    error.value = e.message || '加载失败'
  } finally {
    loading.value = false
  }
}

async function loadMoreCollections() {
  if (collectionsEnd.value || collectionsLoadingMore.value) return
  const cursor = collectionsCursor.value
  if (!cursor?.sortId) {
    collectionsEnd.value = true
    return
  }

  collectionsLoadingMore.value = true
  collectionsMoreError.value = ''
  try {
    const page = await fetchCollections({
      querySize: COLLECTION_PAGE_SIZE,
      sortValue: cursor.sortValue,
      sortId: cursor.sortId
    })
    const existing = new Set(collections.value.map((p) => p.id))
    collections.value = [...collections.value, ...page.list.filter((p) => !existing.has(p.id))]
    collectionsCursor.value = page.cursor
    collectionsEnd.value = page.isEnd || !page.cursor
  } catch (e) {
    collectionsMoreError.value = e.message || '加载更多失败'
  } finally {
    collectionsLoadingMore.value = false
  }
}

async function saveProfile() {
  saveMsg.value = ''
  saveOk.value = false
  if (!form.nickname || !form.phone) {
    saveMsg.value = '昵称和手机号都要填'
    return
  }
  if (!isPhone(form.phone)) {
    saveMsg.value = '请输入正确的 11 位手机号'
    return
  }
  saving.value = true
  try {
    await updateUserDetail({ nickname: form.nickname, phone: form.phone, avatar: form.avatar })
    profile.value = { ...profile.value, ...form }
    updateCachedUser({ nickname: form.nickname, phone: form.phone, avatar: form.avatar })
    saveOk.value = true
    saveMsg.value = '已保存'
  } catch (e) {
    saveMsg.value = e.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function uncollect(p) {
  try {
    await removeCollections([p.id])
    collections.value = collections.value.filter((x) => x.id !== p.id)
    showToast('已取消收藏')
  } catch (e) {
    showToast(e.message || '操作失败')
  }
}

/** 编辑：把这条地址回填进表单，保存时走 update */
function editAddr(a) {
  editingId.value = a.id
  Object.assign(addrForm, {
    receiver: a.receiver,
    phone: a.phone,
    province: a.province,
    city: a.city,
    district: a.district,
    detailAddress: a.detailAddress,
    isDefault: !!a.isDefault
  })
  showAddrForm.value = true
  addrErr.value = ''
}

function cancelAddrForm() {
  showAddrForm.value = false
  editingId.value = null
  addrErr.value = ''
  Object.assign(addrForm, {
    receiver: '',
    phone: '',
    province: '',
    city: '',
    district: '',
    detailAddress: '',
    isDefault: false
  })
}

async function saveAddr() {
  addrErr.value = ''
  const f = addrForm
  if (!f.receiver || !f.phone || !f.province || !f.city || !f.district || !f.detailAddress) {
    addrErr.value = '地址信息要填完整'
    return
  }
  if (!isPhone(f.phone)) {
    addrErr.value = '请输入正确的 11 位手机号'
    return
  }
  const wasEdit = !!editingId.value
  addrSaving.value = true
  try {
    const payload = {
      receiver: f.receiver,
      phone: f.phone,
      province: f.province,
      city: f.city,
      district: f.district,
      detailAddress: f.detailAddress,
      // 注意：CommonDefault 枚举按 Boolean 收发，必须传 true/false，
      // 传 "YES"/"NO" 会 Jackson 反序列化失败 -> 9001
      isDefault: !!f.isDefault
    }
    if (wasEdit) await updateAddress({ id: editingId.value, ...payload })
    else await addAddress(payload)

    addresses.value = (await fetchAddresses()) || []
    cancelAddrForm()
    showToast(wasEdit ? '地址已更新' : '地址已保存')
  } catch (e) {
    addrErr.value = e.message || '保存失败'
  } finally {
    addrSaving.value = false
  }
}

async function removeAddr(a) {
  try {
    await removeAddress(a.id)
    addresses.value = addresses.value.filter((x) => x.id !== a.id)
    showToast('地址已删除')
  } catch (e) {
    showToast(e.message || '删除失败')
  }
}

const onLogout = () => {
  logout()
  resetUnread()
  router.push('/')
}

// 头部「收藏夹」等入口会改 query，同一页面内切换时 tab 也要跟着变
watch(
  () => route.query.tab,
  (value) => {
    tab.value = resolveTab(value)
  }
)
watch(
  () => route.query.new,
  (value) => {
    if (value === '1') {
      tab.value = 'address'
      showAddrForm.value = true
      editingId.value = null
    }
  }
)

onMounted(loadAll)
</script>

<style scoped>
.acc-level {
  display: inline-block;
  margin-top: 8px;
  padding: 2px 9px;
  border-radius: 10px;
  background: #FBEBDD;
  color: #A83E1B;
  font-size: 11px;
}

.fav-more {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding-top: 20px;
}
</style>
