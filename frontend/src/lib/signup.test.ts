import { describe, expect, it } from 'vitest'
import { signupFieldError, signupFieldSelector, signupMissing, signupMissingText } from './signup'

const filled = { name: '김고대', cohort: '61', departmentId: 3, agree: true, password: null, confirm: null }

describe('가입 버튼: 빠진 칸 알려 주기', () => {
  it('다 채웠으면 없다', () => {
    expect(signupMissing(filled)).toEqual([])
    expect(signupMissing({ ...filled, password: 'abcd1234', confirm: 'abcd1234' })).toEqual([])
  })
  it('화면 위에서부터 차례로 (빈칸 이름은 공백만이어도 빠진 것)', () => {
    expect(signupMissing({ name: '  ', cohort: '', departmentId: null, agree: false, password: null, confirm: null })).toEqual([
      'name',
      'department',
      'cohort',
      'agree',
    ])
  })
  it('이메일로 시작했을 때만 비밀번호를 본다', () => {
    expect(signupMissing({ ...filled, password: '', confirm: '' })).toEqual(['password', 'password-confirm'])
    expect(signupMissing({ ...filled, password: 'abcd1234', confirm: '' })).toEqual(['password-confirm'])
  })
  it('안내 문구와 칸 찾기', () => {
    expect(signupMissingText(['cohort', 'agree'])).toBe('아직 안 채운 칸이 있어요: 기수 · 약관 동의')
    expect(signupFieldSelector('department')).toBe('[name="department"]')
    expect(signupFieldSelector('agree')).toBe('#agree-terms')
  })
  it('칸 아래 한 줄: 무엇을 하면 되는지', () => {
    expect(signupFieldError('cohort')).toBe('기수를 골라 주세요')
    expect(signupFieldError('password-confirm')).toBe('비밀번호를 한 번 더 적어 주세요')
  })
})
