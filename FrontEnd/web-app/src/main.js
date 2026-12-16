import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import { clearUserSession } from './store/auth'
import { clearAdminSession } from './store/adminAuth'
import './styles/styles.css'
import './styles/admin.css'

/**
 * 请求层发现 401 后会广播 ye:unauthorized：
 *   - 后台请求 -> 回后台登录页
 *   - 商城请求 -> 只有当前页面本来就需要登录时才跳登录页
 *     （首页刷新购物车角标失败这种后台请求，静默清掉登录态即可）
 */
window.addEventListener('ye:unauthorized', (event) => {
  const scope = event.detail?.scope
  const current = router.currentRoute.value

  if (scope === 'admin') {
    clearAdminSession()
    if (current.path !== '/admin/login') {
      router.replace({ path: '/admin/login', query: { redirect: current.fullPath } })
    }
    return
  }

  clearUserSession()
  if (current.meta.requiresAuth && current.path !== '/login') {
    router.replace({ path: '/login', query: { redirect: current.fullPath } })
  }
})

createApp(App).use(router).mount('#app')
