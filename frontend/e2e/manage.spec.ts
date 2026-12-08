import { expect, test } from '@playwright/test'
import { closeFeedbackWhenShown, freeDay, loginAs, newUser, watchErrors } from './helpers'

// 연 사람이 못 가게 됐을 때: 3교시를 취소하지 않고 함께하는 원우에게 넘기고 빠진다 (앱 안 확인 창) ·
// 연 사람에게 참여자 옆 ⋯ 는 "원우 관리" (넘기기 · 내보내기 · 신고·차단)

test('연 사람은 못 가게 되면 함께하는 원우에게 넘기고 빠지고, 넘겨받은 원우는 원우 관리를 연다', async ({ page, browser }) => {
  const errors = watchErrors(page)
  await closeFeedbackWhenShown(page)
  const host = await loginAs(page, { name: '김고대' })
  const guest = await newUser(browser, '박호랑')
  const third = await newUser(browser, '최석탑')
  await closeFeedbackWhenShown(guest.page)

  // 김고대가 최소 4명으로 열고(성사 전이라 이름 공개 창이 뜨지 않는다) 박호랑이 참여한다
  const meetAt = await freeDay(page.request, [host.token, guest.token, third.token])
  const created = await page.request.post('/api/meetups', {
    headers: { Authorization: `Bearer ${host.token}` },
    data: {
      title: `E2E 넘기기 ${Date.now() % 100000}`,
      description: '',
      place: 'E2E 넘기기 호프',
      categories: ['BEER'],
      purposes: [],
      meetAt: meetAt.toISOString(),
      deadlineAt: new Date(meetAt.getTime() - 90 * 60_000).toISOString(),
      minPeople: 4,
      maxPeople: null,
      openChatUrl: null,
      audience: 'SCHOOL',
    },
  })
  expect(created.status()).toBe(201)
  const { id } = (await created.json()) as { id: number }
  const joined = await page.request.post(`/api/meetups/${id}/join`, { headers: { Authorization: `Bearer ${guest.token}` } })
  expect(joined.ok()).toBeTruthy()

  // ---- 연 사람: 참여자 옆 ⋯ 는 "원우 관리" ----
  await page.goto(`/meetups/${id}`)
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  await expect(page.getByRole('button', { name: /원우 관리$/ }).first()).toBeVisible()

  // ---- 못 가게 됐어요 → 넘길 원우 고르기 → 앱 안 확인 창 → 넘기고 빠지기 ----
  await page.getByRole('button', { name: '못 가게 됐어요 · 연 사람 넘기기' }).click()
  const pick = page.getByRole('dialog', { name: '누구에게 넘길까요?' })
  await expect(pick).toBeVisible()
  await pick.getByRole('listitem').getByRole('button').first().click()
  const ask = page.locator('dialog[open][data-confirm]')
  await expect(ask).toContainText('넘기고 빠질까요?')
  await ask.getByRole('button', { name: '넘기고 빠지기' }).click()
  await expect(ask).toBeHidden()
  await expect(page.getByText('연 사람을 넘기고 빠졌어요')).toBeVisible()
  // 빠진 뒤의 상세: 더는 연 사람 도구가 없다
  await expect(page.getByRole('button', { name: '못 가게 됐어요 · 연 사람 넘기기' })).toBeHidden()

  // 서버에서도: 박호랑이 연 사람, 김고대는 빠졌다
  const asGuest = (await (
    await page.request.get(`/api/meetups/${id}`, { headers: { Authorization: `Bearer ${guest.token}` } })
  ).json()) as { hosting: boolean; participantCount: number }
  expect(asGuest).toMatchObject({ hosting: true, participantCount: 1 })
  const asHost = (await (
    await page.request.get(`/api/meetups/${id}`, { headers: { Authorization: `Bearer ${host.token}` } })
  ).json()) as { hosting: boolean; joined: boolean }
  expect(asHost).toMatchObject({ hosting: false, joined: false })

  // ---- 최석탑이 참여 → 넘겨받은 원우의 원우 관리 창에 넘기기 · 내보내기 · 신고·차단 ----
  const thirdJoined = await page.request.post(`/api/meetups/${id}/join`, { headers: { Authorization: `Bearer ${third.token}` } })
  expect(thirdJoined.ok()).toBeTruthy()
  await guest.page.goto(`/meetups/${id}`)
  await guest.page.getByRole('button', { name: /원우 관리$/ }).first().click()
  const manage = guest.page.getByRole('dialog', { name: '원우 관리' })
  await expect(manage.getByRole('button', { name: '연 사람 넘기기' })).toBeVisible()
  await expect(manage.getByRole('button', { name: '내보내기' })).toBeVisible()
  await expect(manage.getByRole('button', { name: '신고·차단' })).toBeVisible()
  // 내보내기는 앱 안 확인 창에서 '아니요'로 그만둘 수 있다
  await manage.getByRole('button', { name: '내보내기' }).click()
  const kick = guest.page.locator('dialog[open][data-confirm]')
  await expect(kick).toContainText('내보낼까요?')
  await kick.getByRole('button', { name: '아니요' }).click()
  await expect(kick).toBeHidden()

  // 그만뒀으니 최석탑은 그대로 참여 중
  const still = (await (
    await page.request.get(`/api/meetups/${id}`, { headers: { Authorization: `Bearer ${third.token}` } })
  ).json()) as { joined: boolean }
  expect(still.joined).toBe(true)

  expect(errors, '화면 오류 · CSP 차단').toEqual([])
  await guest.close()
  await third.close()
})
