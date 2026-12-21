# 아이폰 앱 앱스토어 출시

Mac 이 없어서 서명 준비는 윈도우에서 스크립트로, 빌드·서명·업로드는 GitHub 의 Mac 서버(`.github/workflows/ios-release.yml`)에서 해요.
폰에 직접 까는 서명 없는 .ipa 는 그대로 [ios-sideload.md](ios-sideload.md) 예요.

## 1. 한 번만 (Apple 개발자 가입이 승인된 뒤)

1. **API 키**: App Store Connect › 사용자 및 액세스 › 통합 › App Store Connect API › 팀 키 › **+**
   - 이름 아무거나, 액세스 **관리자(Admin)** (인증서·프로파일을 만들려면 관리자여야 해요)
   - `.p8` 파일은 **한 번만** 받을 수 있어요 → `~/anam3-keys/` 에 보관
   - 키 ID, 발급자 ID(Issuer ID)를 적어 둬요
2. **서명 준비**: 번들 ID 등록 · 배포 인증서 · App Store 프로파일을 만들고 GitHub Secrets 7개를 넣어요
   ```
   python -m pip install cryptography
   python frontend/ios/signing-setup.py --key-id <키 ID> --issuer-id <발급자 ID> --p8 <.p8 경로> --set-github-secrets
   ```
   만든 파일(인증서 개인 키 포함)은 `~/anam3-keys/ios/` 에 저장돼요 — 저장소 밖, 따로 백업
   - 번들 ID 에 **푸시 알림 · Apple 로그인 · 연결된 도메인** 기능도 켜요 (프로파일에 권한이 들어가야 해서 프로파일보다 먼저)
   - 기능을 켜기 전에 만든 프로파일이면 `--profile-only` 로 프로파일만 다시 만들어요 (인증서는 그대로, Secret 은 `IOS_PROFILE` 만 바꿔요).
     업로드 워크플로가 권한이 없으면 알려 줘요
3. **푸시 · Apple 로그인 키** (서버용, API 로는 못 만들어서 손으로):
   developer.apple.com › Certificates, Identifiers & Profiles › **Keys** › **+**
   - 이름 아무거나, **Apple Push Notifications service (APNs)** 와 **Sign in with Apple** 둘 다 체크
     (Sign in with Apple 의 Configure 에서 Primary App ID 는 `kr.anam3.app`)
   - `.p8` 은 **한 번만** 받을 수 있어요 → `~/anam3-keys/` 에 보관
   - Render 환경변수: `APPLE_TEAM_ID`(팀 ID) · `APPLE_KEY_ID`(이 키의 ID) · `APPLE_PRIVATE_KEY`(.p8 내용 그대로)
4. **앱 만들기**: App Store Connect › 앱 › **+** › 신규 앱
   - 플랫폼 iOS · 이름 `안암3교시` · 기본 언어 한국어 · 번들 ID `kr.anam3.app` · SKU `anam3` · 전체 액세스

## 2. 올리기

GitHub › Actions › **iOS 앱스토어 업로드** › Run workflow → 10~30분 뒤 App Store Connect › TestFlight 에 빌드가 보여요.

- 앱 버전은 `project.pbxproj` 의 `MARKETING_VERSION` ([app-versions.md](app-versions.md))
- 빌드 번호는 워크플로 실행 번호로 저절로 올라가요 (같은 번호를 두 번 못 올려서)

## 3. 심사 제출 (App Store Connect › 앱 › 1.x 제출 준비 중)

| 항목 | 넣을 것 |
|---|---|
| 스크린샷 | 6.9인치 iPhone (1320×2868 또는 1290×2796) 3장 이상. iPhone 전용 앱이라 iPad 스크린샷은 필요 없어요 |
| 개인정보처리방침 URL | `https://anam3.onrender.com/privacy` |
| 지원 URL | `https://anam3.onrender.com` |
| 앱 개인정보 | Play 데이터 보안과 같은 내용 ([android-release.md](android-release.md) 4번). 추적 안 함 |
| 연령 등급 | 설문에서 술 언급 "자주", 사용자끼리 소통 있음 |
| 앱 심사 정보 | 로그인 필요 → 심사용 계정 `REVIEW_EMAIL` / `REVIEW_PASSWORD`, 메모 "첫 화면 › 이메일로 로그인 · 가입". Apple 로그인으로 들어오면 재학 인증 칸에 `REVIEW_EMAIL` + 고정 코드(`REVIEW_CODE`, [deployment.md](deployment.md))도 적어 줘요 (심사 지침 2.1) |
| 수출 규정 | 묻지 않아요 (`Info.plist` 의 `ITSAppUsesNonExemptEncryption = false`) |

빌드를 고르고 **심사에 제출** → 보통 24~48시간.

두 번째 버전부터는 위 항목이 이어지므로 GitHub › Actions › **iOS 심사 제출** › Run workflow 로 끝나요. 빌드 처리가 끝난 뒤 돌리면 버전 만들기 · 빌드 붙이기 · 출시 노트 · 심사 제출을 해 주고, 승인되면 자동 출시돼요 (`submit` 을 끄면 준비만).

## 앱스토어 빌드에만 있는 것

- **푸시 알림**: 서버가 Apple 푸시 서버(APNs)로 바로 보내요 (Firebase 안 씀). `APPLE_*` 환경변수가 있어야 해요
- **Apple 로그인**: 첫 화면 맨 위 "Apple로 계속하기". 처음이면 카카오처럼 학교 이메일로 재학 인증을 거치고,
  이미 가입한 학교 이메일이면 그 계정에 이어져요. 탈퇴하면 Apple 연결도 풀어요 (심사 지침 5.1.1)
  - 이름은 Apple 에서 받아 가입 화면에서 다시 묻지 않아요 (심사 지침 4.0 — Apple 로그인 뒤 이름·이메일을 또 묻지 않기).
    Apple 은 처음 로그인할 때만 이름을 주고, 이름을 안 줬거나 규칙(한글·영문 2~20자)에 안 맞으면 그때만 물어요
  - 심사관은 학교 메일이 없어요 → 재학 인증 칸에 심사용 계정 메일을 넣으면 메일 없이 고정 코드로 통과하고, 그 계정에 Apple 이 이어져요
- **유니버설 링크**: 체크인 QR · 공유한 3교시 링크(`https://anam3.onrender.com/meetups/…`)를 폰 카메라나 카톡에서 누르면
  사파리 대신 앱이 열려요. 서버의 `/.well-known/apple-app-site-association`(`APPLE_TEAM_ID` 필요)과
  앱의 `applinks:anam3.onrender.com` 권한이 짝이에요. 권한은 프로파일에 **연결된 도메인**이 있을 때만 워크플로가 붙여요
  (없으면 경고만 남기고 링크는 사파리로 열려요 → 아래 명령으로 프로파일만 다시 만들고 다시 올리면 돼요)
  ```
  python frontend/ios/signing-setup.py --key-id <키 ID> --issuer-id <발급자 ID> --p8 <.p8 경로> --profile-only --set-github-secrets
  ```
- 두 기능은 권한(`App.entitlements`)이 필요해서 업로드 워크플로가 붙여요. 서명 없이 만드는 설치 파일(ios.yml)에는 없어서
  앱이 알림을 "못 씀"으로 보여 주고 Apple 버튼도 숨겨요 (`Info.plist` `AnamStoreBuild`)

## 1년마다

배포 인증서와 프로파일이 1년 뒤 만료돼요 → 같은 명령에 `--force` 를 붙여 다시 돌리면 새로 만들고 Secrets 도 바꿔요.
