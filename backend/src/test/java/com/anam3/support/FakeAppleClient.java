package com.anam3.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.anam3.auth.apple.AppleClient;
import com.anam3.common.ApiException;

/**
 * 테스트용 Apple: identity token "apple-token-{key}" 를 key 별로 늘 같은 Apple 사용자 번호로 바꿔 준다.
 * nonce 는 "nonce-ok" 만 맞다고 한다. authorization code "apple-code-{key}" 는 refresh token "apple-rt-{key}" 가 된다.
 * 연결을 푼(revoke) refresh token 을 기억한다
 */
public class FakeAppleClient implements AppleClient {

    public static final String NONCE = "nonce-ok";
    private final List<String> revoked = new CopyOnWriteArrayList<>();

    public static String token(String key) {
        return "apple-token-" + key;
    }

    public static String code(String key) {
        return "apple-code-" + key;
    }

    public static String sub(String key) {
        return "000123." + key;
    }

    @Override
    public String verify(String identityToken, String nonce) {
        if (identityToken == null || !identityToken.startsWith("apple-token-") || !NONCE.equals(nonce)) {
            throw ApiException.badRequest("APPLE_LOGIN_FAILED", "Apple 로그인에 실패했어요. 다시 시도해 주세요");
        }
        return sub(identityToken.substring("apple-token-".length()));
    }

    @Override
    public String refreshToken(String authorizationCode) {
        return authorizationCode != null && authorizationCode.startsWith("apple-code-")
                ? "apple-rt-" + authorizationCode.substring("apple-code-".length())
                : null;
    }

    @Override
    public void revoke(String refreshToken) {
        revoked.add(refreshToken);
    }

    public List<String> revoked() {
        return List.copyOf(revoked);
    }

    public void clear() {
        revoked.clear();
    }
}
