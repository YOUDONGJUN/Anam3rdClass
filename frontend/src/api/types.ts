// 백엔드 응답 타입. backend/src/main/java/com/anam3/**/…Dtos.java 와 짝을 맞춘다.

/** 원우(USER) · 교수(MANAGER) · 대학원장(OWNER, 1명). 화면 이름은 lib/person.ts 의 ROLE_LABEL */
export type Role = 'USER' | 'MANAGER' | 'OWNER'
export type MemberStatus = 'ACTIVE' | 'BANNED' | 'WITHDRAWN'

export type MeetupCategory = 'SOJU' | 'BEER' | 'WINE' | 'MAKGEOLLI' | 'HIGHBALL' | 'ANYTHING' | 'NO_ALCOHOL'

export type MeetupStatus = 'RECRUITING' | 'CONFIRMED' | 'FAILED' | 'DONE' | 'CANCELED'

/** 누구에게 여는지: 우리 학교 · 우리 기수 · 연합(다섯 학교) */
export type MeetupAudience = 'SCHOOL' | 'COHORT' | 'ALL'

/** 3교시 목록: 우리 학교 게시판 · 연합 게시판 */
export type Board = 'school' | 'all'

/**
 * 사람·3교시 옆에 붙는 학교 표시. code 로 배지·테마 색을 고른다 (lib/schools.ts).
 * code 가 null 이면 관리 화면에서 새로 넣은 학교 — 기본 색
 */
export interface SchoolTag {
  id: number
  code: string | null
  name: string
  shortName: string
  /** 화면 이름의 동네 (신촌 → "신촌3교시"). 없으면 공식 이름 (lib/credit serviceName) */
  place?: string | null
}

/** 지도 위 한 점 (위도·경도) */
export interface GeoPoint {
  lat: number
  lng: number
}

export interface Member {
  id: number
  /** 인증된 학교 이메일 (예전 회원은 아직 없을 수 있음) */
  email: string | null
  school: SchoolTag
  /** SW·AI융합대학원 */
  graduateSchool: string | null
  name: string
  cohort: number
  cohortLabel: string
  /** 예전 운영자 계정 등은 비어 있을 수 있음 */
  departmentId: number | null
  /** 인공지능융합학과 */
  departmentLabel: string | null
  /** 인융 */
  departmentShortLabel: string | null
  role: Role
  /** false 면 약관 동의 화면부터 (예전 회원, 약관이 바뀐 뒤) */
  termsAgreed: boolean
  /** 예전 약관에 동의했는데 약관이 바뀌어 다시 동의해야 할 때 true */
  termsChanged: boolean
  /** 로그인 방법: 카카오 연결 · 학교 이메일 + 비밀번호 · Apple (예전 서버는 appleLinked 가 없다) */
  kakaoLinked: boolean
  hasPassword: boolean
  appleLinked?: boolean
  /** 끈 앱 알림 종류 */
  pushOff: PushType[]
  /** 원우가 학과·기수를 다시 고칠 수 있는 때 (30일에 한 번). null 이거나 지났으면 지금 고칠 수 있다 */
  profileEditableAt: string | null
  /** 원우가 기수를 직접 고칠 수 있는 마지막 때 (가입하고 하루). 교수·대학원장은 null = 언제나 */
  cohortEditableUntil: string | null
  /** 랭킹에 안 나오기 */
  rankingHidden: boolean
  /** 정산 송금 링크: 토스 아이디 · 카카오페이 송금 링크 (없으면 null) */
  tossId: string | null
  kakaoPayUrl: string | null
  /** 우리 학교 캠퍼스 위치: 내 위치 없이 "가까운 순"을 볼 때의 기준 (없으면 null) */
  campus?: GeoPoint | null
}

/** 앱 알림 종류 (서버 PushType) */
export type PushType =
  | 'JOIN'
  | 'REACHED'
  | 'DEADLINE'
  | 'REMINDER'
  | 'CHANGED'
  | 'NOTICE'
  | 'FEDERATION'
  | 'SCHOOL'
  | 'SPOT'
  | 'SETTLE'
  /** 교수·대학원장: 새 신고 · 신고한 사람: 처리 결과 */
  | 'REPORT'
  /** 내 3교시 톡방의 새 메시지 (알림함에는 쌓이지 않는다) */
  | 'CHAT'
  /** 함께한 3교시에 새 추억 */
  | 'MEMORY'
  /** 한 번 모였던 원우가 새 3교시를 엶 */
  | 'MET'
  /** "오늘 한잔?" 손든 원우가 다 모였거나 3교시를 엶 */
  | 'HAND'
  /** 연 사람에게: 정기 3교시의 이번 주 회차를 열었거나 건너뜀 */
  | 'SERIES'
  /** 참여 전 질문 · 답 */
  | 'QUESTION'

/** 모이는 요일 (새벽 0~6시는 전날 밤으로 친다) */
export type AlertDay = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY'
/** 모이는 시간대: 낮 6~17시 · 저녁 17~21시 · 밤 21~6시 */
export type AlertTime = 'DAY' | 'EVENING' | 'NIGHT'

/** 원우의 새 3교시 알림(우리 학교 · 연합) 거르기. 빈 칸은 모두 받음. 지역을 모르는 3교시는 지역을 골랐어도 받는다 */
export interface MeetupAlertFilter {
  days: AlertDay[]
  times: AlertTime[]
  /** 시·구 (서울 성북구) */
  regions: string[]
}

export interface MeetupAlertFilterView extends MeetupAlertFilter {
  /** 이 학교 원우가 볼 수 있는 3교시가 열렸던 지역, 많은 순 */
  regionOptions: Array<{ region: string; count: number }>
}

/** 톡방 지도 링크 카드 */
export interface ChatLinkPreview {
  url: string
  site: 'KAKAO' | 'NAVER'
  title: string | null
  description: string | null
  imageUrl: string | null
}

/** 알림함의 한 줄 (푸시와 같은 내용) */
export interface NotificationItem {
  id: number
  type: PushType
  /** 3교시 제목 */
  title: string
  body: string
  /** 누르면 여는 화면 */
  path: string
  createdAt: string
  read: boolean
}

/** 알림함 탭: 3교시 소식 · 톡 · 학교 소식 (서버 PushType.category 와 같게) */
export type NotificationCategory = 'MEETUP' | 'CHAT' | 'NEWS'

export interface NotificationList {
  items: NotificationItem[]
  /** 종 숫자 (톡 빼고) */
  unreadCount: number
  /** 탭별 안 읽은 수 (예전 서버는 없다) */
  unreadByCategory?: Record<NotificationCategory, number>
}

export interface Department {
  id: number
  name: string
  shortName: string
  /** 학교의 대학원과 다를 때만 (예: 연세대 공학대학원). null 이면 학교의 대학원 */
  graduateSchool: string | null
  /** 대학원마다 기수가 다를 때만 (예: 교육대학원). null 이면 학교의 최신 기수 */
  latestCohort?: number | null
  /** false 면 숨긴 학과 (가입할 때 고를 수 없음, 관리 화면에서만 보인다) */
  active: boolean
}

export interface EmailDomain {
  id: number
  domain: string
}

/** 학교 하나의 모든 것 (가입 화면은 숨긴 학과가 빠진 채로 온다) */
export interface School extends SchoolTag {
  graduateSchool: string | null
  latestCohort: number
  /** 캠퍼스 위치 (없으면 null) */
  campus?: GeoPoint | null
  emailDomains: EmailDomain[]
  departments: Department[]
}

export interface SignupOptions {
  /** 가입할 수 있는 학교 (이 도메인 이메일로만 인증코드를 받는다) */
  schools: School[]
  /** 아직 카카오로 이어지지 않은 예전(아이디·비밀번호) 회원이 있는 학교 → 그 학교 가입 화면에 "예전 계정 잇기" */
  legacySchoolIds: number[]
}

export interface AuthConfig {
  /** 카카오 REST API 키 (공개값). 설정 안 됐으면 null */
  kakaoClientId: string | null
  /** 로컬 개발 서버면 true — "개발용 로그인"을 보여준다 */
  devLogin: boolean
  /** 문의 이메일 (약관·내 정보 화면). 없으면 null */
  supportEmail: string | null
  /** 카카오 JavaScript 키 (공개값, 등록한 도메인에서만 동작) — 웹의 "카카오톡으로 보내기". 없으면 그 버튼을 숨긴다 */
  kakaoJsKey: string | null
}

export interface AuthResponse {
  token: string
  member: Member
}

/**
 * 로그인·가입 단계
 * - DONE: 로그인 끝 (token, member)
 * - EMAIL_REQUIRED: 처음 온 카카오 계정 → 학교 이메일 인증 (signupToken)
 * - PROFILE_REQUIRED: 이메일 인증 끝 → 이름·기수·학과 입력 (signupToken, email, schoolId, schoolName)
 */
/** PASSWORD_REQUIRED: 이메일로 시작했는데 이미 가입한 학교 이메일 — 새 비밀번호를 정하면 로그인 */
export interface AuthStep {
  step: 'DONE' | 'EMAIL_REQUIRED' | 'PROFILE_REQUIRED' | 'PASSWORD_REQUIRED'
  token: string | null
  member: Member | null
  signupToken: string | null
  email: string | null
  schoolId: number | null
  schoolName: string | null
}

export interface EmailCodeSent {
  email: string
  schoolName: string
  expiresInSeconds: number
  resendAfterSeconds: number
}

export interface DevMember {
  id: number
  name: string
  cohortLabel: string
  departmentLabel: string | null
  school: SchoolTag
  role: Role
}

/** masked=true 면 name 은 "김*대" 처럼 가려진 이름 */
export interface PersonView {
  name: string
  cohortLabel: string
  /** 짧은 학과 이름 (소보·빅융·인융). 없을 수 있음 */
  departmentLabel: string | null
  school: SchoolTag
  me: boolean
  host: boolean
  /** 대학원장 — 이름이 가려지지 않고 "대학원장" 표시가 붙는다 */
  owner: boolean
  masked: boolean
  /** 상세 화면 참여자에게만: 이 3교시 안의 참여 번호 (신고·차단할 때 쓴다) */
  ref: number | null
  /** 이번 달 방장왕·출석왕 1등 배지 */
  crowns: RankingCategory[]
  /** 탈퇴한 원우 (이름이 "탈퇴한 원우") */
  withdrawn: boolean
  /** 현장 체크인했는지 (성사된 3교시를 함께한 원우에게만 · 예전 서버는 없다) */
  checkedIn?: boolean
}

/**
 * 현장 체크인 (성사된 3교시를 함께하기로 한 원우에게만, 아니면 null).
 * open: 지금 체크인할 수 있음 (모이기 30분 전 ~ 모인 뒤 3시간) · used: 연 사람 말고 누가 체크인했음
 */
export interface CheckinInfo {
  open: boolean
  opensAt: string
  closesAt: string
  checkedIn: boolean
  count: number
  used: boolean
}

/** 연 사람 폰에 띄우는 체크인 숫자 (30초마다 바뀐다) */
export interface CheckinCode {
  code: string
  expiresAt: string
  checkedIn: number
  total: number
}

export interface MeetupSummary {
  id: number
  title: string
  place: string
  /** 마실 것 (여러 개, 정해진 순서) */
  categories: MeetupCategory[]
  /** 모임 목적 태그 (친목, 학업 …). 없으면 빈 배열 */
  purposes: string[]
  meetAt: string
  deadlineAt: string
  /** null 이면 최소 인원 없음 — 몇 명이 오든 진행(열자마자 성사) */
  minPeople: number | null
  /** null 이면 인원 제한 없음 */
  maxPeople: number | null
  participantCount: number
  status: MeetupStatus
  joinable: boolean
  joined: boolean
  hosting: boolean
  host: PersonView
  /** 우리 기수만 모집하면 그 기수. null 이면 누구나 */
  onlyCohort: number | null
  audience: MeetupAudience
  /** 연 사람의 학교 */
  school: SchoolTag
  /** 중간 합류 OK — 늦게 와도 되고, 성사 뒤에도 시작 전까지 참여 */
  lateJoin: boolean
  /** 참여비(원). null 이면 없음 */
  fee: number | null
  /** 참여비 선입금 */
  feePrepaid: boolean
  /** 장소 위치: 장소 검색에서 골랐을 때만 (없으면 null) */
  location?: GeoPoint | null
  /** 장소의 지역 (예: 서울 성북구). 없으면 null */
  region?: string | null
  /** 정기 3교시(매주)의 회차 */
  weekly?: boolean
}

/** 정기 3교시: 다음 회차 · 멈출 수 있는지 · (멈췄으면) 다시 켤 수 있는지 */
export interface MeetupSeries {
  active: boolean
  nextAt: string | null
  canStop: boolean
  /** 정기를 연 원우 · 대학원장이 멈춘 정기를 다시 켤 수 있다 (예전 서버는 없다) */
  canResume?: boolean
}

export interface MeetupDetail extends MeetupSummary {
  description: string
  /** 연 사람이 장소를 바꿔 확정한 때 (처음 장소 그대로면 null · 예전 서버는 없다) */
  placeConfirmedAt?: string | null
  /** 장소의 지도 링크 (카카오맵 · 네이버지도). 있으면 [지도 보기]가 바로 연다 (없으면 null · 예전 서버는 없다) */
  placeUrl?: string | null
  /** 현장 체크인 (성사된 3교시를 함께하기로 한 원우에게만 · 예전 서버는 없다) */
  checkin?: CheckinInfo | null
  participants: PersonView[]
  revealed: boolean
  openChatUrl: string | null
  hasOpenChat: boolean
  canEdit: boolean
  canCancel: boolean
  canJoin: boolean
  canLeave: boolean
  /**
   * 마감 뒤인데 나갈 수 있는 까닭 (보통은 null): REOPENED(연 사람이 모임 시간을 옮겼거나 무산된 3교시를 되살렸다 —
   * 나가도 횟수에 세지 않는다) · AVOIDING(내가 차단·신고한 원우가 함께 있다)
   */
  lateLeave?: 'REOPENED' | 'AVOIDING' | null
  createdAt: string
  /** 지우기: 연 사람 · 그 학교 교수 · 대학원장 */
  canDelete: boolean
  /** 지금 인원으로 확정 (무산된 3교시도 모임 전이면 되살리기): 연 사람 · 대학원장, 2명 이상일 때 */
  canConfirm: boolean
  /** 3교시 후기: 성사된 3교시 다음 날부터 7일 동안 함께한 사람에게만. 그 밖엔 null */
  feedback: FeedbackPrompt | null
  /** 내가 빈자리 대기 중 (자리 나면 알림) */
  waiting: boolean
  /** 빈자리 대기 신청: 정원이 찼고 아직 참여를 받는 3교시 */
  canWait: boolean
  /** 기다리는 사람 수: 연 사람·대학원장에게만 (그 밖엔 null) */
  waitCount: number | null
  /** 정원 늘리기: 연 사람·대학원장, 최대 인원이 30명 아래일 때 */
  canAddSeats: boolean
  /** 정산 만들기: 함께한 사람, 성사된 3교시가 모인 뒤 7일 안, 아직 정산이 없을 때 */
  canSettle: boolean
  /** 정산: 함께한 사람에게만 (없으면 null) */
  settlement: SettlementView | null
  /** 성사된 뒤 나간 원우 (그때 함께 있던 원우에게만). ref 는 나간 기록 번호 — 신고·차단할 때 left 와 함께 보낸다 */
  leftPeople: PersonView[]
  /** 정기 3교시면 (아니면 null) */
  series?: MeetupSeries | null
}

/** 정산에서 한 사람 몫 (계산한 사람은 빼고) */
export interface SettlementShare {
  person: PersonView
  sent: boolean
  sentAt: string | null
}

/** 3교시 상세의 정산. 돈은 서비스가 받지 않고, 누가 보냈는지만 적는다 */
export interface SettlementView {
  /** 계산한 원우 */
  payer: PersonView
  /** 내가 계산했다 */
  mine: boolean
  total: number
  /** 1인 금액 (100원 단위 올림) */
  perPerson: number
  /** 계산한 사람 포함 나눈 인원 */
  headcount: number
  shares: SettlementShare[]
  sentCount: number
  /** 계산한 사람의 토스 링크 (1인 금액이 붙어 있다) */
  tossUrl: string | null
  /** 계산한 사람의 카카오페이 송금 링크 (금액은 직접) */
  kakaoPayUrl: string | null
  /** 고치기: 계산한 사람, 아직 아무도 안 보냈을 때 */
  editable: boolean
  /** 다시 알리기: 계산한 사람, 하루에 한 번 */
  canRemind: boolean
  /** 다시 알리기를 할 수 있는 때 (계산한 사람, 안 끝났을 때만) */
  remindableAt: string | null
  done: boolean
  createdAt: string
  /** 만든 지 3일이 지나도 안 보낸 원우에게 한 번 저절로 다시 알리기 (계산한 사람이 켜고 끈다) */
  autoRemind?: boolean
  /** 저절로 다시 알릴 때 (계산한 사람, 켜 두었고 아직 안 했고 안 끝났을 때만) */
  autoRemindAt?: string | null
  /** 탈퇴로 닫힌 정산 (계산한 원우가 탈퇴했거나 보낼 원우가 모두 탈퇴했다) — 보기만 한다 */
  closed?: boolean
}

/** 정산 만들기 · 고치기. refs: 나눌 원우의 참여 번호 (participants[].ref, 나는 빼고) */
export interface SettlementInput {
  total: number
  refs: number[]
}

/** 내가 보낼 정산 (내 3교시) */
export interface SettlementDue {
  meetupId: number
  title: string
  meetAt: string
  amount: number
  payer: PersonView
  tossUrl: string | null
  kakaoPayUrl: string | null
}

// ---------------- 랭킹 ----------------

/** 방장왕 · 출석왕 · 성사율 · 연합왕 (화면 이름은 lib/ranking.ts) */
export type RankingCategory = 'HOST' | 'ATTEND' | 'RATE' | 'FEDERATION'
export type RankingPeriod = 'month' | 'all'
export type RankingScope = 'all' | 'school'

/** 랭킹 한 사람. 이름은 가려서 (내 이름·대학원장 이름만 그대로). rank 가 null 이면 랭킹에 안 나오는 중(내 기록만) */
export interface RankingEntry {
  rank: number | null
  name: string
  masked: boolean
  me: boolean
  owner: boolean
  school: SchoolTag
  departmentLabel: string | null
  /** 횟수. 성사율은 성사된 수 */
  value: number
  /** 성사율만: 연 수 */
  of: number | null
}

export interface RankingCategoryView {
  category: RankingCategory
  /** 상위 10명 */
  top: RankingEntry[]
  /** 내 기록 (없으면 null) */
  mine: RankingEntry | null
}

/** 학교 대항: 참여율 = active ÷ members */
export interface RankingSchoolRow {
  rank: number
  school: SchoolTag
  members: number
  active: number
  meetups: number
  mine: boolean
}

export interface RankingView {
  period: RankingPeriod
  scope: RankingScope
  /** 이번 달이면 1일 0시, 전체면 null */
  since: string | null
  categories: RankingCategoryView[]
  schools: RankingSchoolRow[]
  /** 학교 하나만 볼 때 그 학교 (대학원장은 다른 학교도 고른다) */
  schoolId: number | null
}

// ---------------- 3교시 후기 ----------------

/** 좋았어요 · 괜찮았어요 · 아쉬웠어요 */
export type FeedbackRating = 'GOOD' | 'OK' | 'BAD'

/** 앱을 열면 물어볼 3교시 (가장 최근 것부터) */
export interface FeedbackPending {
  meetupId: number
  title: string
  place: string
  categories: MeetupCategory[]
  meetAt: string
  participantCount: number
  /** 이때까지만 묻는다 */
  until: string
  /** 나 말고 함께한 원우 ("안 온 원우"를 고를 때, 예전 서버는 없다) */
  people?: PersonView[]
}

/** met=false 면 rating 은 보내지 않는다. skip=true 면 답하지 않고 닫기. noShowRefs: 안 온 원우의 참여 번호 (익명) */
export interface FeedbackInput {
  met?: boolean
  rating?: FeedbackRating
  skip?: boolean
  noShowRefs?: number[]
}

/** 상세 화면 후기 칸: until 까지. answered 면 이미 남겼다 */
export interface FeedbackPrompt {
  until: string
  answered: boolean
}

/** 대학원장 통계 묶음 하나 (학교, 또는 federation=true 면 연합). enough=false 면 모임·만족도 숫자는 null */
export interface FeedbackStatsGroup {
  school: SchoolTag | null
  federation: boolean
  /** 모임 시간이 지난 3교시 (취소 포함) */
  meetups: number
  reached: number
  /** 성사된 3교시 참여자 수 */
  participants: number
  /** 답한 후기 수 */
  answers: number
  enough: boolean
  /** 후기가 하나라도 있는 성사 3교시 */
  metKnown: number | null
  /** 그중 '모였어요'가 더 많거나 같은 것 */
  metMeetups: number | null
  good: number | null
  ok: number | null
  bad: number | null
}

export interface FeedbackStats {
  /** null 이면 전체 기간 */
  days: number | null
  /** 묶음마다 답이 이만큼은 있어야 숫자를 보여준다 */
  minAnswers: number
  total: FeedbackStatsGroup
  groups: FeedbackStatsGroup[]
  /** 후기에서 '아쉬웠어요' 뒤 한 신고 수 */
  feedbackReports: number
  /** 답이 적어 감춘 칸이 있어서 total 의 모임·만족도에서 뺐다 */
  partial: boolean
}

export interface MeetupCreateInput {
  title: string
  description: string
  place: string
  /** 장소 검색에서 고른 위치 (직접 쓴 장소는 null) */
  location: GeoPoint | null
  /** 장소의 지역 (위치가 있을 때만) */
  region: string | null
  /** 지도 링크 (카카오맵 · 네이버지도). 열 때는 비우면 없음, 수정에서 빈 글자면 지운다 */
  placeUrl: string
  categories: MeetupCategory[]
  purposes: string[]
  meetAt: string
  deadlineAt: string
  /** null 이면 최소 인원 없음 */
  minPeople: number | null
  /** null 이면 인원 제한 없음 */
  maxPeople: number | null
  openChatUrl: string
  /** 우리 학교(기본) · 우리 기수 · 연합. 열 때만 정한다 */
  audience: MeetupAudience
  lateJoin: boolean
  /** null 이면 참여비 없음 */
  fee: number | null
  feePrepaid: boolean
  /** "오늘 한잔?" 손든 원우 알림에서 열었는지 */
  fromHand?: boolean
  /** 매주 같은 요일·시간에 다시 열기 */
  repeatWeekly?: boolean
  /** 다시 모이기: 실제로 모인 지난 3교시 번호 */
  regroupFrom?: number
  /** 다시 모이기: 부를 원우의 지난 3교시 참여 번호(ref) */
  regroupRefs?: number[]
}

export type MeetupUpdateInput = Pick<
  MeetupCreateInput,
  'title' | 'description' | 'place' | 'location' | 'region' | 'placeUrl' | 'categories' | 'purposes' | 'openChatUrl'
> & {
  /** 인원 바꾸기 (null 이면 각각 최소 인원 없음 · 최대 인원 없음) */
  people: { minPeople: number | null; maxPeople: number | null }
  /** 시간 바꾸기. 바꾸지 않았으면 null (마감이 지난 성사 3교시도 다른 칸은 고칠 수 있게) */
  schedule: { meetAt: string; deadlineAt: string } | null
  /** 대상 바꾸기 (이미 참여한 원우가 빠지게 좁힐 수는 없다) */
  audience: MeetupAudience
  /** 참여 방식 바꾸기 */
  options: { lateJoin: boolean; fee: number | null; feePrepaid: boolean }
}

/** 3교시 열기 화면의 장소 추천. 그 장소를 검색해서 고른 적이 있으면 위치·지역도 */
export interface PlaceSuggestion {
  name: string
  location: GeoPoint | null
  region: string | null
  /** 단골로 넣을 때 남긴 지도 링크 */
  url?: string | null
  /** 내 단골 (칩에 ★) */
  favorite?: boolean
}

/** 가게 모음의 가게 하나 */
export interface PlaceItem {
  name: string
  location: GeoPoint | null
  region: string | null
  placeUrl: string | null
  /** 우리 학교에서 실제로 모인 횟수 (1년) */
  meetups: number
  lastMetAt: string | null
  /** 후기 중 "좋았어요" 비율 (후기가 5개보다 적으면 null) */
  goodPercent: number | null
  favorite: boolean
}

/** 가게 모음: 자주 간 곳 (많은 순) · 내 단골 (최근에 넣은 것부터) */
export interface PlaceCollection {
  places: PlaceItem[]
  favorites: PlaceItem[]
}

/** 돌아보기에서 고를 수 있는 기간: all = 지금까지, 2026-2 = 2026년 2학기 (9월~2월) */
export interface RecapPeriod {
  key: string
  label: string
}

export interface RecapCount {
  name: string
  count: number
}

/** 내 3교시 돌아보기: 실제로 모인 (성사 · 모임 시간 지남 · 안 빠짐) 3교시만 센다 */
export interface Recap {
  period: string
  periods: RecapPeriod[]
  meetups: number
  hosted: number
  /** 함께한 원우 수 (나 빼고) */
  people: number
  /** 자주 함께한 원우 3명: 화면에만, 공유 이미지에는 넣지 않는다 */
  topPeople: RecapCount[]
  places: number
  topPlaces: RecapCount[]
  topCategory: MeetupCategory | null
  topWeekday: AlertDay | null
  firstMetAt: string | null
}

/** 장소 칸에 붙인 지도 링크: 어느 지도인지, 알아낸 가게 이름 (네이버지도는 알려 주지 않아 null) */
export interface PlaceLinkInfo {
  url: string
  site: 'KAKAO' | 'NAVER'
  name: string | null
}

/** 장소 검색 결과 하나 (카카오 로컬) */
export interface PlaceHit {
  name: string
  /** 도로명 주소 (없으면 지번) */
  address: string | null
  /** 마지막 분류 (호프,요리주점) */
  category: string | null
  location: GeoPoint
  /** 시·구 (서울 성북구) */
  region: string | null
}

/** available=false 면 장소 검색을 쓸 수 없다 (직접 쓰기 · 지도 앱 검색으로 안내) */
export interface PlaceSearchResult {
  available: boolean
  places: PlaceHit[]
}

/** official=true 면 대학원장 글 (실명 + "대학원장" 표시) */
export interface AuthorView {
  name: string
  cohortLabel: string | null
  departmentLabel: string | null
  school: SchoolTag
  official: boolean
  me: boolean
  masked: boolean
}

export interface NoticeSummary {
  id: number
  title: string
  preview: string
  author: AuthorView
  pinned: boolean
  /** 연합 공지 (다섯 학교 모두에게 보인다) */
  federated: boolean
  /** 이 학교 원우에게만 보이는 공지 (연합이면 null) */
  school: SchoolTag | null
  createdAt: string
  updatedAt: string
}

export interface NoticeDetail {
  id: number
  title: string
  content: string
  author: AuthorView
  pinned: boolean
  federated: boolean
  school: SchoolTag | null
  canEdit: boolean
  canPin: boolean
  createdAt: string
  updatedAt: string
}

export interface NoticeInput {
  title: string
  content: string
  /** 연합 공지로 쓰기 (대학원장만, 새로 쓸 때만) */
  federated?: boolean
  /** 이 학교에만 보이는 공지 (대학원장만 다른 학교를 고른다, 새로 쓸 때만). 비우면 우리 학교 */
  schoolId?: number | null
}

/** 관리 화면 원우 그리드 한 줄. 교수에게는 email 이 가려져 온다 (ho**@korea.ac.kr) */
export interface AdminMember {
  id: number
  name: string
  email: string | null
  school: SchoolTag
  cohort: number
  cohortLabel: string
  departmentId: number | null
  departmentLabel: string | null
  /** 소보·빅융·인융 */
  departmentShortLabel: string | null
  role: Role
  status: MemberStatus
  /** 로그인 방법: 카카오 · 학교 이메일 + 비밀번호. 둘 다 false 면 아직 안 들어온 예전 회원 (탈퇴한 원우도) */
  kakaoLinked: boolean
  hasPassword: boolean
  createdAt: string
  /** 지금까지 받은 경고 수 (취소한 것 빼고) */
  strikes: number
  /** 기간 정지가 끝나는 때 (정지 중이 아니면 null) */
  suspendedUntil: string | null
}

/**
 * 원우 활동 (신고를 판단할 근거): 최근 days 일 동안 연 3교시 · 그중 취소 · 남의 3교시 참여 · 내보내짐 · 노쇼 ·
 * 한 명이라도 "안 왔다"고 고른 3교시, 그리고 최근 leaveDays 일 동안 성사 뒤 나간 횟수
 */
export interface MemberActivity {
  days: number
  hosted: number
  canceledHosted: number
  joined: number
  kicked: number
  noShows: number
  noShowMarked: number
  leaveDays: number
  leftAfterReached: number
}

/** 관리자 조치 종류 (서버 AdminAction.Type). 화면에는 label 을 쓴다 */
export type AdminActionType =
  | 'BAN'
  | 'UNBAN'
  | 'APPOINT'
  | 'DISMISS'
  | 'EDIT_PROFILE'
  | 'ASSIGN_EMAIL'
  | 'WITHDRAW'
  | 'DELETE_MEETUP'
  | 'CANCEL_MEETUP'
  | 'EDIT_MEETUP'
  | 'KICK'
  | 'TRANSFER_HOST'
  | 'DELETE_NOTICE'
  | 'RESOLVE_REPORT'
  | 'REOPEN_REPORT'
  | 'ADD_SCHOOL'
  | 'EDIT_SCHOOL'
  | 'ADD_DOMAIN'
  | 'REMOVE_DOMAIN'
  | 'ADD_DEPARTMENT'
  | 'EDIT_DEPARTMENT'

/** 관리자 조치 기록 한 줄 (대학원장만 본다). 이름은 지금 이름 — 탈퇴했으면 '탈퇴한 원우' */
export interface AdminAction {
  id: number
  action: AdminActionType
  /** 이용 정지 · 교수 임명 · 3교시 지우기 … */
  label: string
  actorName: string
  /** 그때 직책 */
  actorRole: Role
  targetMemberId: number | null
  targetName: string | null
  /** 고려대 · 61기 (탈퇴했으면 null) */
  targetAffiliation: string | null
  targetMeetupId: number | null
  /** 지운 3교시·공지 제목, 바뀐 기수·학과, 신고 종류 등 */
  detail: string | null
  createdAt: string
}

/** 이름·기수를 바꿔 달라고 요청할 곳: 우리 학교 교수 · 대학원장 */
export interface Contact {
  name: string
  role: Role
  school: SchoolTag
}

export interface AdminStats {
  members: number
  meetups: number
  confirmedMeetups: number
  notices: number
  /** 처리 안 된 신고 */
  openReports: number
}

// ---------------- 신고 · 차단 ----------------

export type ReportTarget = 'MEETUP' | 'NOTICE' | 'MEMBER'
export type ReportReason = 'SPAM' | 'ABUSE' | 'SEXUAL' | 'ILLEGAL' | 'PRIVACY' | 'OTHER'

export interface ReportInput {
  targetType: ReportTarget
  /** MEETUP → 3교시 번호, NOTICE → 공지 번호, MEMBER → 참여 번호(PersonView.ref) */
  targetId: number
  reason: ReportReason
  detail: string
  /** 3교시 후기에서 '아쉬웠어요' 뒤 사람 신고 (서버가 정말 그렇게 답했는지 확인하고 표시한다) */
  fromFeedback?: boolean
  /** targetId 가 나간 원우의 기록 번호(leftPeople.ref)인지 */
  left?: boolean
  /** targetId 가 톡방 메시지 번호인지 (보낸 원우를 신고하고 메시지 내용을 기록에 남긴다) */
  chat?: boolean
}

/** 관리 화면 신고 한 줄. 신고한 사람은 보이지 않는다 */
export interface Report {
  id: number
  targetType: ReportTarget
  reason: ReportReason
  detail: string | null
  /** 신고 당시 제목·내용 (3교시·공지). 글이 지워지거나 고쳐져도 남는다 */
  targetSnapshot: string | null
  status: 'OPEN' | 'RESOLVED'
  createdAt: string
  resolvedAt: string | null
  meetupId: number | null
  meetupTitle: string | null
  noticeId: number | null
  noticeTitle: string | null
  memberId: number | null
  memberName: string | null
  memberAffiliation: string | null
  /** 신고당한 사람의 직책 — 대학원장·(교수에게는) 다른 교수는 막을 수 없다 */
  memberRole: Role | null
  memberBanned: boolean
  school: SchoolTag | null
  /** 3교시 후기에서 한 신고 — 대학원장에게만 true 로 온다 */
  fromFeedback: boolean
  /** 최근 30일 동안 신고당한 사람을 신고한 서로 다른 원우 수 (3명 이상이면 "주의") */
  reporterCount: number
  /** 신고당한 사람이 받은 경고 수 (취소한 것 빼고) */
  memberStrikes: number
  /** 신고당한 사람의 기간 정지가 끝나는 때 (정지 중이 아니면 null) */
  memberSuspendedUntil: string | null
}

/** 내가 차단한 사람 (이름은 가려서) */
export interface Block {
  id: number
  name: string
  cohortLabel: string
  departmentLabel: string | null
  school: SchoolTag
  createdAt: string
}

// ---------------- 톡방 ----------------

/** 사진 올릴 주소 (이 주소로 PUT, Content-Type 은 contentType 그대로) */
export interface UploadTicket {
  key: string
  uploadUrl: string
  contentType: string
}

/** 톡방 사진. expired: 보관 기간(30일)이 지나 지워졌다 */
export interface ChatPhoto {
  key: string
  url: string | null
  expired: boolean
}

/** TEXT: 원우가 보낸 메시지 · JOIN/LEAVE: sender 가 들어왔다/나갔다는 안내 줄 */
/** PLACE: 연 사람이 1차 장소를 바꿔 확정했다 (body 에 새 장소) */
export type ChatKind = 'TEXT' | 'JOIN' | 'LEAVE' | 'PLACE' | 'SETTLE' | 'HOST'

export interface ChatMessage {
  id: number
  kind: ChatKind
  sender: PersonView
  mine: boolean
  body: string | null
  /** 이모티콘 이름 (lib/stickers) — 이모티콘 메시지만 */
  sticker: string | null
  photos: ChatPhoto[]
  deleted: boolean
  /** 내가 차단한 원우의 메시지 (내용을 내려보내지 않는다) */
  hidden: boolean
  createdAt: string
  /** 답장이면 원래 메시지 */
  reply: ChatQuote | null
  /** 공감 (공감 순서대로. 지운·가린 메시지는 비어 있다) */
  reactions: ChatReaction[]
  /** 부른 원우 이름 (3교시 공개 규칙대로) */
  mentions?: string[]
  /** 나를 불렀는지 */
  mentionsMe?: boolean
  /** 투표 메시지면 투표 */
  poll?: ChatPoll | null
  /** 투표를 마감할 수 있다 (만든 원우 · 연 사람) */
  canClosePoll?: boolean
  /** 지도 링크 카드 (보낸 뒤 잠시 뒤에 붙는다 · 예전 서버는 없다) */
  link?: ChatLinkPreview | null
}

export interface ChatPollOption {
  id: number
  label: string
  count: number
  mine: boolean
  /** 2차 장소 위치 (장소 검색에서 골랐을 때만) */
  location?: GeoPoint | null
}

/** 2차 카드: 정한 장소 · "집 갈래요" 수 · 나도 집에 간다 */
export interface ChatAfter {
  decidedOptionId: number | null
  passes: number
  passed: boolean
}

/** 톡방 투표. 누가 무엇을 골랐는지는 보이지 않고 수만 보인다 */
export interface ChatPoll {
  question: string
  multiple: boolean
  closed: boolean
  options: ChatPollOption[]
  /** 투표한 사람 수 */
  voters: number
  /** 나도 투표했는지 */
  voted: boolean
  /** "2차 갈 사람?" 카드면 2차 정보 (아니면 null) */
  after?: ChatAfter | null
}

/** 다른 메시지를 한 줄로 (답장의 원래 메시지 · 톡방 공지) */
export interface ChatQuote {
  id: number
  /** 보낸 원우 이름 (3교시 공개 규칙대로 가려질 수 있다) */
  sender: string
  mine: boolean
  /** 한 줄 ("삭제된 메시지예요" · "(이모티콘) 가는 중" · "사진" …) */
  preview: string
}

export type ReactionKind = 'HEART' | 'LIKE' | 'CHECK' | 'LOL' | 'WOW' | 'SAD'

/** 공감 하나: 몇 명이 눌렀는지, 나도 눌렀는지 */
export interface ChatReaction {
  reaction: ReactionKind
  count: number
  mine: boolean
}

export interface ChatPage {
  meetupId: number
  title: string
  status: MeetupStatus
  meetAt: string
  people: number
  /** 연합 3교시 — 보낸 사람의 학교를 함께 보인다 */
  federated: boolean
  messages: ChatMessage[]
  /** 더 오래된 메시지가 있다 */
  hasMore: boolean
  /** 취소 · 모이지 못하고 모임 시간이 지남 · 모인 지 7일이 지난 톡방은 읽기만 */
  canWrite: boolean
  lastReadId: number
  muted: boolean
  photoKeepDays: number
  photosLeftToday: number
  /** 나 말고 함께하는 원우들이 각자 마지막으로 읽은 메시지 번호 — 메시지 옆 "안 읽은 사람 수" */
  reads: number[]
  /** 톡방 공지 (없으면 null) */
  pinned: ChatQuote | null
  /** 공지를 올리고 내릴 수 있다 (연 사람) */
  canPin: boolean
  /** "2차 갈 사람?" 카드를 열 수 있다 (모인 뒤 8시간 · 아직 카드가 없다) */
  canStartAfter?: boolean
  /** 1차 장소를 바꿔 확정할 수 있다 (연 사람 · 대학원장, 모임 전) */
  canChangePlace?: boolean
}

export interface ChatUpdates {
  messages: ChatMessage[]
  reads: number[]
  pinned: ChatQuote | null
}

export interface ChatRoom {
  meetupId: number
  title: string
  status: MeetupStatus
  meetAt: string
  unread: number
  muted: boolean
  lastPreview: string
  /** 들어옴/나감 안내 줄이면 null (lastPreview 가 "○○님이 들어왔어요") */
  lastSender: string | null
  lastAt: string
}

export interface ChatRooms {
  /** 알림을 끈 톡방은 빼고 센다 */
  totalUnread: number
  rooms: ChatRoom[]
}

// ---------------- 추억 ----------------

export type MemoryVisibility = 'PARTICIPANTS' | 'PUBLIC'

export interface MemoryPhoto {
  key: string
  url: string
}

export interface Memory {
  id: number
  meetupId: number
  meetupTitle: string
  meetAt: string
  author: PersonView
  mine: boolean
  caption: string | null
  visibility: MemoryVisibility
  photos: MemoryPhoto[]
  createdAt: string
  canDelete: boolean
  /** "함께한 원우만"으로 좁힐 수 있는지 (모두 공개인 추억을 함께한 원우 · 올린 원우 · 관리하는 사람, 예전 서버는 없다) */
  canNarrow?: boolean
}

export interface MemoryFeed {
  items: Memory[]
  /** 더 불러올 때 before 로 (없으면 끝) */
  nextBefore: number | null
}

export interface MeetupMemories {
  items: Memory[]
  /** 지금 올릴 수 있다 (함께했고 모였던 3교시) */
  canAdd: boolean
  /** 이 3교시에 더 올릴 수 있는 장수 (3교시마다 10장) */
  photosLeft: number
}

// ---------------- 만든 곳 (써클) ----------------

export interface AboutOperator {
  name: string
  school: SchoolTag
  graduateSchool: string | null
  cohortLabel: string
  departmentLabel: string | null
  email: string | null
}

export interface About {
  company: string
  /** 대학원장 계정 정보 (아직 없으면 null) */
  operator: AboutOperator | null
  supportEmail: string | null
}

/** 제재 단계: 1번째 경고 · 2번째 7일 정지 · 3번째 30일 정지 · 4번째부터 영구 정지 */
export type SanctionKind = 'WARNING' | 'SUSPEND_7' | 'SUSPEND_30' | 'BAN'

/** 관리 화면 제재 기록 한 줄. strike: 몇 번째 경고였는지 (취소한 것은 null) */
export interface SanctionView {
  id: number
  kind: SanctionKind
  kindLabel: string
  reason: ReportReason
  reasonLabel: string
  note: string | null
  reportId: number | null
  actorName: string
  createdAt: string
  endsAt: string | null
  acknowledgedAt: string | null
  revokedAt: string | null
  strike: number | null
}

/** 경고 받은 원우에게 보이는 창 (확인할 때까지) */
export interface SanctionNotice {
  id: number
  kind: SanctionKind
  kindLabel: string
  reasonLabel: string
  note: string | null
  createdAt: string
  endsAt: string | null
  /** 지금까지 받은 경고 수 */
  strikes: number
  /** 한 번 더 받으면 (예: "30일 정지") */
  nextLabel: string
}

export interface WarnResult {
  kind: SanctionKind
  kindLabel: string
  strike: number
  endsAt: string | null
}

// ---------------- 운영 오류 기록 (대학원장) ----------------

export type ErrorSource = 'SERVER' | 'WEB' | 'APP'

export interface ErrorLogItem {
  id: number
  source: ErrorSource
  message: string
  detail: string | null
  path: string | null
  userAgent: string | null
  hits: number
  firstSeenAt: string
  lastSeenAt: string
  resolved: boolean
}

export interface ErrorLogList {
  items: ErrorLogItem[]
  /** 해결 안 된 오류 수 */
  open: number
}

// ---------------- "오늘 한잔?" 손들기 ----------------

export interface HandStatus {
  /** 내가 손들었는지 */
  raised: boolean
  /** 우리 학교에서 손든 원우 수 (누구인지는 없다) */
  count: number
  /** 이만큼 모이면 손든 원우에게 알린다 */
  gather: number
  /** 내 손이 내려가는 때 (손들었을 때만) */
  expiresAt: string | null
}

// ---------------- 참여 전 질문 ----------------

export interface MeetupQuestion {
  id: number
  /** 묻는 사람 (나 · 대학원장에게만 실명, 다른 사람에게는 가려서) */
  asker: PersonView
  body: string
  answer: string | null
  answeredAt: string | null
  createdAt: string
  mine: boolean
  canDelete: boolean
}

export interface MeetupQuestions {
  items: MeetupQuestion[]
  canAsk: boolean
  canAnswer: boolean
}

// ---------------- 운영 지표 (대학원장) ----------------

export interface MetricsWeek {
  /** 그 주 월요일 (YYYY-MM-DD, 한국 날짜) */
  weekStart: string
  opened: number
  gathered: number
  failed: number
  joins: number
  chats: number
  signups: number
  activeMembers: number
}

export interface MetricsSchool {
  schoolId: number
  name: string
  members: number
  opened: number
  gathered: number
  activeMembers: number
}

export interface AdminMetrics {
  weeks: MetricsWeek[]
  /** 최근 4주 */
  schools: MetricsSchool[]
  /** 최근 4주 성사율 (끝난 3교시가 없으면 null) */
  gatherRate: number | null
  totalMembers: number
}

// ---------------- DB 백업 (대학원장) ----------------

export interface DbBackup {
  id: number
  key: string
  createdAt: string
  sizeBytes: number
  tableCount: number
  rowCount: number
  /** 내려받기 주소 (몇 시간 동안만) */
  downloadUrl: string
}

export interface DbBackupList {
  items: DbBackup[]
  /** 다시 배포해도 남는 저장소(R2)인지 */
  durable: boolean
  lastAt: string | null
}
