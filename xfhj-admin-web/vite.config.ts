import { fileURLToPath, URL } from 'node:url'
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  // 单体模式默认指向 xfhj-boot 9999，微服务模式指向网关 9000
  const target = env.VITE_PROXY_TARGET || 'http://127.0.0.1:9999'

  // demo 构建：base 走子路径（两站同 URL），产物落 dist-demo，不与 dist 混用
  const isDemo = env.VITE_DEMO === 'true'

  return {
    // demo 走绝对前缀 /xfhj/demo/admin/（对齐 GitHub Pages 子路径，CF 由 _redirects 抹平）
    base: isDemo ? env.VITE_BASE || '/' : '/',
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('src', import.meta.url))
      }
    },
    server: {
      port: 3008,
      host: true,
      proxy: {
        '/api': {
          target,
          changeOrigin: true,
          rewrite: (path) => path.replace(/^\/api/, '')
        }
      }
    },
    build: {
      // demo 产物落 dist-demo，不覆盖常规 dist；两页入口保持后台 + 软电话
      outDir: isDemo ? 'dist-demo' : 'dist',
      rollupOptions: {
        input: {
          main: fileURLToPath(new URL('index.html', import.meta.url)),
          softphone: fileURLToPath(new URL('softphone.html', import.meta.url))
        }
      }
    }
  }
})
