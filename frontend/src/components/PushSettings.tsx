import { Fragment, useEffect, useState } from 'react'
import { useLocation } from 'react-router'
import { BellOff, BellRing, Moon, Share } from 'lucide-react'
import { usePushSettings } from '../api/queries'
import type { PushType } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { isStaff } from '../lib/person'
import { enablePush, isApp, pushPermission, sendPushToken, type PushState } from '../lib/native'
import { disableWebPush, enableWebPush, isWebPushOn, webPushState, type WebPushState } from '../lib/webPush'
import { SERVICE } from '../lib/credit'
import { MeetupAlertFilterRow } from './MeetupAlertFilterRow'
import { Button } from './ui'
import { cardClass } from './styles'
import { useToast } from './toastContext'

/** staffHint: 교수·대학원장에게 보일 설명 (없으면 hint) */
const ITEMS: Array<{ type: PushType; label: string; hint: string; staffHint?: string }> = [
  { type: 'CHAT', label: '톡방 새 메시지', hint: '내 3교시 톡방에 새 메시지가 오면 (톡방마다 끌 수도 있어요)' },
  { type: 'MEMORY', label: '새 추억', hint: '함께한 3교시에 사진이 올라오면' },
  { type: 'JOIN', label: '내 3교시 참여·나감', hint: '내가 연 3교시에 누가 들어오거나 나가면' },
  { type: 'REACHED', label: '성사', hint: '참여한 3교시가 성사되면' },
  { type: 'DEADLINE', label: '모집 마감 30분 전', hint: '참여한 3교시에 아직 인원이 모자라면' },
  { type: 'REMINDER', label: '모임 1시간 · 10분 전', hint: '참여한 3교시가 성사됐으면 모이기 1시간 전과 10분 전에' },
  { type: 'CHANGED', label: '시간·장소 변경 · 취소', hint: '참여한 3교시가 바뀌거나 취소되면' },
  { type: 'SPOT', label: '빈자리', hint: '자리 나면 알림을 신청한 3교시에 자리가 나면' },
  { type: 'SETTLE', label: '정산', hint: '정산 요청·다시 알리기, 내가 계산한 정산이 끝나면' },
  { type: 'QUESTION', label: '질문 · 답', hint: '내가 연 3교시에 질문이 오거나, 내 질문에 답이 오면' },
  { type: 'SERIES', label: '정기 3교시', hint: '매주 여는 내 3교시의 이번 주 회차가 열리면' },
  { type: 'HAND', label: '오늘 한잔? 손들기', hint: '손든 원우가 다 모이거나, 손든 원우가 3교시를 열면' },
  { type: 'MET', label: '함께했던 원우의 새 3교시', hint: '한 번 모였던 원우가 3교시를 열면 (새 3교시 알림을 꺼도 받아요)' },
  { type: 'SCHOOL', label: '새 우리 학교 3교시', hint: '우리 학교 3교시가 열리면 (우리 기수만 3교시는 그 기수에게만)' },
  { type: 'FEDERATION', label: '새 연합 3교시', hint: '연합 3교시가 열리면' },
  { type: 'NOTICE', label: '새 공지', hint: '교수·대학원장이 올린 공지' },
  { type: 'REPORT', label: '신고', hint: '내가 한 신고를 처리하면', staffHint: '새 신고, 내가 한 신고의 처리 결과' },
]

/** 앱: 이 폰 알림 권한. 웹: 이 브라우저가 구독 중인지 */
type Permission = PushState | 'web-off' | 'web-ios' | 'web-denied'

function fromWeb(state: WebPushState, on: boolean): Permission {
  if (state === 'unsupported') return 'unavailable'
  if (state === 'ios-install') return 'web-ios'
  if (state === 'denied') return 'web-denied'
  return state === 'granted' && on ? 'granted' : 'web-off'
}

/** 알림 켜고 끄기: 앱은 이 폰, 웹은 이 브라우저(웹 푸시) */
export function PushSettings() {
  const { member, updateMember } = useAuth()
  const save = usePushSettings()
  const toast = useToast()
  const [permission, setPermission] = useState<Permission | null>(null)
  const [busy, setBusy] = useState(false)
  const { hash } = useLocation()
  // 앱인데 알림을 못 쓰면 보여 줄 게 없다. 웹은 못 받는 브라우저여도 왜 못 받는지 알려 준다
  const shown = member !== null && permission !== null && !(isApp && permission === 'unavailable')

  useEffect(() => {
    let alive = true
    const check: Promise<Permission> = isApp
      ? pushPermission()
      : isWebPushOn().then((on) => fromWeb(webPushState(), on))
    check.then((p) => alive && setPermission(p)).catch(() => alive && setPermission('unavailable'))
    return () => {
      alive = false
    }
  }, [])

  // "/me#push-settings" (알림함 톱니 · 알림 받기 안내): 권한을 확인한 뒤에야 칸이 생겨서 내 정보가 먼저 내려 주지 못한다
  useEffect(() => {
    if (hash === '#push-settings' && shown) document.getElementById('push-settings')?.scrollIntoView({ block: 'start' })
  }, [hash, shown])

  if (!member || !shown) return null
  if (permission === 'unavailable') {
    return (
      <section id="push-settings" className={`${cardClass} flex scroll-mt-20 flex-col gap-1 px-5 py-5`}>
        <h2 className="text-[17px] font-extrabold text-ink">알림</h2>
        <p className="text-sm leading-relaxed text-ink-3">
          이 브라우저로는 알림을 받을 수 없어요. 크롬 같은 기본 브라우저로 열면 받을 수 있어요. 알림함에는 늘 쌓여요.
        </p>
      </section>
    )
  }
  const off = new Set(member.pushOff)
  const staff = isStaff(member.role)

  /** 먼저 바꿔 보여 주고 저장한다. 실패하면 되돌린다 (서버가 느려도 스위치가 잠기지 않게) */
  function apply(next: Set<PushType>) {
    if (!member) return
    const before = member
    updateMember({ ...member, pushOff: [...next] })
    save.mutate([...next], {
      onSuccess: updateMember,
      onError: (e) => {
        updateMember(before)
        toast.show(e.message, 'error')
      },
    })
  }

  function toggle(type: PushType) {
    const next = new Set(off)
    if (next.has(type)) next.delete(type)
    else next.add(type)
    apply(next)
  }

  const allOff = ITEMS.every((item) => off.has(item.type))

  async function turnOn() {
    const state = await enablePush(sendPushToken).catch((): PushState => 'denied')
    setPermission(state)
    if (state === 'denied') toast.show(`휴대폰 설정 › 애플리케이션 › ${SERVICE} › 알림에서 켜 주세요`)
  }

  async function turnOnWeb() {
    setBusy(true)
    try {
      const state = await enableWebPush()
      setPermission(fromWeb(state, state === 'granted'))
      if (state === 'granted') toast.show('이 브라우저로 알림을 보내 드릴게요')
      else if (state === 'denied') toast.show('브라우저가 알림을 막았어요. 주소창 옆 자물쇠 › 알림에서 허용해 주세요')
    } catch {
      toast.show('알림을 켜지 못했어요. 잠시 후 다시 시도해 주세요', 'error')
    } finally {
      setBusy(false)
    }
  }

  async function turnOffWeb() {
    setBusy(true)
    await disableWebPush().catch(() => {})
    setBusy(false)
    setPermission('web-off')
    toast.show('이 브라우저로는 알림을 보내지 않아요. 알림함에는 계속 쌓여요')
  }

  if (permission === 'web-off' || permission === 'web-ios' || permission === 'web-denied') {
    return (
      <section id="push-settings" className={`${cardClass} flex scroll-mt-20 flex-col gap-3 px-5 py-5`}>
        <div>
          <h2 className="text-[17px] font-extrabold text-ink">알림</h2>
          <p className="mt-0.5 text-sm text-ink-3">
            성사 · 시간 변경 · 톡 · 새 3교시를 이 브라우저로 바로 알려 드려요. 알림함에는 늘 쌓여요.
          </p>
        </div>
        {permission === 'web-ios' ? (
          <div className="flex flex-col gap-2 rounded-xl bg-surface-2 px-4 py-4 text-[14px] leading-relaxed text-ink-2">
            <p className="flex items-center gap-2 text-[15px] font-semibold text-ink">
              <BellRing className="size-5 shrink-0 text-ink-3" aria-hidden />
              아이폰은 홈 화면에 추가하면 알림을 받아요
            </p>
            <ol className="list-decimal pl-5">
              <li>
                사파리 아래 <Share className="inline size-4 align-[-3px]" aria-label="공유" /> 공유 버튼 ›{' '}
                <b className="font-semibold text-ink">홈 화면에 추가</b>
              </li>
              <li>홈 화면의 {SERVICE}을 열고 내 정보에서 알림 켜기</li>
            </ol>
          </div>
        ) : permission === 'web-denied' ? (
          <p className="flex items-start gap-2 rounded-xl bg-surface-2 px-4 py-4 text-[14px] leading-snug text-ink-2">
            <BellOff className="mt-0.5 size-5 shrink-0 text-ink-3" aria-hidden />
            <span>브라우저가 알림을 막았어요. 주소창 옆 자물쇠(사이트 설정) › 알림을 허용으로 바꾼 뒤 새로고침해 주세요.</span>
          </p>
        ) : (
          <Button onClick={() => void turnOnWeb()} disabled={busy}>
            <BellRing className="size-5" aria-hidden />이 브라우저로 알림 받기
          </Button>
        )}
      </section>
    )
  }

  return (
    <section id="push-settings" className={`${cardClass} flex scroll-mt-20 flex-col gap-3 px-5 py-5`}>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-[17px] font-extrabold text-ink">알림</h2>
          <p className="mt-0.5 text-sm text-ink-3">
            {isApp ? '이 폰으로' : '앱 · 브라우저로'} 받을 알림을 골라요. 꺼도 알림함에는 남아요.
          </p>
        </div>
        {permission !== 'denied' && (
          <button
            type="button"
            className="hit shrink-0 text-sm font-semibold text-accent-ink underline underline-offset-2"
            onClick={() => apply(allOff ? new Set() : new Set(ITEMS.map((item) => item.type)))}
          >
            {allOff ? '모두 켜기' : '모두 끄기'}
          </button>
        )}
      </div>
      {permission === 'denied' ? (
        <div className="flex flex-col gap-3 rounded-xl bg-surface-2 px-4 py-4">
          <p className="flex items-center gap-2 text-[15px] font-semibold text-ink">
            <BellOff className="size-5 text-ink-3" aria-hidden />
            알림이 꺼져 있어요
          </p>
          <Button variant="secondary" onClick={() => void turnOn()}>
            알림 켜기
          </Button>
        </div>
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {ITEMS.map((item) => (
            <Fragment key={item.type}>
              <li>
                <label className="flex min-h-14 cursor-pointer items-center justify-between gap-4 py-2.5">
                  <span className="min-w-0">
                    <span className="block text-[15px] font-semibold text-ink">{item.label}</span>
                    <span className="block text-[13px] leading-snug text-ink-3">
                      {staff && item.staffHint ? item.staffHint : item.hint}
                    </span>
                  </span>
                  <input
                    type="checkbox"
                    role="switch"
                    checked={!off.has(item.type)}
                    onChange={() => toggle(item.type)}
                    className="size-6 shrink-0 accent-[var(--accent)]"
                  />
                </label>
              </li>
              {/* 새 3교시 알림(우리 학교 · 연합) 바로 아래: 둘 다 끄면 고를 것이 없다 */}
              {item.type === 'FEDERATION' && !(off.has('SCHOOL') && off.has('FEDERATION')) && (
                <li>
                  <MeetupAlertFilterRow />
                </li>
              )}
            </Fragment>
          ))}
        </ul>
      )}
      {permission !== 'denied' && (
        <p className="flex items-start gap-2 rounded-xl bg-surface-2 px-3.5 py-3 text-[13px] leading-snug text-ink-2">
          <Moon className="mt-0.5 size-4 shrink-0 text-ink-3" aria-hidden />
          <span>
            새 3교시·새 공지·정산 알림은 밤 12시~아침 8시에 쉬었다가 아침 8시에 보내요. 내 3교시 알림은 밤에도 바로 가요.
          </span>
        </p>
      )}
      {!isApp && permission === 'granted' && (
        <button
          type="button"
          className="hit self-start text-sm font-semibold text-ink-3 underline underline-offset-2"
          onClick={() => void turnOffWeb()}
          disabled={busy}
        >
          이 브라우저로는 알림 그만 받기
        </button>
      )}
    </section>
  )
}
