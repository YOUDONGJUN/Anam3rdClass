package com.anam3.common;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 의 app.* 설정. 대부분 환경변수로 덮어쓴다 (README 참고).
 */
@ConfigurationProperties("app")
public record AppProperties(Jwt jwt, Owner owner, Kakao kakao, Mail mail, Cors cors, Support support, Push push,
        Review review, Android android, Apple apple) {

    public record Jwt(String secret, Duration ttl) {
    }

    /** 대학원장(최고 관리자). 이 학교 이메일로 인증한 계정이 대학원장이 된다 */
    public record Owner(String email) {
    }

    /**
     * 카카오 디벨로퍼스 > 앱 > 플랫폼 키 > REST API 키 / 클라이언트 시크릿.
     * appId(앱 ID, 숫자)는 앱(안드로이드)에서 카카오톡으로 로그인할 때 그 토큰이 우리 앱 것인지 확인하는 데 쓴다.
     * jsKey(JavaScript 키)는 웹 화면의 "카카오톡으로 보내기"에 쓴다 — 원래 화면에 드러나는 값이고, 카카오에 등록한 JavaScript SDK 도메인에서만 동작한다
     */
    public record Kakao(String restApiKey, String clientSecret, String appId, String jsKey) {
    }

    /** 인증 메일 보내는 사람 주소 (비우면 SMTP 아이디) */
    public record Mail(String from) {
    }

    /** 프론트를 다른 도메인에 따로 배포할 때만 필요 */
    public record Cors(List<String> allowedOrigins) {
    }

    /** 약관·문의 화면에 보이는 연락처 이메일 (앱스토어 심사에 필요) */
    public record Support(String email) {
    }

    /**
     * 앱 푸시 알림. firebaseServiceAccount: Firebase 서비스 계정 키(JSON 그대로 또는 base64). 없으면 보내지 않고 로그만.
     * reminders: 때가 된 알림(마감 30분 전 · 모임 1시간 전 · 밤사이 미룬 알림)을 1분마다 찾을지 (테스트에서는 끈다)
     */
    public record Push(String firebaseServiceAccount, Boolean reminders) {
    }

    /**
     * 스토어 심사용 계정 (이메일 + 비밀번호 로그인). 둘 다 있을 때만 서버가 시작하면서 만든다.
     * code: 심사관이 Apple 로 로그인한 뒤 학교 이메일 칸에 이 계정 메일을 넣으면 메일 없이 통과하는 인증코드 (숫자 6자리,
     * 없으면 비밀번호에서 만든다 — {@link AppProperties#reviewCode()})
     */
    public record Review(String email, String password, String code) {
    }

    /** 안드로이드 앱 링크(공유 링크를 앱으로 열기) 확인용: 앱 패키지와 서명 인증서 SHA-256 지문 */
    public record Android(String packageName, List<String> certSha256) {
    }

    /**
     * Apple 개발자 키 (.p8) 하나로 아이폰 푸시(APNs)와 Apple 로그인 연결 해제를 한다.
     * Certificates, Identifiers & Profiles > Keys 에서 "Apple Push Notifications service" 와 "Sign in with Apple" 을 켠 키.
     * bundleId: 아이폰 앱 번들 ID (Apple 로그인 토큰의 aud). apnsSandbox: 개발용 APNs 서버로 보낼지 (스토어 · TestFlight 는 false)
     */
    public record Apple(String teamId, String keyId, String privateKey, String bundleId, Boolean apnsSandbox) {
    }

    /** 문의 이메일 (없으면 null) */
    public String supportEmail() {
        return support == null ? null : Emails.normalizeOrNull(support.email());
    }

    public List<String> corsAllowedOrigins() {
        if (cors == null || cors.allowedOrigins() == null) {
            return List.of();
        }
        return cors.allowedOrigins().stream().filter(s -> s != null && !s.isBlank()).toList();
    }

    /** 대학원장 이메일 (소문자, 없으면 null) */
    public String ownerEmail() {
        return owner == null ? null : Emails.normalizeOrNull(owner.email());
    }

    /** 카카오 앱 ID (없거나 숫자가 아니면 null) */
    public Long kakaoAppId() {
        if (kakao == null || kakao.appId() == null || kakao.appId().isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(kakao.appId().strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 카카오 JavaScript 키 (없으면 null) — 웹의 카카오톡 공유 */
    public String kakaoJsKey() {
        return kakao == null || isBlank(kakao.jsKey()) ? null : kakao.jsKey().strip();
    }

    /** Firebase 서비스 계정 키 (없으면 null) */
    public String firebaseServiceAccount() {
        return push == null || push.firebaseServiceAccount() == null || push.firebaseServiceAccount().isBlank()
                ? null : push.firebaseServiceAccount();
    }

    /** 심사용 계정 이메일 (소문자, 없으면 null) */
    public String reviewEmail() {
        return review == null ? null : Emails.normalizeOrNull(review.email());
    }

    public String reviewPassword() {
        return review == null || review.password() == null || review.password().isBlank() ? null : review.password();
    }

    /**
     * 심사관용 고정 인증코드 (심사용 계정이 없으면 null — 쓰지 않는다). REVIEW_CODE(숫자 6자리)를 넣지 않았으면
     * 심사용 비밀번호의 SHA-256 앞 4바이트로 만든 숫자 6자리 — 비밀번호를 아는 사람(심사 메모)만 안다
     */
    public String reviewCode() {
        String password = reviewPassword();
        if (reviewEmail() == null || password == null) {
            return null;
        }
        if (!isBlank(review.code())) {
            String code = review.code().strip();
            return code.matches("\\d{6}") ? code : null;
        }
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(password.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int n = java.nio.ByteBuffer.wrap(hash).getInt() & Integer.MAX_VALUE;
            return String.format(Locale.ROOT, "%06d", n % 1_000_000);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 심사관용 고정 인증코드로 통과하는 메일인지 (심사용 계정 메일 + 코드가 있을 때만) */
    public boolean isReviewCodeEmail(String email) {
        return email != null && reviewCode() != null && email.equals(reviewEmail());
    }

    public String appleBundleId() {
        return apple == null || apple.bundleId() == null || apple.bundleId().isBlank()
                ? "kr.anam3.app" : apple.bundleId().strip();
    }

    /** Apple 개발자 키 (팀 ID · 키 ID · .p8 내용이 다 있을 때만, 아니면 null) */
    public Apple appleKey() {
        if (apple == null || isBlank(apple.teamId()) || isBlank(apple.keyId()) || isBlank(apple.privateKey())) {
            return null;
        }
        return apple;
    }

    /** 아이폰 유니버설 링크 확인용 앱 ID "팀ID.번들ID" (팀 ID 가 없거나 이상하면 null) */
    public String iosAppId() {
        if (apple == null || isBlank(apple.teamId())) {
            return null;
        }
        String team = apple.teamId().strip().toUpperCase(Locale.ROOT);
        if (!team.matches("[0-9A-Z]{10}")) {
            return null;
        }
        String bundle = isBlank(apple.bundleId()) ? "kr.anam3.app" : apple.bundleId().strip();
        return team + "." + bundle;
    }

    public boolean apnsSandbox() {
        return apple != null && Boolean.TRUE.equals(apple.apnsSandbox());
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    public String androidPackage() {
        return android == null || android.packageName() == null || android.packageName().isBlank()
                ? "kr.anam3.app" : android.packageName().strip();
    }

    /** 앱 서명 인증서 SHA-256 지문. 콜론 유무·대소문자와 상관없이 받아 "AB:CD:…" 꼴로 맞춘다 (잘못된 값은 뺀다) */
    public List<String> androidCertSha256() {
        if (android == null || android.certSha256() == null) {
            return List.of();
        }
        return android.certSha256().stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.replace(":", "").strip().toUpperCase(Locale.ROOT))
                .filter(s -> s.matches("[0-9A-F]{64}"))
                .map(s -> String.join(":", s.split("(?<=\\G..)")))
                .distinct()
                .toList();
    }
}
