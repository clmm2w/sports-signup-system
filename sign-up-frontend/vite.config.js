import { fileURLToPath, URL } from 'node:url'

import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import legacy from '@vitejs/plugin-legacy'
import vueDevTools from 'vite-plugin-vue-devtools'

// https://vite.dev/config/
export default defineConfig(({ command, mode }) => ({
  plugins: [
    vue(),
    legacy({
      targets: ['Chrome >= 80', 'Edge >= 80', 'Firefox >= 78', 'Safari >= 13.1', 'iOS >= 13.4'],
      // Also cover runtime methods when a browser selects the modern bundle.
      modernPolyfills: ['es.array.at', 'es.string.at-alternative', 'es.string.replace-all', 'es.object.from-entries'],
    }),
    command === 'serve' ? vueDevTools() : null,
  ].filter(Boolean),
  build: {
    cssTarget: ['chrome80', 'edge80', 'firefox78', 'safari13.1'],
  },
  server: {
    proxy: {
      '/api': {
        target: process.env.DEV_API_TARGET || loadEnv(mode, process.cwd(), 'DEV_API_').DEV_API_TARGET || 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
    },
  },
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    },
  },
}))
