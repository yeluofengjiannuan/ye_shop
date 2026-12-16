<template>
  <div class="adm-login-page">
    <div class="adm-login-card">
      <div class="alg-brand">
        <b>野铺</b>
        <span>ADMIN CONSOLE</span>
      </div>
      <h1>后台登录</h1>
      <p class="alg-tip">用管理员账号登录，和商城端的登录态互不影响</p>

      <div class="field">
        <label>账号</label>
        <input v-model.trim="username" autocomplete="username" placeholder="管理员账号" @keyup.enter="submit" />
      </div>
      <div class="field">
        <label>密码</label>
        <input v-model="password" type="password" autocomplete="current-password" placeholder="密码" @keyup.enter="submit" />
      </div>

      <div v-if="error" class="err">{{ error }}</div>

      <button class="submit" :disabled="loading" @click="submit">
        {{ loading ? '登录中…' : '登录' }}
      </button>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { adminLogin } from '../store/adminAuth'
import { safeRedirect } from '../utils/redirect'

const route = useRoute()
const router = useRouter()
const username = ref('')
const password = ref('')
const loading = ref(false)
const error = ref('')

async function submit() {
  if (loading.value) return
  error.value = ''
  if (!username.value || !password.value) {
    error.value = '账号和密码都要填'
    return
  }
  loading.value = true
  try {
    await adminLogin(username.value, password.value)
    const target = safeRedirect(route.query.redirect, '/admin')
    router.replace(target === '/admin' || target.startsWith('/admin/') ? target : '/admin')
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}
</script>
