import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

/**
 * 本地开发：默认将 /api 代理到 Docker 映射端口 18080，避免手写完整基址。
 * 也可在 .env.development 中设置 VITE_API_BASE_URL 直连后端。
 */
export default defineConfig({
    plugins: [vue()],
    resolve: {
        alias: {
            '@': fileURLToPath(new URL('./src', import.meta.url)),
        },
    },
    server: {
        port: 5173,
        proxy: {
            '/api': {
                target: 'http://localhost:18080',
                changeOrigin: true,
            },
        },
    },
})
