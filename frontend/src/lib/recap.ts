import type { AlertDay, Recap } from '../api/types'
import { CATEGORY } from './meetup'

const WEEKDAY: Record<AlertDay, string> = {
  MONDAY: '월요일',
  TUESDAY: '화요일',
  WEDNESDAY: '수요일',
  THURSDAY: '목요일',
  FRIDAY: '금요일',
  SATURDAY: '토요일',
  SUNDAY: '일요일',
}

export function weekdayLabel(day: AlertDay | null): string | null {
  return day ? WEEKDAY[day] : null
}

export function categoryLabel(recap: Recap): string | null {
  return recap.topCategory ? CATEGORY[recap.topCategory].label : null
}

/** "지금까지" 는 그대로, 학기는 "2026년 2학기" */
export function periodLabel(recap: Recap): string {
  return recap.periods.find((p) => p.key === recap.period)?.label ?? '지금까지'
}

/** 첫 3교시가 며칠 전이었는지 (오늘이면 0) */
export function daysSince(iso: string, now: Date = new Date()): number {
  return Math.max(0, Math.floor((now.getTime() - new Date(iso).getTime()) / 86_400_000))
}

/** 공유 이미지에 들어갈 줄: 숫자와 가게만, 다른 원우 이름은 넣지 않는다 */
export function cardFacts(recap: Recap): Array<{ label: string; value: string }> {
  const facts: Array<{ label: string; value: string }> = []
  const weekday = weekdayLabel(recap.topWeekday)
  const category = categoryLabel(recap)
  if (weekday) facts.push({ label: '많이 모인 요일', value: weekday })
  if (category) facts.push({ label: '많이 마신 것', value: category })
  return facts
}

interface CardColors {
  board: string
  band: string
  onBoard: string
  onBoard2: string
  line: string
  /** 강조 (번 · 순위 · 맨 위 줄): 학교 색이 바탕과 같으면 글자색으로 */
  mark: string
}

/** CSS 색 → [r, g, b] (캔버스에 한 점 칠해서 읽는다) */
function rgbOf(color: string): [number, number, number] {
  const c = document.createElement('canvas')
  c.width = c.height = 1
  const ctx = c.getContext('2d')
  if (!ctx) return [0, 0, 0]
  ctx.fillStyle = color
  ctx.fillRect(0, 0, 1, 1)
  const [r, g, b] = ctx.getImageData(0, 0, 1, 1).data
  return [r, g, b]
}

function luminance([r, g, b]: [number, number, number]): number {
  const ch = (v: number) => {
    const s = v / 255
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4
  }
  return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)
}

/** WCAG 대비 (1~21) */
export function contrast(a: [number, number, number], b: [number, number, number]): number {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x)
  return (hi + 0.05) / (lo + 0.05)
}

function themeColors(): CardColors {
  const css = getComputedStyle(document.documentElement)
  const read = (name: string, fallback: string) => css.getPropertyValue(name).trim() || fallback
  const board = read('--board', '#1b2533')
  const onBoard = read('--on-board', '#f6f4ef')
  const accent = read('--accent', '#d3843a')
  return {
    board,
    band: read('--board-2', '#253246'),
    onBoard,
    onBoard2: read('--on-board-2', '#b3bdca'),
    line: read('--board-line', '#34435a'),
    mark: contrast(rgbOf(accent), rgbOf(board)) >= 3 ? accent : onBoard,
  }
}

const W = 1080
const H = 1350
const PAD = 88
const FONT = "'Pretendard Variable', Pretendard, system-ui, sans-serif"

/** 긴 가게 이름은 칸에 맞게 줄이고 … 를 붙인다 */
function fit(ctx: CanvasRenderingContext2D, text: string, max: number): string {
  if (ctx.measureText(text).width <= max) return text
  let s = text
  while (s.length > 1 && ctx.measureText(`${s}…`).width > max) s = s.slice(0, -1)
  return `${s.trimEnd()}…`
}

/**
 * 돌아보기 공유 이미지 (1080×1350, 인스타 세로 비율). 학교 색으로 칠하고
 * 숫자 · 자주 간 가게 · 요일 · 술만 넣는다. 함께한 원우 이름은 넣지 않는다.
 */
export async function drawRecapCard(recap: Recap, brand: { serviceName: string; tagline: string }): Promise<Blob> {
  const { serviceName, tagline } = brand
  await document.fonts?.ready
  const c = themeColors()
  const canvas = document.createElement('canvas')
  canvas.width = W
  canvas.height = H
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('이미지를 만들지 못했어요')
  ctx.textBaseline = 'alphabetic'

  ctx.fillStyle = c.board
  ctx.fillRect(0, 0, W, H)

  // 머리: 서비스 이름 · 기간
  ctx.fillStyle = c.mark
  ctx.fillRect(PAD, PAD, 56, 10)
  ctx.fillStyle = c.onBoard
  ctx.font = `800 44px ${FONT}`
  ctx.fillText(serviceName, PAD, PAD + 82)
  ctx.fillStyle = c.onBoard2
  ctx.font = `600 36px ${FONT}`
  ctx.fillText(`${periodLabel(recap)} 돌아보기`, PAD, PAD + 134)

  // 큰 숫자
  ctx.fillStyle = c.onBoard2
  ctx.font = `700 40px ${FONT}`
  ctx.fillText('함께한 3교시', PAD, 330)
  ctx.fillStyle = c.onBoard
  ctx.font = `900 260px ${FONT}`
  const big = String(recap.meetups)
  ctx.fillText(big, PAD - 10, 540)
  const bigWidth = ctx.measureText(big).width
  ctx.fillStyle = c.mark
  ctx.font = `800 96px ${FONT}`
  ctx.fillText('번', PAD + bigWidth + 4, 540)

  // 숫자 세 칸
  const stats = [
    { label: '연 3교시', value: `${recap.hosted}번` },
    { label: '함께한 원우', value: `${recap.people}명` },
    { label: '가 본 가게', value: `${recap.places}곳` },
  ]
  const colW = (W - PAD * 2) / 3
  ctx.fillStyle = c.line
  ctx.fillRect(PAD, 600, W - PAD * 2, 2)
  stats.forEach((s, i) => {
    const x = PAD + colW * i
    ctx.fillStyle = c.onBoard2
    ctx.font = `600 32px ${FONT}`
    ctx.fillText(s.label, x, 662)
    ctx.fillStyle = c.onBoard
    ctx.font = `800 64px ${FONT}`
    ctx.fillText(s.value, x, 740)
  })
  ctx.fillStyle = c.line
  ctx.fillRect(PAD, 784, W - PAD * 2, 2)

  // 자주 간 가게 · 요일 · 술
  let y = 860
  if (recap.topPlaces.length > 0) {
    ctx.fillStyle = c.onBoard2
    ctx.font = `600 32px ${FONT}`
    ctx.fillText('자주 간 가게', PAD, y)
    y += 58
    recap.topPlaces.forEach((p, i) => {
      ctx.fillStyle = c.mark
      ctx.font = `800 40px ${FONT}`
      ctx.fillText(String(i + 1), PAD, y)
      ctx.fillStyle = c.onBoard
      ctx.font = `700 40px ${FONT}`
      const count = `${p.count}번`
      const countW = ctx.measureText(count).width
      ctx.fillText(fit(ctx, p.name, W - PAD * 2 - 60 - countW - 24), PAD + 60, y)
      ctx.fillStyle = c.onBoard2
      ctx.fillText(count, W - PAD - countW, y)
      y += 56
    })
    y += 18
  }
  const facts = cardFacts(recap)
  if (facts.length > 0 && y + 56 < H - 140) {
    const factW = (W - PAD * 2) / facts.length
    facts.forEach((f, i) => {
      const x = PAD + factW * i
      ctx.fillStyle = c.onBoard2
      ctx.font = `600 32px ${FONT}`
      ctx.fillText(f.label, x, y)
      ctx.fillStyle = c.onBoard
      ctx.font = `800 44px ${FONT}`
      ctx.fillText(fit(ctx, f.value, factW - 24), x, y + 56)
    })
  }

  // 바닥 띠
  ctx.fillStyle = c.band
  ctx.fillRect(0, H - 96, W, 96)
  ctx.fillStyle = c.onBoard
  ctx.font = `800 36px ${FONT}`
  ctx.fillText(serviceName, PAD, H - 36)
  ctx.font = `600 32px ${FONT}`
  ctx.fillText(tagline, W - PAD - ctx.measureText(tagline).width, H - 36)

  return new Promise((resolve, reject) =>
    canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('이미지를 만들지 못했어요'))), 'image/png'),
  )
}
