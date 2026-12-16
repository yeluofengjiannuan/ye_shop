<template>
  <div class="adm">
    <aside class="adm-side">
      <div class="adm-brand">野铺 <b>后台</b></div>
      <router-link
        v-for="m in menus"
        :key="m.to"
        class="adm-item"
        :class="{ on: isActive(m) }"
        :to="m.to"
      >{{ m.label }}</router-link>

      <div class="adm-side-foot">
        <router-link class="adm-back" to="/">← 回到商城</router-link>
      </div>
    </aside>

    <div class="adm-main">
      <header class="adm-top">
        <div class="adm-title">{{ title }}</div>
        <div class="adm-user">
          <span>{{ adminAuth.user?.nickname || 'admin' }}</span>
          <span class="adm-logout" @click="logout">退出</span>
        </div>
      </header>
      <div class="adm-body">
        <router-view />
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { adminAuth, adminLogout } from '../store/adminAuth'

const route = useRoute()
const router = useRouter()

const menus = [
  { to: '/admin', label: '概览', exact: true },
  { to: '/admin/orders', label: '订单' },
  { to: '/admin/products', label: '商品' },
  { to: '/admin/coupons', label: '优惠券' },
  { to: '/admin/banners', label: '轮播图' }
]

const isActive = (m) =>
  m.exact ? route.path === m.to : route.path === m.to || route.path.startsWith(m.to + '/')

const title = computed(() => menus.find((m) => isActive(m))?.label || '后台')

const logout = () => {
  adminLogout()
  router.replace('/admin/login')
}
</script>
