import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  // 本地开发时后端地址可在 frontend/.env.development 里用 VITE_API_TARGET 修改
  const api = loadEnv(mode, process.cwd(), '').VITE_API_TARGET || 'http://localhost:8080'
  return {
  plugins: [vue()],
  build: {
    chunkSizeWarningLimit: 1500,
    reportCompressedSize: false, // 不统计压缩后体积，省内存和时间
    rollupOptions: {
      maxParallelFileOps: 2, // 降低构建时同时处理的文件数，峰值内存更低
      output: {
        // 只把 element-plus 单独分包（首屏一定会用到，且可长期缓存）。
        // Univer / tiptap 不再手动分包：手动分包会让这些大块被入口页静态引用，
        // 导致登录页就要下载 3MB+ 的表格库（实测拖慢首屏约 10 秒）；
        // 交给 Rollup 按动态 import 自然拆分，用到在线表格/文档时才下载。
        manualChunks(id) {
          if (!id.includes('node_modules')) return
          if (id.includes('element-plus') || id.includes('@element-plus')) return 'vendor-element'
        }
      }
    }
  },
  server: {
    port: 5173,
    proxy: {
      '/api': { target: api, changeOrigin: true }
    }
  }
  }
})
