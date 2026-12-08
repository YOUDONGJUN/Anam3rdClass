import { expect, type APIRequestContext, type Browser, type Page } from '@playwright/test'

interface DevMember {
  id: number
  name: string
  role: 'USER' | 'MANAGER' | 'OWNER'
  school: { code: string } | null
}

/** 개발용 로그인: 샘플 회원 이름(또는 직책)으로 토큰을 받아, 화면을 열 때마다 미리 넣어 둔다 */
export async function loginAs(page: Page, who: { name?: string; role?: DevMember['role'] }) {
  const members = (await (await page.request.get('/api/auth/dev/members')).json()) as DevMember[]
  const m = members.find((x) => (who.name ? x.name === who.name : x.role === who.role))
  if (!m) throw new Error(`샘플 회원이 없어요: ${JSON.stringify(who)}`)
  const res = await page.request.post('/api/auth/dev/login', { data: { memberId: m.id } })
  const { token } = (await res.json()) as { token: string }
  await page.addInitScript((t) => {
    try {
      localStorage.setItem('anam3.token', t)
    } catch {
      // 저장이 막힌 브라우저
    }
  }, token)
  return { token, member: m }
}

/**
 * 확인 창이 뜨면 언제든 '네' 쪽을 누른다: 앱 안 확인 창(ConfirmProvider)과, 나가기 확인 같은 브라우저 기본 창.
 * 예전에 page.on('dialog', accept) 로 모두 받아들이던 것과 같다
 */
export async function acceptConfirms(page: Page) {
  page.on('dialog', (d) => void d.accept())
  await page.addLocatorHandler(page.locator('dialog[open][data-confirm]'), async (dialog) => {
    await dialog.locator('[data-confirm-ok]').click()
  })
}

/** 새 브라우저 창(다른 사람)으로 로그인 */
export async function newUser(browser: Browser, name: string) {
  const context = await browser.newContext({ baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8080' })
  const page = await context.newPage()
  const { token } = await loginAs(page, { name })
  return { page, token, close: () => context.close() }
}

/** 화면을 그리다 난 오류 · 보안 머리글(CSP)이 막은 것만 모은다 (서버가 4xx 로 답한 요청 줄은 뺀다) */
export function watchErrors(page: Page) {
  const errors: string[] = []
  page.on('pageerror', (e) => errors.push(`pageerror: ${e.message}`))
  page.on('console', (m) => {
    const text = m.text()
    if (/Content Security Policy|Refused to (load|execute|connect|apply)/i.test(text)) errors.push(`CSP: ${text}`)
    else if (m.type() === 'error' && !/Failed to load resource|status of 4\d\d/i.test(text)) errors.push(text)
  })
  return errors
}

/** 화면보다 넓어져 옆으로 밀리게 만드는 요소 (가로 스크롤 영역 안에 있는 것은 괜찮다) */
export async function horizontalOverflow(page: Page) {
  return page.evaluate(() => {
    const W = document.documentElement.clientWidth
    const clipped = (el: Element) => {
      for (let p = el.parentElement; p && p !== document.documentElement; p = p.parentElement) {
        const cs = getComputedStyle(p)
        if (['auto', 'scroll', 'hidden', 'clip'].includes(cs.overflowX)) {
          const r = p.getBoundingClientRect()
          if (r.right <= W + 1 && r.left >= -1) return true
        }
      }
      return false
    }
    const out: string[] = []
    for (const el of document.querySelectorAll('body *')) {
      const r = el.getBoundingClientRect()
      if (r.width === 0 || r.height === 0) continue
      if (r.right <= W + 1 && r.left >= -1) continue
      if (clipped(el)) continue
      out.push(`${el.tagName.toLowerCase()}.${String(el.getAttribute('class') ?? '').slice(0, 80)} (${Math.round(r.left)}~${Math.round(r.right)} / ${W})`)
    }
    return { scrollWidth: document.documentElement.scrollWidth, width: W, offenders: out.slice(0, 5) }
  })
}

export async function expectNoOverflow(page: Page, label: string) {
  const o = await horizontalOverflow(page)
  expect(o.offenders, `${label}: 화면 밖으로 넘친 요소`).toEqual([])
  expect(o.scrollWidth, `${label}: 가로 스크롤`).toBeLessThanOrEqual(o.width)
}

/** 한국 시간 "YYYY-MM-DDTHH:mm" (datetime-local 칸) — 오늘부터 days 뒤 hh:mm */
export function kstInput(days: number, hh: number, mm: number) {
  const kst = new Date(Date.now() + 9 * 3600_000 + days * 86_400_000)
  const y = kst.getUTCFullYear()
  const mo = String(kst.getUTCMonth() + 1).padStart(2, '0')
  const d = String(kst.getUTCDate()).padStart(2, '0')
  return `${y}-${mo}-${d}T${String(hh).padStart(2, '0')}:${String(mm).padStart(2, '0')}`
}

/** 두 사람 모두 3교시가 없는 날 (같은 서버에서 다시 돌려도 시간이 겹치지 않게) */
export async function freeDay(request: APIRequestContext, tokens: string[]) {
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

/** "어제 3교시 후기" 창은 늦게 뜰 수 있다 · 성사되면 이름 공개 창이 뜬다 — 뜨면 언제든 닫는다 */
export async function closeFeedbackWhenShown(page: Page) {
  await page.addLocatorHandler(page.locator('dialog[open][aria-labelledby="feedback-title"]'), async (sheet) => {
    await sheet.getByRole('button', { name: '닫기' }).first().click()
  })
  await page.addLocatorHandler(page.locator('dialog[open][aria-labelledby="reveal-title"]'), async (reveal) => {
    await reveal.getByRole('button', { name: '닫기' }).click()
  })
}
