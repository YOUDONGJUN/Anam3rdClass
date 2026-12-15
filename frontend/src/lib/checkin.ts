/** 폰 카메라로 QR을 찍으면 여는 주소 (앱이 깔린 안드로이드는 앱으로 열린다) */
export function checkinLink(origin: string, meetupId: number, code: string): string {
  return `${origin}/meetups/${meetupId}/checkin?c=${code}`
}

/** 링크의 숫자: 4자리 숫자만 (아니면 null) */
export function linkCode(raw: string | null): string | null {
  const c = raw?.trim() ?? ''
  return /^\d{4}$/.test(c) ? c : null
}
