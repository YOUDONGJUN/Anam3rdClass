import { expect, test, type Page } from '@playwright/test'
import { kstInput, loginAs, newUser, watchErrors } from './helpers'

// 핵심 흐름: 3교시 열기(마실 것 꼭 고르기) → 참여 전 질문 · 답 → 참여 → 톡방 @멘션 · 투표 → 손들기

/** "어제 3교시 후기" 창은 늦게 뜰 수 있다 · 성사되면 이름 공개 창이 뜬다 — 뜨면 언제든 닫는다 */
async function closeFeedbackWhenShown(page: Page) {
  await page.addLocatorHandler(page.locator('dialog[open][aria-labelledby="feedback-title"]'), async (sheet) => {
    await sheet.getByRole('button', { name: '닫기' }).first().click()
  })
  await page.addLocatorHandler(page.locator('dialog[open][aria-labelledby="reveal-title"]'), async (reveal) => {
    await reveal.getByRole('button', { name: '닫기' }).click()
  })
}

test('3교시를 열고 묻고 참여해서 톡방에서 부르고 투표한다', async ({ page, browser }) => {
  page.on('dialog', (d) => void d.accept())
  const errors = watchErrors(page)
  await closeFeedbackWhenShown(page)
  const { token } = await loginAs(page, { name: '김고대' })

  // ---- 열기: 마실 것은 미리 골라져 있지 않다 ----
  const title = `E2E 번개 ${Date.now() % 100000}`
  await page.goto('/meetups/new')
  await expect(page.getByRole('checkbox', { name: '맥주' })).not.toBeChecked()
  await page.getByPlaceholder('예: 수업 끝나고 치맥 한잔?').fill(title)
  // 내 3교시가 없는 날 19:30 (같은 서버에서 다시 돌려도 앞서 만든 3교시와 시간이 겹치지 않게)
  const mine = (await (
    await page.request.get('/api/me/meetups?limit=500', { headers: { Authorization: `Bearer ${token}` } })
  ).json()) as Array<{ meetAt: string }>
  const busy = new Set(mine.map((m) => new Date(new Date(m.meetAt).getTime() + 9 * 3600_000).toISOString().slice(0, 10)))
  let day = 3
  while (day < 30 && busy.has(kstInput(day, 19, 30).slice(0, 10))) day++
  await page.getByLabel('모임 날짜와 시간 직접 고르기').fill(kstInput(day, 19, 30))
  await page.getByLabel('어디서').fill('E2E 호프')
  await page.getByRole('button', { name: '3교시 열기', exact: true }).click()
  await expect(page.getByText('무엇을 마실지 하나 이상 골라 주세요')).toBeVisible()
  await page.getByText('맥주', { exact: true }).first().click()
  await page.getByRole('button', { name: '3교시 열기', exact: true }).click()
  await expect(page).toHaveURL(/\/meetups\/\d+$/)
  const meetupPath = new URL(page.url()).pathname

  // ---- 연 직후: 알리기 창 → 링크 복사 (글 + 링크) · 새로고침해도 다시 뜨지 않는다 ----
  const created = page.getByRole('dialog', { name: '3교시를 열었어요!' })
  await expect(created).toBeVisible()
  await expect(created.getByText(new RegExp(`^\\[.+\\] ${title}$`))).toBeVisible()
  await page.context().grantPermissions(['clipboard-read', 'clipboard-write'])
  await created.getByRole('button', { name: '링크 복사' }).click()
  await expect(created.getByRole('button', { name: '복사했어요' })).toBeVisible()
  const copied = await page.evaluate(() => navigator.clipboard.readText())
  expect(copied).toContain(title)
  expect(copied.trim().split('\n').at(-1)).toBe(new URL(meetupPath, page.url()).href)
  await created.getByRole('button', { name: '완료' }).click()
  await expect(created).toBeHidden()
  await page.reload()
  await expect(page.getByRole('heading', { name: title })).toBeVisible()
  await expect(page.getByRole('dialog', { name: '3교시를 열었어요!' })).toHaveCount(0)
  // 상세의 "공유"도 같은 창
  await page.getByRole('button', { name: '공유', exact: true }).click()
  const share = page.getByRole('dialog', { name: '단톡방에 알리기' })
  await expect(share.getByText(new RegExp(`^\\[.+\\] ${title}$`))).toBeVisible()
  await share.getByRole('button', { name: '닫기' }).click()
  await expect(share).toBeHidden()

  // ---- 참여 전 질문 ----
  const guest = await newUser(browser, '박호랑')
  guest.page.on('dialog', (d) => void d.accept())
  await closeFeedbackWhenShown(guest.page)
  await guest.page.goto(meetupPath)
  await guest.page.locator('#ask').fill('늦게 가도 돼요?')
  await guest.page.getByRole('button', { name: '물어보기' }).click()
  await expect(guest.page.getByText('늦게 가도 돼요?')).toBeVisible()

  await page.reload()
  await expect(page.getByText('늦게 가도 돼요?')).toBeVisible()
  await page.getByRole('button', { name: '답하기' }).click()
  await page.getByLabel('답', { exact: true }).fill('8시까지는 괜찮아요')
  await page.getByRole('button', { name: '답하기' }).click()
  await expect(page.getByText('8시까지는 괜찮아요')).toBeVisible()

  // ---- 참여 ----
  await guest.page.reload()
  await expect(guest.page.getByText('8시까지는 괜찮아요')).toBeVisible()
  await guest.page.getByRole('button', { name: '나도 콜' }).first().click()
  await expect(guest.page.getByRole('link', { name: /톡방/ }).first()).toBeVisible()

  // ---- 톡방: @로 연 사람을 부른다 ----
  await guest.page.goto(`${meetupPath}/chat`)
  const input = guest.page.getByLabel('메시지', { exact: true })
  await input.click()
  await input.pressSequentially('@')
  await expect(guest.page.getByRole('listbox', { name: '부를 원우' })).toBeVisible()
  await guest.page.getByRole('option').first().click()
  await expect(guest.page.getByRole('listbox', { name: '부를 원우' })).toBeHidden()
  await expect(input).toHaveValue(/^@\S+ $/)
  await input.pressSequentially('5분 늦어요')
  await expect(input).toHaveValue(/^@\S+ 5분 늦어요$/)
  await guest.page.getByRole('button', { name: '보내기', exact: true }).click()
  await expect(guest.page.getByText('5분 늦어요')).toBeVisible()
  // 내 말풍선(학교 색 바탕)에서도 "@이름"이 바탕에 묻히지 않는다
  const mention = guest.page.locator('[data-mention]').first()
  await expect(mention).toHaveText(/^@\S+$/)
  const [ink, bubble] = await mention.evaluate((el) => [
    getComputedStyle(el).color,
    getComputedStyle(el.closest('button') as Element).backgroundColor,
  ])
  expect(ink).not.toBe(bubble)

  await page.goto(`${meetupPath}/chat`)
  await expect(page.getByText('5분 늦어요')).toBeVisible()

  // ---- 투표 ----
  await page.getByRole('button', { name: '투표 만들기' }).click()
  await page.getByPlaceholder('예: 2차 어디로 갈까요?').fill('2차 어디?')
  await page.getByLabel('선택지 1', { exact: true }).fill('호프')
  await page.getByLabel('선택지 2', { exact: true }).fill('노래방')
  await page.getByRole('button', { name: '투표 올리기' }).click()
  await expect(page.getByText('2차 어디?', { exact: true })).toBeVisible()
  await page.getByRole('radio', { name: /호프/ }).click()
  await expect(page.getByText('1명 참여 · 나도 골랐어요')).toBeVisible()

  await guest.page.reload()
  await guest.page.getByRole('radio', { name: /노래방/ }).click()
  await expect(guest.page.getByText('2명 참여 · 나도 골랐어요')).toBeVisible()

  expect(errors, '화면 오류 · CSP 차단').toEqual([])
  await guest.close()
})

test('"오늘 한잔?" 손들고 내린다', async ({ page }) => {
  await closeFeedbackWhenShown(page)
  await loginAs(page, { name: '박호랑' })
  await page.goto('/')
  const card = page.locator('section', { has: page.locator('#hand-title') })
  await expect(card).toBeVisible()
  const raise = card.getByRole('button', { name: '🙋 손들기' })
  if (await raise.count()) {
    await raise.click()
    await expect(card.getByRole('heading')).toContainText(/손들었어요|모였어요/)
  }
  await card.getByRole('button', { name: '손 내리기' }).click()
  await expect(card.getByRole('button', { name: '🙋 손들기' })).toBeVisible()
})
