# 아이폰 유니버설 링크: 체크인 QR · 공유 링크를 앱으로 열기

- 날짜: 2026-12-15
- 상태: 개발 중
- PR: (아직)

## 배경 (어떤 문제였나)

체크인 QR(`/meetups/12/checkin?c=0427`)이나 카톡으로 공유한 3교시 링크를 눌렀을 때, 안드로이드는 앱 링크(assetlinks.json)로 앱이 열리지만 아이폰은 사파리가 열렸다. 사파리에는 로그인이 안 되어 있어서 체크인하려면 다시 로그인해야 했다.

## 정한 것

- **서버**: `/.well-known/apple-app-site-association` 을 내준다. `APPLE_TEAM_ID` 로 `팀ID.kr.anam3.app` 을 넣고, 안드로이드 앱 링크와 같은 `/meetups/*` · `/notices/*` 만 앱으로 연다. 팀 ID 가 없으면 빈 목록 (사파리로 열린다).
- **앱 권한**: `applinks:anam3.onrender.com` 은 앱스토어 업로드 워크플로(`ios-release.yml`)가 **프로파일에 연결된 도메인 권한이 있을 때만** `App.entitlements` 에 붙인다. 없는데 붙이면 서명이 실패해서 업로드 자체가 막히므로, 없으면 경고만 남긴다.
- **프로파일**: `signing-setup.py` 가 번들 ID 에 연결된 도메인(`ASSOCIATED_DOMAINS`) 기능도 켠다. 이미 출시용 인증서가 있으니 `--profile-only` 로 **인증서는 그대로 두고 프로파일만** 다시 만들고 `IOS_PROFILE` Secret 만 바꾼다.
- **앱 안**: 링크로 열리면 지금 있는 `appUrlOpen` 처리(`lib/native.ts`)가 그 화면으로 보낸다. SceneDelegate 가 이미 Capacitor 로 넘기고 있어서 손댈 것 없음.

## 버린 대안과 이유

- **`App.entitlements` 에 바로 넣기**: 지금 Secrets 의 프로파일에는 이 권한이 없어서, 프로파일을 다시 만들기 전까지 앱스토어 업로드가 전부 실패한다.
- **`--force` 로 다시 만들기**: 배포 인증서까지 새로 만든다 (계정당 개수 제한). 프로파일만 바꾸면 된다.
- **워크플로에서 API 로 기능을 켜고 프로파일 만들기**: 올릴 때마다 Apple 계정 설정을 건드리게 된다. 한 번 손으로 돌리는 스크립트에 둔다.
- **서명 없는 설치 파일(ios.yml)에도 붙이기**: 무료 계정 서명은 이 권한을 못 쓴다.

## 결과

- 서버 테스트: `PushApiTest.아이폰_유니버설_링크_확인_파일`
- 운영: 배포 뒤 `https://anam3.onrender.com/.well-known/apple-app-site-association` 확인
- 앱에 실제로 켜지려면: `signing-setup.py --profile-only --set-github-secrets` 한 번 → iOS 앱스토어 업로드 실행 → 새 TestFlight 빌드
