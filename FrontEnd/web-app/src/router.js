import { createRouter, createWebHistory } from 'vue-router'
import HomeView from './views/HomeView.vue'
import { isLoggedIn } from './store/auth'
import { isAdminLoggedIn } from './store/adminAuth'

const routes = [
  { path: '/', name: 'home', component: HomeView, meta: { title: '首页' } },
  {
    path: '/product/:id',
    name: 'product',
    component: () => import('./views/DetailView.vue'),
    props: (route) => ({ id: Number(route.params.id) }),
    meta: { title: '商品详情' }
  },
  {
    path: '/category/:id?',
    name: 'category',
    component: () => import('./views/CategoryView.vue'),
    props: (route) => ({ id: Number(route.params.id) || 0 }),
    meta: { title: '商品分类' }
  },
  {
    path: '/search',
    name: 'search',
    component: () => import('./views/SearchView.vue'),
    meta: { title: '搜索' }
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('./views/LoginView.vue'),
    meta: { title: '登录' }
  },
  {
    path: '/cart',
    name: 'cart',
    component: () => import('./views/CartView.vue'),
    meta: { title: '购物车', requiresAuth: true }
  },
  {
    path: '/checkout',
    name: 'checkout',
    component: () => import('./views/CheckoutView.vue'),
    meta: { title: '确认订单', requiresAuth: true }
  },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('./views/OrdersView.vue'),
    meta: { title: '我的订单', requiresAuth: true }
  },
  {
    path: '/order/:orderNo',
    name: 'order-detail',
    component: () => import('./views/OrderDetailView.vue'),
    props: (route) => ({ orderNo: String(route.params.orderNo) }),
    meta: { title: '订单详情', requiresAuth: true }
  },
  {
    path: '/coupons',
    name: 'coupons',
    component: () => import('./views/CouponsView.vue'),
    meta: { title: '优惠券', requiresAuth: true }
  },
  {
    path: '/account',
    name: 'account',
    component: () => import('./views/AccountView.vue'),
    meta: { title: '个人中心', requiresAuth: true }
  },
  {
    path: '/chat',
    name: 'chat',
    component: () => import('./views/ChatView.vue'),
    meta: { title: '客服会话', requiresAuth: true }
  },

  /* ---------------- 后台 ---------------- */
  {
    path: '/admin/login',
    name: 'admin-login',
    component: () => import('./admin/AdminLogin.vue'),
    meta: { title: '后台登录' }
  },
  {
    path: '/admin',
    component: () => import('./admin/AdminLayout.vue'),
    meta: { requiresAdmin: true },
    children: [
      {
        path: '',
        name: 'admin-home',
        component: () => import('./admin/AdminOverview.vue'),
        meta: { title: '后台概览' }
      },
      {
        path: 'orders',
        name: 'admin-orders',
        component: () => import('./admin/AdminOrders.vue'),
        meta: { title: '后台订单' }
      },
      {
        path: 'products',
        name: 'admin-products',
        component: () => import('./admin/AdminProducts.vue'),
        meta: { title: '后台商品' }
      },
      {
        path: 'coupons',
        name: 'admin-coupons',
        component: () => import('./admin/AdminCoupons.vue'),
        meta: { title: '后台优惠券' }
      },
      {
        path: 'banners',
        name: 'admin-banners',
        component: () => import('./admin/AdminBanners.vue'),
        meta: { title: '后台轮播图' }
      }
    ]
  },

  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

// 商城端 / 后台端的页面守卫
router.beforeEach((to) => {
  if (to.meta.requiresAdmin && !isAdminLoggedIn.value) {
    return { path: '/admin/login', query: { redirect: to.fullPath } }
  }
  if (to.meta.requiresAuth && !isLoggedIn.value) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta?.title ? `${to.meta.title} · 野铺` : '野铺 · 好物慢递'
})

export default router
