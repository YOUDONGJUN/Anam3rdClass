import { expect, test } from '@playwright/test'
import { expectNoOverflow, loginAs, watchErrors } from './helpers'

// 좌우 공백 막기: 폰 폭마다 화면이 옆으로 밀리지 않는지, 보안 머리글(CSP)이 화면을 막지 않는지
const WIDTHS = [320, 360, 390, 414]

async function sweep(page: import('@playwright/test').Page, paths: string[]) {
  const errors = watchErrors(page)
  for (const path of paths) {
    for (const width of WIDTHS) {
      await page.setViewportSize({ width, height: 800 })
      await page.goto(path)
      await page.waitForLoadState('load')
      await page.waitForTimeout(700)
      await expectNoOverflow(page, `${path} @${width}`)
    }
  }
  expect(errors, '화면 오류 · CSP 차단').toEqual([])
}

test('로그인 전 화면', async ({ page }) => {
  await sweep(page, ['/welcome', '/terms', '/privacy', '/login/email'])
})

test('원우 화면', async ({ page }) => {
  const { token } = await loginAs(page, { name: '김고대' })
  const mine = (await (
    await page.request.get('/api/me/meetups', { headers: { Authorization: `Bearer ${token}` } })
  ).json()) as Array<{ id: number }>
  const paths = ['/', '/?board=all', '/?scope=past', '/meetups/new', '/my-meetups', '/memories', '/notices', '/notifications', '/ranking', '/me']
  for (const m of mine.slice(0, 2)) paths.push(`/meetups/${m.id}`, `/meetups/${m.id}/chat`)
  await sweep(page, paths)
})

test('대학원장 관리 화면', async ({ page }) => {
  await loginAs(page, { role: 'OWNER' })
  await sweep(page, ['/admin', '/admin?tab=members', '/admin?tab=reports', '/admin?tab=schools', '/admin?tab=stats', '/admin?tab=errors'])
})

test('긴 링크가 있는 톡방도 옆으로 밀리지 않는다', async ({ page }) => {
  const { token } = await loginAs(page, { name: '김고대' })
  const H = { Authorization: `Bearer ${token}` }
  const mine = (await (await page.request.get('/api/me/meetups', { headers: H })).json()) as Array<{ id: number; status: string }>
  const room = mine.find((m) => m.status !== 'CANCELED')
  test.skip(!room, '샘플에 톡방이 없어요')
  const long = `https://example.com/${'verylongpathsegment'.repeat(8)}?q=${'x'.repeat(40)} ${'Supercalifragilistic'.repeat(4)}`
  await page.request.post(`/api/meetups/${room!.id}/chat`, { headers: H, data: { body: long } })
  for (const width of [320, 390]) {
    await page.setViewportSize({ width, height: 800 })
    await page.goto(`/meetups/${room!.id}/chat`)
    await expect(page.getByText('verylongpathsegment', { exact: false }).last()).toBeVisible()
    await expectNoOverflow(page, `톡방 @${width}`)
    // 톡방 목록도 옆으로 밀 수 없다
    const sideways = await page.evaluate(() => {
      const list = [...document.querySelectorAll('div')].find((d) => getComputedStyle(d).overflowY === 'auto' && d.scrollHeight > d.clientHeight)
      return list ? list.scrollWidth - list.clientWidth : 0
    })
    expect(sideways).toBeLessThanOrEqual(0)
  }
})
