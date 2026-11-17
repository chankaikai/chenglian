import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  build: {
    chunkSizeWarningLimit: 1500,
    reportCompressedSize: false, // 不统计压缩后体积，省内存和时间
    rollupOptions: {
      maxParallelFileOps: 2, // 降低构建时同时处理的文件数，峰值内存更低
      output: {
        // 只把 element-plus 单独分包（首屏一定会用到，且可长期缓存）。
        // Univer / tiptap / livekit 不再手动分包：手动分包会让这些大块被入口页静态引用，
        // 导致登录页就要下载 3MB+ 的表格库（实测拖慢首屏约 10 秒）；
        // 交给 Rollup 按动态 import 自然拆分，用到在线表格/文档/会议时才下载。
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
      '/api': { target: 'http://localhost:8080', changeOrigin: true },
      '/livekit': { target: 'http://localhost:7880', ws: true, changeOrigin: true, rewrite: (p) => p.replace(/^\/livekit/, '') }
    }
  }
})
