import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Check, Link as LinkIcon, Share2 } from 'lucide-react'
import { useAuthConfig } from '../api/queries'
import type { MeetupAudience, MeetupDetail } from '../api/types'
import { copyText } from '../lib/clipboard'
import { kakaoWay, loadKakaoSdk, sendKakaoWeb } from '../lib/kakaoShare'
import { appInfo, isApp, kakaoShareInApp, shareLink } from '../lib/native'
import { kakaoFeed, meetupShare, shortUrl } from '../lib/share'
import { useServiceName } from '../lib/useServiceName'
import { BottomSheet } from './BottomSheet'
import { KakaoSymbol } from './KakaoSymbol'
import { buttonClass } from './styles'
import { useToast } from './toastContext'

/** created: 3교시를 연 직후 한 번 · share: 상세의 "공유" */
export type ShareSheetMode = 'created' | 'share'

const LEAD: Record<MeetupAudience, string> = {
  SCHOOL: '단톡방에 알리면 원우들이 링크로 바로 들어와요.',
  COHORT: '우리 기수 단톡방에 알리면 원우들이 링크로 바로 들어와요.',
  ALL: '연합 단톡방에 알리면 원우들이 링크로 바로 들어와요.',
}

const KAKAO_FAILED = '카카오톡을 열지 못했어요. 링크 복사로 보내 주세요'

/**
 * 3교시 알리기: 카카오톡으로 보내기(카톡의 친구 · 채팅방 고르기가 바로 뜬다) · 링크 복사 · 다른 앱으로(폰 공유 창).
 * 카카오톡으로 보내기를 못 쓰는 곳(아이폰 앱 · 예전 앱 · 키 없음)은 공유 창이 대신한다 — 그 안에 카카오톡이 있다
 */
export function ShareSheet({ m, mode, onClose }: { m: MeetupDetail; mode: ShareSheetMode; onClose: () => void }) {
  const brand = useServiceName()
  const toast = useToast()
  const config = useAuthConfig()
  const info = useQuery({ queryKey: ['appInfo'], queryFn: appInfo, enabled: isApp, staleTime: Infinity })
  const jsKey = config.data?.kakaoJsKey ?? null
  const way = kakaoWay({ isApp, appShare: info.data?.kakaoShareAvailable === true, jsKey })
  // 연 때의 글로 고정 (보는 사이 마감이 지나도 미리보기와 보내는 글이 같게)
  const [openedAt] = useState(() => new Date())
  const share = meetupShare(m, brand, window.location.origin, openedAt)
  const canSystemShare = isApp || typeof navigator.share === 'function'
  const [copied, setCopied] = useState(false)
  /** 하나라도 보냈으면 "나중에 할게요" 대신 "완료" */
  const [acted, setActed] = useState(false)
  const [sending, setSending] = useState(false)

  // 웹: 창이 열리면 SDK 를 미리 불러 둔다 — 누르는 즉시 카카오 창을 띄워야 PC 브라우저가 팝업을 막지 않는다
  useEffect(() => {
    if (way === 'web' && jsKey) loadKakaoSdk(jsKey).catch(() => {})
  }, [way, jsKey])

  useEffect(() => {
    if (!copied) return
    const timer = window.setTimeout(() => setCopied(false), 2000)
    return () => window.clearTimeout(timer)
  }, [copied])

  async function copy() {
    if (await copyText(share.text)) {
      setCopied(true)
      setActed(true)
    } else {
      window.prompt('아래 링크를 복사해 주세요', share.url)
    }
  }

  async function systemShare() {
    const result = await shareLink(share.title, share.lines.join('\n'), share.url)
    if (result === 'shared') setActed(true)
    else if (result === 'copied') {
      setCopied(true)
      setActed(true)
    } else if (result === 'failed') window.prompt('아래 링크를 복사해 주세요', share.url)
  }

  async function sendKakao() {
    if (sending) return
    const feed = kakaoFeed(share, window.location.origin)
    if (way === 'app') {
      setSending(true)
      try {
        if ((await kakaoShareInApp(feed)) === 'shared') setActed(true)
        else await systemShare() // 카카오톡이 없는 폰
      } catch {
        toast.show(KAKAO_FAILED, 'error')
      } finally {
        setSending(false)
      }
      return
    }
    if (way === 'web' && jsKey) {
      try {
        sendKakaoWeb(await loadKakaoSdk(jsKey), feed)
        setActed(true)
      } catch {
        toast.show(KAKAO_FAILED, 'error')
      }
    }
  }

  return (
    <BottomSheet
      title={mode === 'created' ? '3교시를 열었어요!' : '단톡방에 알리기'}
      onClose={onClose}
      footer={
        <div className="flex flex-col gap-2.5">
          {way && (
            <button
              type="button"
              onClick={() => void sendKakao()}
              disabled={sending}
              aria-busy={sending || undefined}
              className="inline-flex h-13 w-full items-center justify-center gap-2 rounded-xl bg-kakao text-base font-semibold text-on-kakao transition-[filter,transform] select-none hover:brightness-95 active:scale-[0.98] disabled:opacity-50"
            >
              <KakaoSymbol />
              카카오톡으로 보내기
            </button>
          )}
          <div className={canSystemShare ? 'grid grid-cols-2 gap-2.5' : 'flex'}>
            <button
              type="button"
              onClick={() => void copy()}
              className={buttonClass('secondary', 'lg', `w-full px-3 ${copied ? 'text-ok-ink' : ''}`)}
            >
              {copied ? (
                <Check className="size-5" strokeWidth={2.4} aria-hidden />
              ) : (
                <LinkIcon className="size-5" aria-hidden />
              )}
              {copied ? '복사했어요' : '링크 복사'}
            </button>
            {canSystemShare && (
              <button
                type="button"
                onClick={() => void systemShare()}
                className={buttonClass('secondary', 'lg', 'w-full px-3')}
              >
                <Share2 className="size-5" aria-hidden />
                {/* 카카오톡 버튼이 없으면 이 공유 창이 카카오톡으로 보내는 길이다 */}
                {way ? '다른 앱으로' : '공유하기'}
              </button>
            )}
          </div>
          {mode === 'created' && (
            <button type="button" onClick={onClose} className={buttonClass('ghost', 'md', 'w-full')}>
              {acted ? '완료' : '나중에 할게요'}
            </button>
          )}
          <p className="sr-only" aria-live="polite">
            {copied ? '복사했어요. 단톡방에 붙여 넣어 보세요' : ''}
          </p>
        </div>
      }
    >
      <div className="flex flex-col gap-3">
        <p className="text-[15px] leading-relaxed text-ink-2">{LEAD[m.audience]}</p>
        <div className="rounded-xl bg-surface-2 px-3.5 py-3">
          <p className="text-[13px] font-semibold text-ink-3">보낼 내용</p>
          <p className="mt-1 text-[15px] leading-relaxed font-semibold [overflow-wrap:anywhere] text-ink">
            {share.lines[0]}
          </p>
          {share.lines.slice(1).map((line) => (
            <p key={line} className="text-[14px] leading-relaxed [overflow-wrap:anywhere] text-ink-2">
              {line}
            </p>
          ))}
          <p className="mt-1 truncate text-[13px] text-ink-3">{shortUrl(share.url)}</p>
        </div>
      </div>
    </BottomSheet>
  )
}
