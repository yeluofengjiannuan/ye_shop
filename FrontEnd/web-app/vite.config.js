import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

/**
 * 开发 / preview 时把 /api、/images 反代到本地后端。
 * 换后端地址只需设 .env 的 VITE_API_TARGET，不用改这个文件。
 */
function createProxy(target) {
  return {
    '/api': {
      target,
      changeOrigin: true
    },
    // 商品图是后端静态资源：/images/product/*.jpg
    '/images': {
      target,
      changeOrigin: true
    }
  }
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const target = env.VITE_API_TARGET || 'http://127.0.0.1:8080'

  return {
    plugins: [vue()],
    server: {
      port: 5173,
      host: '127.0.0.1',
      proxy: createProxy(target)
    },
    preview: {
      port: 4173,
      host: '127.0.0.1',
      proxy: createProxy(target)
    }
  }
})
