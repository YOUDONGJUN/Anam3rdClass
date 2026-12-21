// App Store Connect API 로 iOS 새 버전을 준비하고 심사에 제출한다 (.github/workflows/ios-submit.yml 이 부른다).
// 1) 그 버전의 처리 끝난 빌드 찾기 2) 버전 만들기(또는 제출 준비 중인 것 고치기) 3) 빌드 붙이기
// 4) 모든 언어에 출시 노트 5) 앱 심사 정보가 비면 지난 버전 것 복사 6) 심사 제출
// 의존성 없이 Node 24 만 쓴다 (JWT 서명은 node:crypto).
import { createPrivateKey, sign } from 'node:crypto'

const env = process.env
const API = 'https://api.appstoreconnect.apple.com'
const VERSION = env.VERSION
const SUBMIT = env.SUBMIT === 'true'

const key = createPrivateKey(env.ASC_KEY_P8.replace(/\\n/g, '\n'))

function token() {
  const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url')
  const now = Math.floor(Date.now() / 1000)
  const head = b64({ alg: 'ES256', kid: env.ASC_KEY_ID, typ: 'JWT' })
  const body = b64({ iss: env.ASC_ISSUER_ID, iat: now, exp: now + 15 * 60, aud: 'appstoreconnect-v1' })
  const sig = sign('sha256', Buffer.from(`${head}.${body}`), { key, dsaEncoding: 'ieee-p1363' })
  return `${head}.${body}.${sig.toString('base64url')}`
}

async function api(method, path, data) {
  const res = await fetch(API + path, {
    method,
    headers: { Authorization: `Bearer ${token()}`, 'Content-Type': 'application/json' },
    body: data ? JSON.stringify({ data }) : undefined,
  })
  const text = await res.text()
  if (!res.ok) throw new Error(`${method} ${path} → ${res.status}\n${text}`)
  return text ? JSON.parse(text) : null
}

const state = (v) => v.attributes.appVersionState ?? v.attributes.appStoreState
const EDITABLE = ['PREPARE_FOR_SUBMISSION', 'DEVELOPER_REJECTED', 'REJECTED', 'METADATA_REJECTED', 'INVALID_BINARY']
const LIVE = ['READY_FOR_SALE', 'READY_FOR_DISTRIBUTION']

const app = (await api('GET', `/v1/apps?filter[bundleId]=${env.BUNDLE_ID}`)).data[0]
if (!app) throw new Error(`앱을 못 찾았어요: ${env.BUNDLE_ID}`)

// 1) 빌드
const build = (
  await api(
    'GET',
    `/v1/builds?filter[app]=${app.id}&filter[preReleaseVersion.version]=${VERSION}` +
      `&filter[processingState]=VALID&filter[expired]=false&sort=-uploadedDate&limit=1`,
  )
).data[0]
if (!build) throw new Error(`${VERSION} 의 처리 끝난 빌드가 없어요. "iOS 앱스토어 업로드"를 먼저 돌리고 10~30분 기다려 주세요`)
console.log(`빌드: ${VERSION} (${build.attributes.version}), 올린 때 ${build.attributes.uploadedDate}`)
if (build.attributes.usesNonExemptEncryption == null) {
  await api('PATCH', `/v1/builds/${build.id}`, {
    type: 'builds', id: build.id, attributes: { usesNonExemptEncryption: false },
  })
}

// 2) 버전
const versions = (await api('GET', `/v1/apps/${app.id}/appStoreVersions?filter[platform]=IOS&limit=20`)).data
let version = versions.find((v) => v.attributes.versionString === VERSION)
if (version && !EDITABLE.includes(state(version))) {
  console.log(`${VERSION} 은 이미 ${state(version)} 상태예요. 할 일 없음`)
  process.exit(0)
}
if (!version) {
  const draft = versions.find((v) => EDITABLE.includes(state(v)))
  if (draft) {
    console.log(`제출 준비 중인 ${draft.attributes.versionString} 을 ${VERSION} 으로 바꿔요`)
    version = (
      await api('PATCH', `/v1/appStoreVersions/${draft.id}`, {
        type: 'appStoreVersions', id: draft.id, attributes: { versionString: VERSION },
      })
    ).data
  } else {
    console.log(`${VERSION} 버전을 새로 만들어요`)
    version = (
      await api('POST', '/v1/appStoreVersions', {
        type: 'appStoreVersions',
        attributes: { platform: 'IOS', versionString: VERSION, releaseType: 'AFTER_APPROVAL' },
        relationships: { app: { data: { type: 'apps', id: app.id } } },
      })
    ).data
  }
}

// 3) 빌드 붙이기
await api('PATCH', `/v1/appStoreVersions/${version.id}/relationships/build`, { type: 'builds', id: build.id })

// 4) 출시 노트
const locs = (await api('GET', `/v1/appStoreVersions/${version.id}/appStoreVersionLocalizations`)).data
for (const l of locs) {
  const whatsNew = l.attributes.locale.startsWith('ko') ? env.NOTES_KO : env.NOTES_EN
  await api('PATCH', `/v1/appStoreVersionLocalizations/${l.id}`, {
    type: 'appStoreVersionLocalizations', id: l.id, attributes: { whatsNew },
  })
  console.log(`출시 노트 (${l.attributes.locale}): ${whatsNew}`)
}

// 5) 앱 심사 정보 (심사용 계정 등). 비어 있으면 지금 공개된 버전 것을 복사 — 값은 로그에 안 찍는다
const detail = (await api('GET', `/v1/appStoreVersions/${version.id}/appStoreReviewDetail`)).data
if (!detail) {
  const live = versions.find((v) => LIVE.includes(state(v)))
  const prev = live && (await api('GET', `/v1/appStoreVersions/${live.id}/appStoreReviewDetail`)).data
  if (!prev) throw new Error('앱 심사 정보가 비어 있고 복사할 지난 정보도 없어요. App Store Connect 에서 한 번 채워 주세요')
  const { contactFirstName, contactLastName, contactPhone, contactEmail, demoAccountName, demoAccountPassword, demoAccountRequired, notes } = prev.attributes
  await api('POST', '/v1/appStoreReviewDetails', {
    type: 'appStoreReviewDetails',
    attributes: { contactFirstName, contactLastName, contactPhone, contactEmail, demoAccountName, demoAccountPassword, demoAccountRequired, notes },
    relationships: { appStoreVersion: { data: { type: 'appStoreVersions', id: version.id } } },
  })
  console.log(`앱 심사 정보를 ${live.attributes.versionString} 에서 복사했어요`)
} else {
  console.log('앱 심사 정보: 있음')
}

if (!SUBMIT) {
  console.log('submit=false → 준비만 하고 제출은 안 해요')
  process.exit(0)
}

// 6) 심사 제출 — 아직 안 낸 제출 묶음이 있으면 그걸 쓴다
let sub = (
  await api('GET', `/v1/reviewSubmissions?filter[app]=${app.id}&filter[platform]=IOS&filter[state]=READY_FOR_REVIEW`)
).data[0]
if (!sub) {
  sub = (
    await api('POST', '/v1/reviewSubmissions', {
      type: 'reviewSubmissions',
      attributes: { platform: 'IOS' },
      relationships: { app: { data: { type: 'apps', id: app.id } } },
    })
  ).data
}
const items = (await api('GET', `/v1/reviewSubmissions/${sub.id}/items?include=appStoreVersion`)).data
if (!items.some((i) => i.relationships?.appStoreVersion?.data?.id === version.id)) {
  await api('POST', '/v1/reviewSubmissionItems', {
    type: 'reviewSubmissionItems',
    relationships: {
      reviewSubmission: { data: { type: 'reviewSubmissions', id: sub.id } },
      appStoreVersion: { data: { type: 'appStoreVersions', id: version.id } },
    },
  })
}
const done = (
  await api('PATCH', `/v1/reviewSubmissions/${sub.id}`, {
    type: 'reviewSubmissions', id: sub.id, attributes: { submitted: true },
  })
).data
console.log(`심사에 냈어요: ${VERSION} → ${done.attributes.state}. 승인되면 자동 출시`)
