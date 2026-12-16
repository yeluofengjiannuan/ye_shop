<template>
  <div>
    <SiteHeader />

    <main class="wrap login-wrap">
      <div class="login-card">
        <div class="brand-blk">
          <b>野铺</b>
          <span>YE SHOP · 好物慢递</span>
        </div>

        <div class="auth-tabs">
          <button
            type="button"
            class="auth-tab"
            :class="{ on: mode === 'login' }"
            @click="switchMode('login')"
          >登录</button>
          <button
            type="button"
            class="auth-tab"
            :class="{ on: mode === 'register' }"
            @click="switchMode('register')"
          >注册</button>
        </div>

        <h1>{{ mode === 'login' ? '登录' : '注册' }}</h1>
        <p class="tip">
          {{ mode === 'login' ? '登录后可以加购物车、领券、查看订单' : '注册后即可购物、领券和联系客服' }}
        </p>

        <div class="field">
          <label>用户名</label>
          <input
            v-model.trim="username"
            autocomplete="username"
            placeholder="请输入用户名"
            @keyup.enter="submit"
          />
        </div>
        <div class="field">
          <label>密码</label>
          <input
            v-model="password"
            type="password"
            :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
            :placeholder="mode === 'login' ? '请输入密码' : '至少 6 位'"
            @keyup.enter="submit"
          />
        </div>
        <template v-if="mode === 'register'">
          <div class="field">
            <label>手机号</label>
            <input
              v-model.trim="phone"
              inputmode="numeric"
              autocomplete="tel"
              placeholder="11 位手机号"
              @keyup.enter="submit"
            />
          </div>
          <div class="field">
            <label>确认密码</label>
            <input
              v-model="confirmPassword"
              type="password"
              autocomplete="new-password"
              placeholder="再输入一次密码"
              @keyup.enter="submit"
            />
          </div>
        </template>

        <div v-if="error" class="err">{{ error }}</div>

        <button class="submit" :disabled="loading" @click="submit">
          {{ loading ? (mode === 'login' ? '登录中…' : '注册中…') : (mode === 'login' ? '登录' : '注册并登录') }}
        </button>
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
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SiteHeader from '../components/SiteHeader.vue'
import { login } from '../store/auth'
import { registerAccount } from '../api/user'
import { isPhone } from '../utils/validation'
import { safeRedirect } from '../utils/redirect'

const route = useRoute()
const router = useRouter()

const mode = ref(route.query.mode === 'register' ? 'register' : 'login')
const username = ref('')
const password = ref('')
const phone = ref('')
const confirmPassword = ref('')
const loading = ref(false)
const error = ref('')

function switchMode(next) {
  if (loading.value || mode.value === next) return
  mode.value = next
  error.value = ''
}

async function submit() {
  if (loading.value) return
  error.value = ''

  if (!username.value || !password.value) {
    error.value = '用户名和密码都要填'
    return
  }
  if (mode.value === 'register') {
    if (!isPhone(phone.value)) {
      error.value = '请输入正确的 11 位手机号'
      return
    }
    if (password.value.length < 6) {
      error.value = '密码至少 6 位'
      return
    }
    if (password.value !== confirmPassword.value) {
      error.value = '两次输入的密码不一致'
      return
    }
  }

  loading.value = true
  let registered = false
  try {
    if (mode.value === 'register') {
      await registerAccount(username.value, password.value, phone.value)
      registered = true
    }
    await login(username.value, password.value)
    router.replace(safeRedirect(route.query.redirect))
  } catch (e) {
    if (registered) {
      // 注册已成功，自动登录失败时不要让用户重复注册
      mode.value = 'login'
      error.value = `注册成功，请手动登录：${e.message || '登录失败'}`
    } else {
      error.value = e.message || (mode.value === 'register' ? '注册失败' : '登录失败')
    }
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.auth-tabs {
  display: flex;
  gap: 22px;
  margin-bottom: 18px;
  border-bottom: 1px solid var(--line-2);
}

.auth-tab {
  position: relative;
  padding: 0 0 10px;
  border: 0;
  background: transparent;
  color: var(--muted);
  font-family: inherit;
  font-size: 14px;
  cursor: pointer;
}

.auth-tab.on {
  color: var(--ink);
  font-weight: 600;
}

.auth-tab.on::after {
  content: "";
  position: absolute;
  left: 0;
  right: 0;
  bottom: -1px;
  height: 2px;
  background: var(--accent);
}
</style>
