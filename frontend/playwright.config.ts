import { defineConfig, devices } from '@playwright/test'

// 실제 백엔드와 배포용 빌드로 핵심 화면을 확인한다 (#155). 앱과 e2e/seed.sh를 먼저 실행한다 (e2e/README.md)
export default defineConfig({
  testDir: './e2e',
  // 같은 회원과 상품을 쓰므로 하나씩 실행한다
  workers: 1,
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    ...devices['Desktop Chrome'],
    baseURL: 'http://localhost:5173',
    locale: 'ko-KR',
    timezoneId: 'Asia/Seoul',
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
  },
  webServer: {
    // preview도 vite.config.ts의 프록시를 그대로 쓴다
    command: 'npm run build && npm run preview -- --port 5173 --strictPort',
    url: 'http://localhost:5173',
    reuseExistingServer: !process.env.CI,
  },
})
