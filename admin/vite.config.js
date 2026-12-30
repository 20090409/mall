import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue2'

export default defineConfig({
  base: '/admin/',
  plugins: [vue()],
  // Element UI uses CommonJS; force it and the ESM app to share one Vue runtime.
  resolve: { alias: [{ find: /^vue$/, replacement: 'vue/dist/vue.runtime.esm.js' }], dedupe: ['vue'] },
  server: {
    host: '127.0.0.1', port: 5173, strictPort: true,
    proxy: { '/api': 'http://127.0.0.1:8088', '/uploads': 'http://127.0.0.1:8088' }
  },
  build: { outDir: 'dist', sourcemap: false }
})
