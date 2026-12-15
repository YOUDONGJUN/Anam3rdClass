import { expect, test, type APIRequestContext } from '@playwright/test'
import { acceptConfirms, closeFeedbackWhenShown, freeDay, loginAs, newUser, watchErrors } from './helpers'

// 함께 모인 뒤의 흐름: 다시 모이기(지난 3교시의 원우를 골라 다시 부르기) · 현장 체크인(QR · 4자리 숫자)

const auth = (token: string) => ({ headers: { Authorization: `Bearer ${token}` } })

/** 한국 시간 "YYYY-MM-DDTHH:mm" (datetime-local 칸) */
const kstField = (at: Date) => new Date(at.getTime() + 9 * 3600_000).toISOString().slice(0, 16)

test('다시 모이기: 지난 3교시 상세에서 같은 원우를 골라 새 3교시를 연다', async ({ page }) => {
  await acceptConfirms(page)
  const errors = watchErrors(page)
  await closeFeedbackWhenShown(page)
  const { token } = await loginAs(page, { name: '김고대' })
  const mine = (await (await page.request.get('/api/me/meetups?limit=500', auth(token))).json()) as Array<{
    id: number
    status: string
  }>

  // 함께 모였던(이름이 공개된) 원우가 있는 지난 3교시
  let from: number | null = null
  for (const m of mine.filter((x) => x.status === 'DONE')) {
    await page.goto(`/meetups/${m.id}`)
    await expect(page.getByRole('link', { name: /다시 모이기|다시 열기/ }).first()).toBeVisible()
    if (await page.getByRole('link', { name: '이 원우들과 다시 모이기' }).count()) {
      from = m.id
      break
    }
  }
  test.skip(from == null, '샘플에 함께 모였던 지난 3교시가 없어요')

  await page.getByRole('link', { name: '이 원우들과 다시 모이기' }).click()
  await expect(page).toHaveURL(new RegExp(`/meetups/new\\?from=${from}$`))
  const picker = page.getByRole('group', { name: '지난번 원우 다시 부르기' })
  await expect(picker).toBeVisible()
  const people = picker.getByRole('checkbox')
  const total = await people.count()
  expect(total).toBeGreaterThan(0)
  // 처음엔 모두 골라 둔다 → 모두 빼기 → 모두 고르기
  for (let i = 0; i < total; i++) await expect(people.nth(i)).toBeChecked()
  await picker.getByRole('button', { name: '모두 빼기' }).click()
  for (let i = 0; i < total; i++) await expect(people.nth(i)).not.toBeChecked()
  await picker.getByRole('button', { name: '모두 고르기' }).click()
  await expect(people.first()).toBeChecked()

  // 지난번 제목 · 장소 · 마실 것은 그대로, 날짜만 내 3교시가 없는 날로
  await page.getByLabel('모임 날짜와 시간 직접 고르기').fill(kstField(await freeDay(page.request, [token])))
  await page.getByRole('button', { name: '3교시 열기', exact: true }).click()
  await expect(page).toHaveURL(/\/meetups\/\d+$/)
  const id = Number(new URL(page.url()).pathname.split('/').pop())
  const created = page.getByRole('dialog', { name: '3교시를 열었어요!' })
  await expect(created).toBeVisible()
  await created.getByRole('button', { name: '닫기' }).click()
  await expect(created).toBeHidden()

  // 정리: 다시 돌려도 같은 날을 피하도록 취소만 해 둔다
  expect((await page.request.post(`/api/meetups/${id}/cancel`, auth(token))).ok()).toBe(true)
  expect(errors, '화면 오류').toEqual([])
})

/** 샘플의 고려대 원우 (덜 쓰는 원우부터) */
const KOREA = ['최석탑', '이메일', '박호랑', '이안암', '김고대']

/**
 * at 앞뒤 3시간에 3교시가 없는 원우 n명 (샘플 3교시는 오늘 밤에 몰려 있어서, 지금 바로 모이는 3교시와
 * 시간이 겹치는 원우가 있다 — 겹치면 열거나 참여할 수 없다)
 */
async function freeMembers(request: APIRequestContext, at: Date, n: number) {
  const members = (await (await request.get('/api/auth/dev/members')).json()) as Array<{ id: number; name: string }>
  const free: Array<{ name: string; token: string }> = []
  for (const name of KOREA) {
    const m = members.find((x) => x.name === name)
    if (!m) continue
    const { token } = (await (await request.post('/api/auth/dev/login', { data: { memberId: m.id } })).json()) as {
      token: string
    }
    const mine = (await (await request.get('/api/me/meetups?limit=500', auth(token))).json()) as Array<{
      meetAt: string
      status: string
    }>
    const busy = mine.some(
      (x) =>
        x.status !== 'CANCELED' &&
        x.status !== 'FAILED' &&
        Math.abs(new Date(x.meetAt).getTime() - at.getTime()) < 3 * 3600_000,
    )
    if (busy) continue
    free.push({ name, token })
    if (free.length === n) return free
  }
  return null
}

test('현장 체크인: 연 사람이 QR을 띄우면 원우는 숫자를 넣거나 QR 링크로 체크인한다', async ({ page, browser }) => {
  await acceptConfirms(page)
  const errors = watchErrors(page)
  await closeFeedbackWhenShown(page)

  // 20분 뒤에 모이는 성사된 3교시 (체크인은 모이기 30분 전부터 열린다)
  const meetAt = new Date(Date.now() + 20 * 60_000)
  const trio = await freeMembers(page.request, meetAt, 3)
  test.skip(trio == null, '지금 시간이 빈 원우가 셋 없어요')
  const [host, first, second] = trio!
  const res = await page.request.post('/api/meetups', {
    ...auth(host.token),
    data: {
      title: `E2E 체크인 ${Date.now() % 100000}`,
      description: '',
      place: 'E2E 포차',
      categories: ['BEER'],
      purposes: [],
      meetAt: meetAt.toISOString(),
      deadlineAt: new Date(Date.now() + 10 * 60_000).toISOString(),
      minPeople: 2,
      maxPeople: null,
      openChatUrl: null,
      audience: 'SCHOOL',
    },
  })
  expect(res.status(), await res.text()).toBe(201)
  const { id } = (await res.json()) as { id: number }
  try {
    for (const guest of [first, second]) {
      const joined = await page.request.post(`/api/meetups/${id}/join`, auth(guest.token))
      expect(joined.ok(), await joined.text()).toBe(true)
    }

    // ---- 연 사람: 카드 → QR 창 (QR · 4자리 숫자 · 체크인 수) ----
    await loginAs(page, { name: host.name })
    await page.goto(`/meetups/${id}`)
    await expect(page.getByRole('heading', { name: '현장 체크인' })).toBeVisible()
    await page.getByRole('button', { name: 'QR 띄우기' }).click()
    const sheet = page.getByRole('dialog', { name: '현장 체크인' })
    await expect(sheet.getByRole('img', { name: '체크인 QR' }).locator('svg')).toBeVisible()
    await expect(sheet.getByText(/^\d{4}$/)).toBeVisible()
    await expect(sheet.getByText('1/3명 체크인')).toBeVisible() // 띄운 연 사람은 체크인된다
    const code = async () =>
      ((await (await page.request.get(`/api/meetups/${id}/checkin`, auth(host.token))).json()) as { code: string }).code

    // ---- 원우 1: 앱에서 숫자 넣기 (틀리면 알려 준다) ----
    const one = await newUser(browser, first.name)
    await closeFeedbackWhenShown(one.page)
    await one.page.goto(`/meetups/${id}`)
    const now = await code()
    await one.page.getByLabel('체크인 숫자 4자리').fill(now === '0000' ? '1111' : '0000')
    await one.page.getByRole('button', { name: '체크인', exact: true }).click()
    await expect(one.page.getByText('숫자가 맞지 않아요', { exact: false }).first()).toBeVisible()
    await one.page.getByLabel('체크인 숫자 4자리').fill(await code())
    await one.page.getByRole('button', { name: '체크인', exact: true }).click()
    await expect(one.page.getByText('2명이 왔어요', { exact: false })).toBeVisible()
    await one.close()

    // ---- 원우 2: 폰 카메라로 QR → 링크가 열리면 바로 체크인 ----
    const two = await newUser(browser, second.name)
    await closeFeedbackWhenShown(two.page)
    await two.page.goto(`/meetups/${id}/checkin?c=${await code()}`)
    await expect(two.page.getByText('즐거운 3교시 보내세요!')).toBeVisible()
    await two.page.getByRole('link', { name: '3교시 보기' }).click()
    await expect(two.page).toHaveURL(new RegExp(`/meetups/${id}$`))
    await expect(two.page.getByText('3명이 왔어요', { exact: false })).toBeVisible()
    await two.close()

    // 연 사람 창의 체크인 수도 따라 오른다 (3초마다 다시 읽는다)
    await expect(sheet.getByText('3/3명 체크인')).toBeVisible()
    expect(errors, '화면 오류').toEqual([])
  } finally {
    await page.request.post(`/api/meetups/${id}/cancel`, auth(host.token))
  }
})
