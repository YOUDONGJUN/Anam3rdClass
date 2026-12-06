import { expect, test, type APIRequestContext } from '@playwright/test'
import { expectNoOverflow, loginAs, newUser, watchErrors } from './helpers'

// 성사 순간 이름 공개 · 모집 마감 시각 · 톡방에서 1차 장소 확정

/** 두 사람 모두 3교시가 없는 날 (같은 서버에서 다시 돌려도 시간이 겹치지 않게) */
async function freeDay(request: APIRequestContext, tokens: string[]) {
  const busy = new Set<string>()
  for (const token of tokens) {
    const mine = (await (
      await request.get('/api/me/meetups?limit=500', { headers: { Authorization: `Bearer ${token}` } })
    ).json()) as Array<{ meetAt: string }>
    mine.forEach((m) => busy.add(new Date(new Date(m.meetAt).getTime() + 9 * 3600_000).toISOString().slice(0, 10)))
  }
  for (let day = 2; day < 30; day++) {
    // 한국 시간 그날 21:30
    const kst = new Date(Date.now() + 9 * 3600_000 + day * 86_400_000)
    const key = kst.toISOString().slice(0, 10)
    if (!busy.has(key)) return new Date(`${key}T21:30:00+09:00`)
  }
  throw new Error('비어 있는 날이 없어요')
}

test('성사되면 이름이 한 장씩 공개되고, 연 사람은 톡방에서 장소를 확정한다', async ({ page, browser }) => {
  page.on('dialog', (d) => void d.accept())
  const errors = watchErrors(page)
  const host = await loginAs(page, { name: '김고대' })
  const guest = await newUser(browser, '박호랑')
  guest.page.on('dialog', (d) => void d.accept())

  // 김고대가 최소 2명으로 열고 → 박호랑이 참여하면 성사
  const meetAt = await freeDay(page.request, [host.token, guest.token])
  const created = await page.request.post('/api/meetups', {
    headers: { Authorization: `Bearer ${host.token}` },
    data: {
      title: `E2E 공개 ${Date.now() % 100000}`,
      description: '',
      place: 'E2E 처음 장소',
      categories: ['BEER'],
      purposes: [],
      meetAt: meetAt.toISOString(),
      deadlineAt: new Date(meetAt.getTime() - 90 * 60_000).toISOString(),
      minPeople: 2,
      maxPeople: null,
      openChatUrl: null,
      audience: 'SCHOOL',
    },
  })
  expect(created.status()).toBe(201)
  const { id } = (await created.json()) as { id: number }

  // ---- 모집 마감 시각은 승차권 아래칸에 한 줄로 ----
  await guest.page.goto(`/meetups/${id}`)
  await expect(guest.page.getByText(/\d{2}:\d{2} 마감$/)).toBeVisible()

  // ---- 참여 → 성사 → 이름 공개 ----
  await guest.page.getByRole('button', { name: '나도 콜' }).first().click()
  const reveal = guest.page.locator('dialog[open][aria-labelledby="reveal-title"]')
  await expect(reveal).toBeVisible()
  await expect(reveal.getByRole('heading', { name: '오늘 3교시 멤버예요' })).toBeVisible()
  await expect(reveal.getByText('김고대', { exact: true })).toBeVisible()
  for (const width of [320, 390]) {
    await guest.page.setViewportSize({ width, height: 800 })
    await expectNoOverflow(guest.page, `이름 공개 @${width}`)
  }
  await reveal.getByRole('button', { name: '닫기' }).click()
  await expect(reveal).toBeHidden()
  // 한 번 본 3교시는 다시 뜨지 않는다
  await guest.page.reload()
  await expect(guest.page.getByRole('heading', { level: 1 })).toBeVisible()
  await expect(reveal).toBeHidden()

  // ---- 톡방: 연 사람이 메시지를 눌러 1차 장소로 확정 ----
  await guest.page.goto(`/meetups/${id}/chat`)
  const input = guest.page.getByLabel('메시지', { exact: true })
  await input.fill('E2E 새 포차로 가요')
  await guest.page.getByRole('button', { name: '보내기', exact: true }).click()

  await page.goto(`/meetups/${id}/chat`)
  const bubble = page.getByRole('button', { name: /E2E 새 포차로 가요/ })
  await expect(bubble).toBeVisible()
  // 폰은 길게 눌러 메뉴 — 화면 읽기 프로그램처럼 누르면(detail 0) 바로 열린다
  await bubble.dispatchEvent('click')
  await page.getByRole('dialog', { name: '메시지 메뉴' }).getByRole('button', { name: '1차 장소로 정하기' }).click()
  const sheet = page.locator('dialog[open]', { hasText: '1차 장소 바꾸기' })
  await expect(sheet.locator('#place-change')).toHaveValue('E2E 새 포차로 가요')
  await sheet.locator('#place-change').fill('E2E 새 포차')
  await sheet.getByRole('button', { name: '이 장소로 확정' }).click()
  await expect(page.getByText('📍 장소를 확정했어요: E2E 새 포차')).toBeVisible()

  // 참여자 톡방 · 상세에도 바로
  await guest.page.reload()
  await expect(guest.page.getByText('김고대님이 장소를 확정했어요: E2E 새 포차')).toBeVisible()
  await guest.page.goto(`/meetups/${id}`)
  await expect(guest.page.getByRole('heading', { level: 1 })).toBeVisible()
  // 승차권의 장소 카드에 새 장소 이름
  await expect(guest.page.locator('header').getByText('E2E 새 포차').first()).toBeVisible()
  await expect(guest.page.getByText('장소 확정', { exact: true })).toBeVisible()

  expect(errors, '화면 오류 · CSP 차단').toEqual([])
  await guest.close()
})
