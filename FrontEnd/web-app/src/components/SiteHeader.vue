<template>
  <div>
    <!-- 顶部工具条 -->
    <div class="util">
      <div class="wrap">
        <div class="loc">
          <svg><use href="#i-pin" /></svg>
          <span>杭州 · 西湖区，现货 48 小时发出</span>
        </div>
        <div class="links">
          <router-link to="/orders">我的订单</router-link><i>|</i>
          <router-link :to="{ path: '/account', query: { tab: 'collect' } }">收藏夹</router-link><i>|</i>
          <router-link to="/coupons">优惠券</router-link><i>|</i>
          <router-link class="chat-link" to="/chat">
            客服中心
            <b v-if="chatBadge.unread" class="unread-badge">{{ badgeText }}</b>
          </router-link>
        </div>
      </div>
    </div>

    <!-- 头部 -->
    <header class="hdr">
      <div class="wrap">
        <router-link class="logo" to="/">
          <b>野铺</b>
          <span>YE SHOP · 好物慢递</span>
        </router-link>

        <div class="srch">
          <svg><use href="#i-search" /></svg>
          <input
            v-model="keyword"
            :placeholder="placeholderText"
            @keyup.enter="submit"
          />
          <span class="go" @click="submit">搜索</span>
        </div>

        <div class="hd-actions">
          <router-link class="coupon-entry" to="/coupons?tab=activity">
            <svg><use href="#i-crown" /></svg>
            领券中心
          </router-link>

          <template v-if="isLoggedIn">
            <router-link class="ghost user-name" to="/account">
              你好，{{ auth.user?.nickname || '已登录' }}
            </router-link>
            <span class="ghost" @click="onLogout">退出</span>
          </template>
          <router-link v-else class="ghost" to="/login">登录 / 注册</router-link>

          <router-link class="cartbtn" to="/cart">
            <svg><use href="#i-cart" /></svg>
            <span class="cb-txt">购物车</span>
            <b v-if="auth.cartCount">{{ auth.cartCount }}</b>
          </router-link>
        </div>
      </div>
    </header>

    <!-- 频道导航（首页才显示） -->
    <nav v-if="nav" class="nav">
      <div class="wrap">
        <div class="allcat" @click="$router.push('/category')">
          <svg><use href="#i-menu" /></svg>
          全部商品分类
        </div>
        <ul>
          <li class="on" @click="$router.push('/')">首页</li>
          <li
            v-for="c in categories.slice(0, 7)"
            :key="c.id"
            @click="$router.push(`/category/${c.id}`)"
          >{{ c.name }}</li>
          <li @click="$router.push('/account')">会员中心</li>
        </ul>
        <div class="badge-day">周三会员日 · 双倍积分</div>
      </div>
    </nav>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { auth, isLoggedIn, logout, refreshCartCount } from '../store/auth'
import { chatBadge, refreshUnread, resetUnread } from '../store/chat'
import { fetchHotKeywords } from '../api/home'

const props = defineProps({
  initialKeyword: { type: String, default: '' },
  placeholder: { type: String, default: '搜索商品' },
  nav: { type: Boolean, default: false },
  categories: { type: Array, default: () => [] }
})

const router = useRouter()
const keyword = ref(props.initialKeyword)
const hotKeywords = ref([])
let unreadTimer = null

const placeholderText = computed(() => {
  return hotKeywords.value.length ? hotKeywords.value.join(' / ') : props.placeholder
})

const badgeText = computed(() => (chatBadge.unread > 99 ? '99+' : String(chatBadge.unread)))

// 搜索结果页在 query 变化时组件会被复用，搜索框内容要跟着变
watch(
  () => props.initialKeyword,
  (value) => {
    keyword.value = value
  }
)

const submit = () => {
  const kw = keyword.value.trim()
  if (!kw) return
  router.push({ path: '/search', query: { keyword: kw } })
}

const onLogout = () => {
  logout()
  resetUnread()
  router.push('/')
}

onMounted(() => {
  refreshCartCount()
  refreshUnread()
  fetchHotKeywords()
    .then((list) => {
      hotKeywords.value = list
    })
    .catch(() => {
      hotKeywords.value = []
    })

  // 头部始终在页面里，用它做全局未读轮询；聊天页内会即时更新这个 store
  unreadTimer = setInterval(() => {
    if (!document.hidden) refreshUnread()
  }, 30000)
})

onUnmounted(() => {
  clearInterval(unreadTimer)
})
</script>

<style scoped>
.chat-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.unread-badge {
  display: inline-grid;
  place-items: center;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 8px;
  background: var(--accent);
  color: #fff;
  font-size: 10px;
  font-weight: 600;
  line-height: 1;
}
</style>
