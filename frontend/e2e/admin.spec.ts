import { expect, test } from '@playwright/test'
import { loginAs, watchErrors } from './helpers'

// 대학원장: 운영(DB 백업 · 오류 기록) · 통계(운영 지표)

test('운영 탭에서 지금 백업하고 내려받기가 보인다', async ({ page }) => {
  const errors = watchErrors(page)
  await loginAs(page, { role: 'OWNER' })
  await page.goto('/admin?tab=errors')
  await expect(page.getByRole('heading', { name: 'DB 백업' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '오류 기록' })).toBeVisible()
  const now = page.getByRole('button', { name: '지금 백업' })
  await now.click()
  // 방금 했으면 "10분 뒤에" 안내, 아니면 목록에 새 백업
  await expect(page.getByRole('link', { name: '내려받기' }).first()).toBeVisible()
  // 로컬은 폴더 저장소라 경고가 보인다
  await expect(page.getByText('사진 저장소가 R2 가 아니라 서버 폴더예요', { exact: false })).toBeVisible()

  const href = await page.getByRole('link', { name: '내려받기' }).first().getAttribute('href')
  const res = await page.request.get(href!)
  expect(res.status()).toBe(200)
  expect(res.headers()['content-type']).toContain('application/zip')
  expect(errors).toEqual([])
})

test('통계 탭 위쪽에 운영 지표가 보인다', async ({ page }) => {
  await loginAs(page, { role: 'OWNER' })
  await page.goto('/admin?tab=stats')
  await expect(page.getByRole('heading', { name: '운영 지표' })).toBeVisible()
  await expect(page.getByText('이번 주 활동한 원우')).toBeVisible()
  await expect(page.getByRole('list', { name: /활동한 원우 최근 8주/ })).toBeVisible()
})

test('원우는 관리 화면을 못 본다', async ({ page }) => {
  await loginAs(page, { name: '박호랑' })
  await page.goto('/admin?tab=errors')
  await expect(page.getByRole('heading', { name: 'DB 백업' })).toHaveCount(0)
})
