package com.anam3.auth.apple;

/** Apple 로그인 (아이폰 앱). 운영은 HttpAppleClient, 테스트는 FakeAppleClient */
public interface AppleClient {

    /**
     * 앱이 받은 identity token 을 확인하고 Apple 사용자 번호(sub)를 돌려준다.
     * nonce 는 앱이 만든 원래 값 — 토큰 안에는 그 SHA-256 이 들어 있어야 한다 (다른 데서 가로챈 토큰을 못 쓰게)
     */
    String verify(String identityToken, String nonce);

    /**
     * 앱이 받은 authorization code 로 refresh token 을 받는다 (탈퇴할 때 연결을 풀려고 둔다).
     * Apple 개발자 키가 없거나 실패하면 null — 로그인은 그대로 된다
     */
    String refreshToken(String authorizationCode);

    /** 탈퇴: 이 앱과 Apple 계정의 연결을 푼다 (실패해도 탈퇴는 그대로) */
    void revoke(String refreshToken);
}
