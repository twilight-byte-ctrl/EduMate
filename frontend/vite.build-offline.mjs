// 仅用于受限沙箱环境的构建配置：禁用 esbuild 子进程与压缩，改用 rollup + vue 编译器在进程内完成构建。
// 正常开发/部署仍使用 vite.config.js。
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [vue()],
  esbuild: false,
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  build: {
    outDir: process.env.BUILD_OUT_DIR || 'dist',
    assetsDir: 'assets',
    sourcemap: false,
    minify: false,
    cssMinify: false,
    chunkSizeWarningLimit: 3000,
    rollupOptions: {
      output: {
        manualChunks: {
          vendor: ['vue', 'vue-router', 'axios'],
          element: ['element-plus', '@element-plus/icons-vue'],
          charts: ['echarts']
        }
      }
    }
  }
})
