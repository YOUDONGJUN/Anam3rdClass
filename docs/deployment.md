# 배포 (Render)

화면과 API를 Docker 이미지 하나로 빌드해요 ([`Dockerfile`](../Dockerfile)).
Render 서비스는 [`render.yaml`](../render.yaml)로 만들어지고, `main`에 합쳐지면 자동으로 배포돼요.

## 환경변수

| 이름 | 내용 |
|---|---|
| `DATABASE_URL` | Neon PostgreSQL 연결 문자열 (`postgresql://…`) |
| `JWT_SECRET` | 로그인 토큰 서명 키 (Render가 자동 생성) |
| `OWNER_EMAIL` | 대학원장(최고 관리자)의 학교 이메일. 이 이메일로 인증한 계정이 대학원장이 돼요 |
| `KAKAO_REST_API_KEY` / `KAKAO_CLIENT_SECRET` | 카카오 디벨로퍼스 > 앱 > 플랫폼 키 > REST API 키. 장소 검색도 같은 키를 써요 (제품 설정 > 카카오맵 사용 설정 ON) |
| `SPRING_MAIL_HOST` / `SPRING_MAIL_PORT` / `SPRING_MAIL_USERNAME` / `SPRING_MAIL_PASSWORD` | 인증 메일 SMTP (예: Gmail `smtp.gmail.com` · `587` · 보내는 주소 · 앱 비밀번호) |
| `MAIL_FROM` | (선택) 보내는 사람 주소. 비우면 `SPRING_MAIL_USERNAME` |
| `SUPPORT_EMAIL` | (선택) 약관·내 정보 화면의 문의 이메일. 비우면 "교수·대학원장에게 문의"로 안내 |
| `KAKAO_APP_ID` | (앱) 카카오 앱 ID(숫자). 안드로이드 앱의 카카오톡 로그인에 필요 |
| `KAKAO_JS_KEY` | (선택) 카카오 디벨로퍼스 > 앱 > 플랫폼 키 > JavaScript 키. 웹의 "카카오톡으로 보내기"에 써요. 같은 화면의 JavaScript SDK 도메인과 앱 설정 > 제품 링크 관리 > 웹 도메인에 `https://anam3.onrender.com` 을 등록해야 동작해요. 비우면 그 버튼만 숨겨요 |
| `FIREBASE_SERVICE_ACCOUNT` | (앱) Firebase 서비스 계정 키 JSON. 없으면 앱 푸시를 보내지 않고 로그만 남겨요 |
| `REVIEW_EMAIL` / `REVIEW_PASSWORD` | (앱) 스토어 심사용 계정. 둘 다 넣으면 서버가 시작할 때 만들어요 |
| `REVIEW_CODE` | (아이폰 앱, 넣지 않아도 됨) 심사관이 Apple 로그인 뒤 학교 메일 칸에 `REVIEW_EMAIL` 을 넣으면 메일 없이 통과하는 인증코드 6자리. 없으면 `REVIEW_PASSWORD` 의 SHA-256 앞 4바이트 % 1000000 으로 만들어요. 심사 메모에 적어 줘요 |
| `APPLE_TEAM_ID` / `APPLE_KEY_ID` / `APPLE_PRIVATE_KEY` | (아이폰) 푸시와 Apple 로그인을 켠 Apple 개발자 키 (.p8 내용 그대로). 없으면 아이폰 푸시는 로그만 남고, Apple 로그인 탈퇴 때 연결을 풀지 못해요 ([ios-release.md](ios-release.md)) |
| `R2_ACCOUNT_ID` / `R2_ACCESS_KEY_ID` / `R2_SECRET_ACCESS_KEY` / `R2_BUCKET` | 톡방·추억 사진 저장소 (Cloudflare R2). 넷 다 넣어야 써요. 버킷은 비공개, CORS에 사이트 주소의 PUT·GET 허용, 수명 규칙으로 `chat/` 아래를 30일 뒤 삭제 |
| `SCHOOL_TEST_PASSWORD` | (선택) 8자 이상이면 학교마다 시험 계정(`ku@test.anam3` 등)을 만들어요. 이메일 로그인으로 들어가요 |
| `ANDROID_CERT_SHA256` | (앱) 앱 서명 인증서 SHA-256 (쉼표로 여러 개). 공유 링크를 앱으로 열 때 필요 |
| `PUBLIC_URL` | (선택) 서비스 주소. 기본 `https://anam3.onrender.com`. 웹 푸시를 보낼 때 푸시 서비스에 연락처로 알려요 |

웹 푸시(브라우저 · 홈 화면에 추가한 아이폰)는 따로 넣을 값이 없어요. 서명 키는 서버가 처음에 만들어 DB(`app_secrets`)에 두고 계속 써요 — 이 줄을 지우면 브라우저 구독이 모두 끊겨요.

Render 무료 플랜은 SMTP 포트(25·465·587)를 막아서, 메일을 보내려면 유료 인스턴스(Starter)가 필요해요.

## 화면 보안 머리글 (CSP)

서버가 모든 응답에 `Content-Security-Policy`를 붙여요 ([`SecurityConfig`](../backend/src/main/java/com/anam3/auth/SecurityConfig.java)).
스크립트는 우리 서버 것만, 연결·사진은 우리 서버와 R2만 허용해요. 그래서 `index.html` 안에 스크립트를 직접 쓰면 막혀요 — `public/` 아래 파일로 두고 `<script src>`로 불러요 (`theme-boot.js`처럼).
외부 스크립트(분석 도구 등)를 붙이려면 CSP에 그 주소를 더해야 해요.
카카오톡 공유 SDK도 카카오 CDN 대신 `public/vendor/`에 두고 불러요(공식 무결성 해시 확인). 카카오톡 공유 때문에 연결(`kapi.kakao.com`)과 양식 보내기(`sharer.kakao.com`)만 더 열었어요.
SDK 버전을 올릴 때는 파일을 바꾸고 [`kakaoShare.ts`](../frontend/src/lib/kakaoShare.ts)의 경로·해시도 같이 바꿔요.

## 운영 감시

- **오류 기록**: 서버가 처리하지 못한 오류와 원우 화면에서 난 오류를 모아 대학원장이 관리 › 오류에서 봐요. 같은 오류는 한 줄로 모여요.
- **상태 확인**: [`.github/workflows/uptime.yml`](../.github/workflows/uptime.yml)이 15분마다 `/api/health`를 봐요. 세 번 다 대답이 없으면 이슈를 열고(알림 메일), 다시 대답하면 닫아요. 공개 저장소라 60일 동안 저장소에 변화가 없으면 GitHub가 예약 실행을 멈춰요 — 그때는 Actions 탭에서 다시 켜요.
- **운영 지표**: 관리 › 통계 위쪽 (최근 8주 · 학교별 최근 4주).

## DB (Neon) 요금

Neon Launch(쓴 만큼) 플랜이에요. 무료 플랜은 한 달 100 CU-시간을 넘으면 다음 달까지 DB가 멈춰요(2026-12에 한 번 멈춤).

- 콘솔 설정: 계산 크기 0.25 ~ 0.5 CU · 5분 쉬면 잠들기 켬 · 지출 한도 $25 (넘으면 메일만)
- DB는 쓰는 동안만 켜져 있어야 요금이 적어요. 알림 작업([`ReminderJob`](../backend/src/main/java/com/anam3/push/ReminderJob.java))은 1분마다 깨지만 DB는 다음 알림 시각이 됐을 때, 원우가 무언가 바꿨을 때([`ReminderWake`](../backend/src/main/java/com/anam3/push/ReminderWake.java)), 6시간에 한 번만 봐요
- 주기적으로 DB를 보는 작업을 더할 때는 DB가 잠들 틈을 남겨 주세요 (5분 넘게 조용해야 잠들어요)
- DB가 멈추면: 상태 확인([`uptime.yml`](../.github/workflows/uptime.yml))이 3시간마다 `/api/health/db` 를 보고 "🚨 DB 가 대답하지 않아요" 이슈를 열어요(메일이 가요). 앱은 끝없이 기다리지 않고 "서버에 잠깐 문제가 생겼어요"를 보여 줘요

## DB 백업

서버가 **매일 새벽 5시(한국 시간)** 에 모든 표를 CSV 로 떠서 zip 하나로 묶어 사진 저장소(R2)의 `backups/db/` 에 올려요. 14일이 지난 백업은 지워요.
따로 넣을 비밀 값은 없어요 — 서버가 이미 가진 DB 연결과 R2 키를 써요 ([`DbBackupService`](../backend/src/main/java/com/anam3/ops/DbBackupService.java)).

- 대학원장: 관리 › **운영** 에서 마지막 백업 시각 · 내려받기 · [지금 백업] (10분에 한 번)
- R2 설정이 없으면(서버 폴더 저장소) 다시 배포할 때 백업이 사라져요 — 운영 화면에 경고가 떠요
- 백업이 실패하면 오류 기록에 "작업: DB 백업"으로 남아요

복구 (새 DB 에):

1. 빈 DB 를 만들고 이 서버를 그 `DATABASE_URL` 로 한 번 띄운다 → 표가 백업과 같은 버전까지 만들어진다 (`_backup.txt` 의 `flyway_version`)
2. zip 을 풀고, `psql` 로 그 DB 에 들어가 표마다 넣는다 (외래 키 순서 상관없이):

```sql
SET session_replication_role = replica;  -- 넣는 동안 외래 키 검사를 끈다
\copy members FROM 'members.csv' WITH (FORMAT csv, HEADER true)
-- … 다른 표도 같은 방식 (flyway_schema_history 는 건너뛴다)
SET session_replication_role = origin;
-- 번호 이어 붙이기: 표마다
SELECT setval(pg_get_serial_sequence('members', 'id'), COALESCE(MAX(id), 1)) FROM members;
```

Neon 자체의 되돌리기(지난 시점으로 복구)도 있어요 — Neon 콘솔 › Branches › Restore. 짧은 기간 안의 실수는 이쪽이 더 빨라요.

## 앱

앱(안드로이드·아이폰)은 서버 화면을 그대로 열어서, 웹을 배포하면 앱에도 바로 반영돼요.
앱 기능(네이티브 플러그인)을 바꿨을 때만 앱을 새로 빌드해서 올려요.

- 안드로이드: [android-release.md](android-release.md)
- 아이폰: [ios-sideload.md](ios-sideload.md)
