package com.anam3.push.web;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/**
 * 브라우저 하나의 푸시 구독: 푸시 주소(endpoint) + 브라우저 공개 키(p256dh) + 인증 비밀(auth).
 * 서버가 이 주소로 직접 요청을 보내므로, 알려진 푸시 서비스 주소만 받는다 (내부 주소로 요청을 보내게 하는 공격 방지)
 */
public record WebSubscription(String endpoint, String p256dh, String auth) {

    /** 브라우저 푸시 서비스: 크롬·엣지(구글), 파이어폭스(모질라), 사파리·아이폰(애플), 윈도우 */
    private static final List<String> HOSTS = List.of("fcm.googleapis.com", "android.googleapis.com",
            "updates.push.services.mozilla.com", "push.services.mozilla.com", "web.push.apple.com");
    private static final List<String> HOST_SUFFIXES = List.of(".push.apple.com", ".notify.windows.com",
            ".push.services.mozilla.com");

    /** 알려진 푸시 서비스의 https 주소이고, 키가 형식에 맞는지 */
    public static boolean isValid(String endpoint, String p256dh, String auth) {
        if (endpoint == null || p256dh == null || auth == null || endpoint.length() > 1024) {
            return false;
        }
        try {
            URI uri = URI.create(endpoint.strip());
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            boolean knownHost = HOSTS.contains(host) || HOST_SUFFIXES.stream().anyMatch(host::endsWith);
            if (!"https".equals(uri.getScheme()) || !knownHost || uri.getUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) {
                return false;
            }
            byte[] key = WebPushCrypto.unb64(p256dh);
            byte[] secret = WebPushCrypto.unb64(auth);
            WebPushCrypto.publicKey(key);
            return secret.length == 16;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** VAPID 토큰의 aud: 푸시 서비스의 origin */
    public String audience() {
        URI uri = URI.create(endpoint);
        return uri.getScheme() + "://" + uri.getHost();
    }
}
