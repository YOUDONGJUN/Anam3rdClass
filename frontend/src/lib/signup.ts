/** 가입 마지막 단계의 칸 (입력 칸의 name 과 같다. 약관 동의만 id 가 agree-terms) */
export type SignupField = 'name' | 'cohort' | 'department' | 'password' | 'password-confirm' | 'agree'

const LABELS: Record<SignupField, string> = {
  name: '이름',
  cohort: '기수',
  department: '대학원·학과',
  password: '비밀번호',
  'password-confirm': '비밀번호 확인',
  agree: '약관 동의',
}

export interface SignupValues {
  name: string
  cohort: string
  departmentId: number | null
  agree: boolean
  /** 이메일로 시작했을 때만 (아니면 null) */
  password: string | null
  confirm: string | null
}

/**
 * 가입 버튼을 눌렀을 때 빠진 칸 (화면 위에서부터 차례로).
 * 버튼을 막아 두면 무엇이 빠졌는지 몰라 헤매서, 누르면 빠진 칸을 알려 주고 그 칸으로 데려간다
 */
export function signupMissing(v: SignupValues): SignupField[] {
  const missing: SignupField[] = []
  if (!v.name.trim()) missing.push('name')
  if (!v.departmentId) missing.push('department')
  if (!v.cohort) missing.push('cohort')
  if (v.password !== null) {
    if (!v.password) missing.push('password')
    if (!v.confirm) missing.push('password-confirm')
  }
  if (!v.agree) missing.push('agree')
  return missing
}

export function signupMissingText(missing: SignupField[]): string {
  // "·" 앞은 붙는 띄어쓰기: 줄이 "·"로 시작하지 않게
  return `아직 안 채운 칸이 있어요: ${missing.map((f) => LABELS[f]).join(' · ')}`
}

const FIELD_ERRORS: Record<SignupField, string> = {
  name: '이름을 적어 주세요',
  cohort: '기수를 골라 주세요',
  department: '대학원·학과를 골라 주세요',
  password: '비밀번호를 적어 주세요',
  'password-confirm': '비밀번호를 한 번 더 적어 주세요',
  agree: '약관에 동의해 주세요',
}

/** 빠진 칸 바로 아래에 띄우는 한 줄 (첫 칸으로 데려가도 무엇이 빠졌는지 그 자리에서 보이게) */
export function signupFieldError(field: SignupField): string {
  return FIELD_ERRORS[field]
}

/** 그 칸의 입력 요소를 찾는 선택자 */
export function signupFieldSelector(field: SignupField): string {
  return field === 'agree' ? '#agree-terms' : `[name="${field}"]`
}
