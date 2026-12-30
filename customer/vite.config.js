import { defineConfig } from 'vite'
import uni from '@dcloudio/vite-plugin-uni'
import { weixinStyles } from './scripts/weixin-styles.mjs'

export default defineConfig({
  base: '/shop/',
  plugins: [uni()],
  css: { postcss: { plugins: [weixinStyles()] } },
  server: {
    host: '127.0.0.1', port: 5174, strictPort: true,
    proxy: {
      '/api': { target: 'http://127.0.0.1:8088', changeOrigin: true },
      '/uploads': { target: 'http://127.0.0.1:8088', changeOrigin: true }
    }
  }
})
