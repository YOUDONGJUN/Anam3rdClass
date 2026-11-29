import { defineConfig, devices } from '@playwright/test'

// 화면 흐름 테스트 (E2E). 로컬 서버(개발용 로그인 · 샘플 데이터)가 빌드한 화면을 함께 내보내는 상태에서 돈다.
//   1) cd frontend && npm run build
//   2) 빌드 결과를 서버에 넣고 띄우기 (CI 와 같게): cp -r dist/. ../backend/src/main/resources/static/ 후
//      cd ../backend && ./mvnw spring-boot:run   — 또는 개발 서버(npm run dev)를 띄우고 E2E_BASE_URL=http://localhost:5173
//   3) npm run e2e
// 운영 서버로는 돌리지 않는다 (개발용 로그인이 없다)
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  workers: 1,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8080',
    locale: 'ko-KR',
    timezoneId: 'Asia/Seoul',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'mobile', use: { ...devices['Pixel 7'] } }],
})
