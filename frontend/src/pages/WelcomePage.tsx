import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useLocation, useNavigate } from 'react-router'
import { EyeOff, Mail, MailCheck, ShieldCheck } from 'lucide-react'
import { api, ApiError } from '../api/client'
import { useAuthConfig, useDevMembers, useSignupOptions } from '../api/queries'
import type { AuthStep, DevMember } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { useAppleStep, useKakaoStep } from '../auth/loginSteps'
import { RoleTag } from '../components/PersonName'
import { ByCompany } from '../components/MadeBy'
import { SERVICE } from '../lib/credit'
import { SchoolBadge } from '../components/SchoolBadge'
import { Button, FormError, Spinner } from '../components/ui'
import { saveReturnPath, startKakaoLogin } from '../lib/kakao'
import { appInfo, appleSignIn, isApp, kakaoAppToken } from '../lib/native'
import { affiliation } from '../lib/person'
import { useSlowServer } from '../lib/hooks'
import { formatDate, formatTime } from '../lib/time'

/** 카카오 심볼 (말풍선) */
function KakaoSymbol() {
  return (
    <svg viewBox="0 0 24 24" className="size-5" aria-hidden>
      <path
        fill="currentColor"
        d="M12 3C6.48 3 2 6.5 2 10.82c0 2.78 1.86 5.22 4.66 6.6l-.95 3.48c-.08.3.26.54.52.37l4.13-2.74c.54.06 1.08.1 1.64.1 5.52 0 10-3.5 10-7.81C22 6.5 17.52 3 12 3Z"
      />
    </svg>
  )
}

/** Apple 로고 */
function AppleSymbol() {
  return (
    <svg viewBox="0 0 24 24" className="size-5" aria-hidden>
      <path
        fill="currentColor"
        d="M16.37 1.43c0 1.14-.49 2.27-1.18 3.08-.74.9-1.99 1.57-2.99 1.57-.12 0-.23-.02-.3-.03-.01-.06-.04-.22-.04-.39 0-1.15.57-2.27 1.21-2.98.8-.94 2.14-1.64 3.25-1.68.03.13.05.28.05.43Zm4.56 15.71c-.03.07-.46 1.58-1.52 3.12-.94 1.34-1.94 2.71-3.43 2.71-1.52 0-1.9-.88-3.63-.88-1.7 0-2.3.91-3.67.91-1.38 0-2.33-1.26-3.43-2.8-1.29-1.82-2.32-4.63-2.32-7.28 0-4.28 2.8-6.55 5.55-6.55 1.45 0 2.68.95 3.6.95.87 0 2.22-1.01 3.9-1.01.61 0 2.89.06 4.37 2.19-.13.09-2.38 1.37-2.38 4.19 0 3.26 2.85 4.42 2.96 4.45Z"
      />
    </svg>
  )
}

/** 아이폰 앱스토어 빌드만: Apple 로 로그인 (처음이면 카카오처럼 학교 이메일 인증) */
function AppleLoginButton({ from }: { from: string }) {
  const appleStep = useAppleStep()
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function login() {
    setError(null)
    setPending(true)
    saveReturnPath(from)
    try {
      const credential = await appleSignIn()
      if (!credential) {
        setPending(false) // 취소
        return
      }
      appleStep(await api<AuthStep>('/api/auth/apple', { method: 'POST', body: credential }))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Apple 로그인에 실패했어요. 다시 시도해 주세요')
      setPending(false)
    }
  }

  return (
    <div className="flex flex-col gap-3">
      <button
        type="button"
        disabled={pending}
        onClick={() => void login()}
        className="inline-flex h-13 w-full items-center justify-center gap-2 rounded-xl bg-apple text-base font-semibold text-on-apple transition-[filter,transform] select-none hover:brightness-90 active:scale-[0.98] disabled:opacity-50"
      >
        <AppleSymbol />
        {pending ? 'Apple 로그인 중…' : 'Apple로 계속하기'}
      </button>
      <FormError message={error} />
    </div>
  )
}

function KakaoLoginButton({ from }: { from: string }) {
  const config = useAuthConfig()
  const clientId = config.data?.kakaoClientId ?? null
  // 카카오톡 앱 로그인은 카카오 키를 넣고 빌드한 안드로이드 앱만. 아이폰 앱 등은 웹처럼 카카오 로그인 창으로 간다
  const info = useQuery({ queryKey: ['appInfo'], queryFn: appInfo, enabled: isApp, staleTime: Infinity })
  const nativeKakao = isApp && info.data?.kakaoAvailable === true
  const kakaoStep = useKakaoStep()
  const [leaving, setLeaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  /** 앱: 카카오톡 앱으로 로그인하고 받은 토큰을 서버에 넘긴다 (웹은 카카오 로그인 창으로 이동) */
  async function appLogin() {
    setError(null)
    setLeaving(true)
    saveReturnPath(from)
    try {
      const token = await kakaoAppToken()
      if (!token) {
        setLeaving(false) // 취소
        return
      }
      kakaoStep(await api<AuthStep>('/api/auth/kakao/app', { method: 'POST', body: { accessToken: token } }))
    } catch (e) {
      setError(e instanceof Error ? e.message : '카카오 로그인에 실패했어요. 다시 시도해 주세요')
      setLeaving(false)
    }
  }

  if (config.isPending || (isApp && info.isPending)) return <Spinner label="불러오는 중" />
  return (
    <div className="flex flex-col gap-3">
      {info.data?.appleAvailable && <AppleLoginButton from={from} />}
      <button
        type="button"
        disabled={(!nativeKakao && !clientId) || leaving}
        onClick={() => {
          if (nativeKakao) {
            void appLogin()
            return
          }
          if (!clientId) return
          setLeaving(true)
          startKakaoLogin(clientId, from)
        }}
        className="inline-flex h-13 w-full items-center justify-center gap-2 rounded-xl bg-kakao text-base font-semibold text-on-kakao transition-[filter,transform] select-none hover:brightness-95 active:scale-[0.98] disabled:opacity-50"
      >
        <KakaoSymbol />
        {leaving ? (nativeKakao ? '카카오 로그인 중…' : '카카오로 이동하는 중…') : '카카오로 시작하기'}
      </button>
      <Link
        to="/login/email"
        onClick={() => saveReturnPath(from)}
        className="inline-flex h-11 w-full items-center justify-center gap-1.5 rounded-xl text-[15px] font-semibold text-ink-2 transition-colors hover:bg-surface-2 hover:text-ink"
      >
        <Mail className="size-4" aria-hidden />
        이메일로 로그인 · 가입
      </Link>
      <FormError message={error} />
      {config.isError && <FormError message="서버에 연결하지 못했어요. 새로고침해 주세요" />}
      {config.data && !clientId && !nativeKakao &&
        (config.data.devLogin ? (
          // 로컬 개발 서버: 키 없이도 아래 개발용 로그인으로 들어갈 수 있다
          <p className="text-center text-[13px] text-ink-3">카카오 키가 없어서 아래 개발용 로그인을 써요</p>
        ) : (
          <FormError message="카카오 로그인 준비 중이에요. 관리자에게 알려 주세요" />
        ))}
    </div>
  )
}

/** 로컬 개발 서버에서만 보이는 샘플 계정 로그인 */
function DevLogin({ from }: { from: string }) {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const members = useDevMembers(true)
  const [error, setError] = useState<string | null>(null)
  const [pendingId, setPendingId] = useState<number | null>(null)

  async function login(m: DevMember) {
    setError(null)
    setPendingId(m.id)
    try {
      const res = await api<AuthStep>('/api/auth/dev/login', { method: 'POST', body: { memberId: m.id } })
      if (res.token && res.member) {
        signIn({ token: res.token, member: res.member })
        navigate(from, { replace: true })
      }
    } catch (e) {
      setError(e instanceof ApiError ? e.message : '로그인하지 못했어요')
      setPendingId(null)
    }
  }

  return (
    <section className="mt-6 rounded-2xl border border-dashed border-line-strong px-4 py-4">
      <p className="text-sm font-bold text-ink">개발용 로그인</p>
      <p className="mt-0.5 text-[13px] text-ink-3">로컬 서버 전용 · 샘플 계정</p>
      <div className="mt-3 flex flex-col gap-2">
        {(members.data ?? []).map((m) => (
          <Button
            key={m.id}
            variant="secondary"
            size="sm"
            loading={pendingId === m.id}
            onClick={() => login(m)}
            className="justify-start!"
          >
            <span className="font-bold">{m.name}</span>
            <SchoolBadge school={m.school} />
            {m.role !== 'USER' && <RoleTag role={m.role} />}
            <span className="text-ink-3">{affiliation(m.cohortLabel, m.departmentLabel)}</span>
          </Button>
        ))}
      </div>
      <div className="mt-3">
        <FormError message={error} />
      </div>
    </section>
  )
}

/** 카드 안 짧은 안내: 아이콘 + 한 줄 */
const PROMISES = [
  { Icon: MailCheck, text: '학교 메일로 한 번만 인증' },
  { Icon: EyeOff, text: <>이름은 <b className="font-semibold text-ink">유*준</b>처럼 가려져요</> },
  { Icon: ShieldCheck, text: 'IT연합회 원우만 들어와요' },
]

const STEPS = [
  { title: '3교시를 열어요', body: '시간·장소·인원만 정하면 끝' },
  { title: '사람이 모여요', body: '몇 명 모였는지 바로 보여요' },
  { title: '성사되면 공개', body: '참여자끼리 실명·단톡방 공개' },
]

/** 1~10은 "다섯"처럼 우리말로, 그 밖은 숫자로 */
function koreanCount(n: number): string {
  return ['', '한', '두', '세', '네', '다섯', '여섯', '일곱', '여덟', '아홉', '열'][n] ?? String(n)
}

/** 저절로 로그아웃된 까닭 (로그인 만료 · 이용 제한) */
function SignOutNotice() {
  const { notice, clearNotice } = useAuth()
  if (!notice) return null
  return (
    <p role="status" className="mb-4 flex items-start justify-between gap-3 rounded-xl bg-accent-soft px-4 py-3 text-sm font-semibold text-accent-ink">
      <span>{notice}</span>
      <button type="button" onClick={clearNotice} aria-label="닫기" className="hit shrink-0 text-accent-ink/70 hover:text-accent-ink">
        ✕
      </button>
    </p>
  )
}

interface MeetupPreview {
  id: number
  title: string
  meetAt: string
  participantCount: number
  minPeople: number | null
  maxPeople: number | null
  status: 'RECRUITING' | 'CONFIRMED' | 'FAILED' | 'DONE' | 'CANCELED'
  serviceName: string
}

/** 공유 링크로 처음 온 원우: 어떤 3교시에 초대받았는지 먼저 보여 준다 (제목 · 시간 · 인원만) */
function InvitedMeetup({ from }: { from: string }) {
  const id = from.match(/^\/meetups\/(\d+)/)?.[1]
  const { data } = useQuery({
    queryKey: ['meetupPreview', id],
    queryFn: () => api<MeetupPreview>(`/api/public/meetups/${id}/preview`),
    enabled: !!id,
    retry: false,
    staleTime: 60_000,
  })
  if (!data) return null
  const open = data.status === 'RECRUITING' || data.status === 'CONFIRMED'
  const count = `${data.participantCount}${data.maxPeople ? `/${data.maxPeople}` : ''}명`
  return (
    <div className="mb-4 rounded-2xl border border-line bg-surface px-4 py-3.5">
      <p className="text-[12px] font-bold text-accent-ink">{open ? '초대받은 3교시' : '이미 지난 3교시예요'}</p>
      <p className="mt-1 text-[17px] leading-snug font-extrabold break-keep text-ink [overflow-wrap:anywhere]">{data.title}</p>
      <p className="mt-1 text-sm text-ink-2">
        {formatDate(data.meetAt)} {formatTime(data.meetAt)} · {count}
        {data.status === 'CONFIRMED' ? ' · 성사!' : data.status === 'RECRUITING' && data.minPeople ? ` · ${data.minPeople}명이면 성사` : ''}
      </p>
      {open && <p className="mt-2 text-[13px] text-ink-3">학교 메일로 가입하면 바로 '나도 콜' 할 수 있어요</p>}
    </div>
  )
}

export function WelcomePage() {
  const slow = useSlowServer()
  const location = useLocation()
  const from = (location.state as { from?: string } | null)?.from ?? '/'
  const config = useAuthConfig()
  const options = useSignupOptions()
  const schools = options.data?.schools ?? []

  return (
    <div className="min-h-dvh bg-bg lg:grid lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
      {/* 역 이름판 — 모바일은 위, 데스크톱은 왼쪽 절반을 꽉 채운다 */}
      <section className="flex flex-col bg-board pt-[env(safe-area-inset-top)] text-on-board lg:sticky lg:top-0 lg:h-dvh">
        <div className="flex-1 px-6 pt-10 pb-8 sm:px-10 lg:flex lg:flex-col lg:justify-center lg:px-16 lg:pb-12">
          <p className="text-sm font-semibold text-on-board-2">IT연합회 대학원 번개</p>
          <h1 className="mt-2 text-[52px] leading-[0.95] font-black tracking-[-0.04em] sm:text-7xl xl:text-8xl">{SERVICE}</h1>
          <p className="mt-5 text-xl leading-snug font-bold lg:text-2xl">
            수업 끝나고,
            <br />
            한잔할 사람?
          </p>
          <div className="mt-12 hidden lg:block">
            <Steps onBoard />
          </div>
        </div>
        <div>
          <div className="h-3 bg-accent" aria-hidden />
          <div className="flex items-center justify-between px-6 py-3.5 text-sm font-semibold text-on-board-2 sm:px-10 lg:px-16">
            <span>← 1·2교시 · 수업</span>
            <span>귀가 · 막차 →</span>
          </div>
        </div>
      </section>

      {/* 로그인 */}
      <section className="flex flex-col px-4 pt-6 pb-10 sm:px-10 lg:min-h-dvh lg:justify-center lg:px-16 lg:py-12">
        <div className="mx-auto w-full max-w-sm">
          <SignOutNotice />
          <InvitedMeetup from={from} />
          {slow && <p className="mb-4 rounded-xl bg-surface-2 px-4 py-3 text-sm text-ink-2">서버를 깨우는 중이에요. 최대 1분 걸릴 수 있어요</p>}
          <div className="rounded-3xl border border-line bg-surface p-6 shadow-[0_12px_40px_-16px_rgb(0_0_0/0.18)] sm:p-7">
            <h2 className="text-xl font-extrabold tracking-[-0.02em] text-ink">
              {schools.length > 0 ? `${koreanCount(schools.length)} 학교` : 'IT연합회'} 대학원 원우끼리
            </h2>
            {schools.length > 0 && (
              <ul className="mt-3 grid grid-cols-3 gap-1.5 sm:flex sm:flex-wrap [&>li>*]:w-full [&>li>*]:justify-center" aria-label="함께하는 학교">
                {schools.map((s) => (
                  <li key={s.id}>
                    <SchoolBadge school={s} />
                  </li>
                ))}
              </ul>
            )}
            <div className="mt-6">
              <KakaoLoginButton from={from} />
            </div>
            <ul className="mt-5 flex flex-col gap-2.5 border-t border-line pt-5">
              {PROMISES.map(({ Icon, text }, i) => (
                <li key={i} className="flex items-center gap-3 text-[15px] text-ink-2">
                  <span className="flex size-8 shrink-0 items-center justify-center rounded-full bg-surface-2 text-ink-3">
                    <Icon className="size-4" aria-hidden />
                  </span>
                  <span>{text}</span>
                </li>
              ))}
            </ul>
            {config.data?.devLogin && <DevLogin from={from} />}
          </div>

          <div className="mt-10 px-2 lg:hidden">
            <Steps />
          </div>

          <div className="mt-10 flex flex-col items-center gap-1 px-2 text-center text-xs leading-relaxed text-ink-3">
            <ByCompany />
            <p>학생들이 만든 비공식 커뮤니티예요</p>
            <p>
              <Link to="/terms" className="underline underline-offset-4 hover:text-ink">
                이용약관
              </Link>
              {' · '}
              <Link to="/privacy" className="underline underline-offset-4 hover:text-ink">
                개인정보 처리방침
              </Link>
            </p>
          </div>
        </div>
      </section>
    </div>
  )
}

/** 3단계를 노선도처럼. onBoard 면 안내판(진한 바탕) 위 색 */
function Steps({ onBoard = false }: { onBoard?: boolean }) {
  const title = onBoard ? 'text-on-board' : 'text-ink'
  const body = onBoard ? 'text-on-board-2' : 'text-ink-2'
  const ring = onBoard ? 'var(--board)' : 'var(--bg)'
  return (
    <ol>
      {STEPS.map((s, i) => {
        const last = i === STEPS.length - 1
        return (
          <li key={s.title} className="relative flex gap-4 pb-7 last:pb-0">
            {!last && (
              // 역(24px) 중심 12px 에 4px 선의 가운데를 맞춘다
              <span aria-hidden className="absolute top-3 left-2.5 h-full w-1 bg-accent" />
            )}
            <span
              aria-hidden
              className={`relative z-10 mt-0.5 size-6 shrink-0 rounded-full border-4 ${last ? 'border-ok' : 'border-accent bg-accent'}`}
              style={last ? { backgroundColor: ring, boxShadow: `inset 0 0 0 3px ${ring}, inset 0 0 0 10px var(--ok)` } : undefined}
            />
            <div className="min-w-0">
              <p className={`font-bold ${title}`}>{s.title}</p>
              <p className={`mt-0.5 text-[15px] ${body}`}>{s.body}</p>
            </div>
          </li>
        )
      })}
    </ol>
  )
}
