import { describe, expect, it } from 'vitest'
import { parseConfirmText } from './confirmContext'

describe('예전 확인 글 → 확인 창', () => {
  it('첫 문단은 제목, 그 아래는 한 줄씩 (• 는 뗀다)', () => {
    expect(parseConfirmText('이 추억을 지울까요?\n\n• 사진도 함께 지워지고\n• 되돌릴 수 없어요')).toEqual({
      title: '이 추억을 지울까요?',
      body: ['사진도 함께 지워지고', '되돌릴 수 없어요'],
    })
  })
  it('문단이 여럿이어도 줄로 모은다 (빈 줄은 뺀다)', () => {
    expect(parseConfirmText('정말 할까요?\n\n• 하나\n\n같은 메일로 다시 가입할 수 있어요.')).toEqual({
      title: '정말 할까요?',
      body: ['하나', '같은 메일로 다시 가입할 수 있어요.'],
    })
  })
  it('본문이 없으면 제목만', () => {
    expect(parseConfirmText('이 질문을 지울까요?')).toEqual({ title: '이 질문을 지울까요?', body: [] })
  })
})
