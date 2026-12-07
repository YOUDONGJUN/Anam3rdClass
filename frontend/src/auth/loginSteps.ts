import { startTransition, useCallback } from 'react'
import { useNavigate } from 'react-router'
import type { AuthStep } from '../api/types'
import { clearSignupProgress, saveSignupProgress, takeReturnPath } from '../lib/kakao'
import { useAuth } from './AuthContext'

/**
 * 로그인 끝: 내 정보 저장하고 원래 가려던 화면으로.
 * 로그인 상태와 화면 이동을 한 번에 바꾼다 — 따로 바뀌면 그 사이 가입 화면(GuestOnly)이 첫 화면으로 보내 버린다
 */
export function useFinishLogin() {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  return useCallback(
    (res: AuthStep) => {
      if (!res.token || !res.member) return
      const to = takeReturnPath()
      clearSignupProgress()
      const { token, member } = res
      startTransition(() => {
        signIn({ token, member })
        navigate(to, { replace: true })
      })
    },
    [signIn, navigate],
  )
}

/** 카카오 로그인 결과 (웹 콜백 · 앱 카카오톡 로그인 같이 쓴다): 가입한 원우면 로그인, 처음이면 가입 화면으로 */
export function useKakaoStep() {
  return useSocialStep('kakao')
}

/**
 * 아이폰 앱 Apple 로그인 결과: 카카오와 같다 (처음이면 학교 이메일 인증).
 * appleName: Apple 이 알려 준 이름 — 가입 화면에서 이름을 다시 묻지 않는다
 */
export function useAppleStep() {
  return useSocialStep('apple')
}

function useSocialStep(via: 'kakao' | 'apple') {
  const finish = useFinishLogin()
  const navigate = useNavigate()
  return useCallback(
    (res: AuthStep, appleName: string | null = null) => {
      if (res.step === 'DONE') {
        finish(res)
      } else if (res.signupToken) {
        saveSignupProgress({
          signupToken: res.signupToken,
          email: null,
          schoolId: null,
          schoolName: null,
          via,
          purpose: 'signup',
          ...(via === 'apple' ? { appleName } : {}),
        })
        navigate('/signup', { replace: true })
      }
    },
    [finish, navigate, via],
  )
}
