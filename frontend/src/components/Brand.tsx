import { Link } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { serviceTagline } from '../lib/credit'
import { useServiceName } from '../lib/useServiceName'

/**
 * 6호선 노선 배지처럼 생긴 "3" + 이름 (로그인하면 우리 학교 동네: 신촌3교시).
 * tight: 머리 오른쪽 단추가 많을 때(관리) 좁은 폰에서는 한 줄 소개를 숨긴다
 */
export function Brand({ subtitle = true, tight = false }: { subtitle?: boolean; tight?: boolean }) {
  const name = useServiceName()
  const { member } = useAuth()
  // 로그인하면 우리 학교 (파일럿은 학교 안에서 먼저). 연합은 "연합" 탭으로 보여 준다
  const tagline = serviceTagline(member?.school)
  return (
    <Link to="/" className="flex min-w-0 items-center gap-2.5 rounded-lg">
      <span className="flex size-8 shrink-0 items-center justify-center rounded-full bg-accent text-[17px] font-black text-on-accent shadow-[inset_0_-2px_0_rgb(0_0_0/0.12),0_2px_0_rgb(0_0_0/0.22)]">
        3
      </span>
      <span className="flex min-w-0 flex-col leading-none">
        <span className="whitespace-nowrap text-[17px] font-extrabold tracking-[-0.02em] text-on-board">{name}</span>
        {/* 두 줄로 꺾이지 않게 (좁으면 말줄임) */}
        {subtitle && (
          <span className={`mt-0.5 truncate text-[11px] leading-[1.25] font-medium text-on-board-2 ${tight ? 'max-[389px]:hidden' : ''}`}>{tagline}</span>
        )}
      </span>
    </Link>
  )
}
