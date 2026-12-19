/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// 백엔드(Spring) 주소. 개발 서버가 API·OAuth2 요청을 여기로 넘겨서
// 브라우저 입장에서는 한 사이트가 된다 (ADR 0010: 쿠키 SameSite=Lax 그대로, CORS 없음)
const backend = process.env.BACKEND_URL ?? 'http://localhost:8099'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': backend,
      '/oauth2': backend,
      '/login/oauth2': backend,
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/test/setup.ts',
    include: ['src/**/*.test.{ts,tsx}'], // e2e/는 Playwright가 실행한다
  },
})
