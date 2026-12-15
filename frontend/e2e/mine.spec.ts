import { expect, test, type Page } from '@playwright/test'
import { closeFeedbackWhenShown, loginAs, watchErrors } from './helpers'

// 내 정보에서 들어가는 화면: 원하는 3교시만 알림 · 가게 모음 · 내 3교시 돌아보기

/**
 * 이 브라우저로 알림을 받는 중인 것처럼 (알림 설정의 종류 목록은 받는 중일 때만 보인다).
 * 헤드리스 브라우저는 진짜 푸시 구독을 못 만들어서 구독만 흉내 낸다 — 서버에 알리는 건 실패해도 화면은 그대로다
 */
async function fakeWebPushOn(page: Page) {
  await page.addInitScript(() => {
    Object.defineProperty(Notification, 'permission', { get: () => 'granted' })
    const endpoint = 'https://push.e2e.invalid/sub'
    const sub = {
      endpoint,
      options: { applicationServerKey: null },
      getKey: () => null,
      toJSON: () => ({ endpoint }),
      unsubscribe: async () => true,
    }
    const reg = { pushManager: { getSubscription: async () => sub, subscribe: async () => sub } }
    navigator.serviceWorker.getRegistration = (async () => reg) as never
  })
}

test('원하는 3교시만 알림: 평일 밤만 골라 저장하고, 초기화하면 모두 받는다', async ({ page }) => {
  await fakeWebPushOn(page)
  await closeFeedbackWhenShown(page)
  await loginAs(page, { name: '이안암' })
  await page.goto('/me#push-settings')

  const row = page.locator('li').filter({ hasText: '원하는 3교시만' })
  await expect(row).toBeVisible()
  await row.getByRole('button', { name: '고르기' }).click()
  const sheet = page.getByRole('dialog', { name: '원하는 3교시만 알림' })
  await expect(sheet).toBeVisible()
  // 다시 돌려도 같게: 처음부터 고른다
  const reset = sheet.getByRole('button', { name: '초기화' })
  if (await reset.isEnabled()) await reset.click()
  for (const day of ['월', '화', '수', '목', '금']) await sheet.getByRole('button', { name: day, exact: true }).click()
  await sheet.getByRole('button', { name: /^밤/ }).click()
  await expect(sheet.getByRole('button', { name: /^밤/ })).toHaveAttribute('aria-pressed', 'true')
  await sheet.getByRole('button', { name: '저장' }).click()
  await expect(page.getByText('고른 3교시만 알려 드릴게요')).toBeVisible()
  await expect(sheet).toBeHidden()
  await expect(row.getByText('평일 밤', { exact: true })).toBeVisible()

  // 되돌리기: 초기화 → 저장이면 모든 3교시
  await row.getByRole('button', { name: '고르기' }).click()
  await sheet.getByRole('button', { name: '초기화' }).click()
  await sheet.getByRole('button', { name: '저장' }).click()
  await expect(page.getByText('새 3교시를 모두 알려 드릴게요')).toBeVisible()
  await expect(row.getByText('새 3교시 알림을 요일 · 시간대 · 지역으로 골라 받아요')).toBeVisible()
})

test('가게 모음: 자주 간 곳을 단골로 넣고, 거기서 3교시를 열면 장소가 채워져 있다', async ({ page }) => {
  const errors = watchErrors(page)
  await closeFeedbackWhenShown(page)
  const { token } = await loginAs(page, { name: '김고대' })
  const collection = (await (
    await page.request.get('/api/places/collection', { headers: { Authorization: `Bearer ${token}` } })
  ).json()) as { places: Array<{ name: string }>; favorites: Array<{ name: string }> }
  test.skip(collection.places.length === 0, '샘플에 모였던 가게가 없어요')
  const place = collection.places[0].name
  const wasFavorite = collection.favorites.some((f) => f.name === place)

  await page.goto('/me')
  await page.getByRole('link', { name: /가게 모음/ }).first().click()
  await expect(page.getByRole('heading', { name: '가게 모음', level: 1 })).toBeVisible()
  const row = page.locator('li').filter({ has: page.getByText(place, { exact: true }) }).first()
  if (!wasFavorite) {
    await row.getByRole('button', { name: `${place} 단골로 넣기` }).click()
    await expect(page.getByText('단골로 넣었어요', { exact: false })).toBeVisible()
  }
  await expect(row.getByRole('button', { name: `${place} 단골에서 빼기` })).toHaveAttribute('aria-pressed', 'true')

  await page.getByRole('tab', { name: /^내 단골/ }).click()
  const mine = page.locator('li').filter({ has: page.getByText(place, { exact: true }) }).first()
  await expect(mine).toBeVisible()
  await mine.getByRole('button', { name: '여기서 열기' }).click()
  await expect(page).toHaveURL(/\/meetups\/new$/)
  await expect(page.getByLabel('어디서')).toHaveValue(place)

  // 되돌리기: 처음에 단골이 아니었으면 뺀다
  if (!wasFavorite) {
    await page.goto('/places')
    await page.getByRole('tab', { name: /^내 단골/ }).click()
    await page.getByRole('button', { name: `${place} 단골에서 빼기` }).click()
    await expect(page.getByText('단골에서 뺐어요')).toBeVisible()
  }
  expect(errors, '화면 오류').toEqual([])
})

test('내 3교시 돌아보기: 모인 횟수를 보고 이미지로 저장한다', async ({ page }) => {
  const errors = watchErrors(page)
  await closeFeedbackWhenShown(page)
  // 휴대폰 공유 창 대신 내려받기로 (헤드리스 브라우저마다 공유 창이 있을 수도 없을 수도 있다)
  await page.addInitScript(() => {
    Object.defineProperty(Navigator.prototype, 'canShare', { value: undefined, configurable: true })
  })
  const { token } = await loginAs(page, { name: '김고대' })
  const recap = (await (
    await page.request.get('/api/me/recap?period=all', { headers: { Authorization: `Bearer ${token}` } })
  ).json()) as { meetups: number }

  await page.goto('/me')
  await page.getByRole('link', { name: /내 3교시 돌아보기/ }).click()
  await expect(page.getByRole('heading', { name: '내 3교시 돌아보기', level: 1 })).toBeVisible()
  if (recap.meetups === 0) {
    await expect(page.getByText('아직 함께한 3교시가 없어요')).toBeVisible()
    return
  }
  const card = page.locator('section').filter({ has: page.getByRole('heading', { name: '함께한 3교시' }) })
  await expect(card.getByText(String(recap.meetups), { exact: true })).toBeVisible()

  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: '이미지로 저장 · 공유' }).click()
  expect((await download).suggestedFilename()).toMatch(/^anam3-recap-.+\.png$/)
  await expect(page.getByText('이미지를 내려받았어요')).toBeVisible()
  expect(errors, '화면 오류').toEqual([])
})
