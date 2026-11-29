package com.anam3.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.KeyPair;
import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.anam3.push.web.WebPushCrypto;
import com.anam3.support.ApiTestSupport;

/** 웹 푸시: 브라우저 구독 · 알려진 푸시 서비스만 · 앱과 같은 알림을 받는다 */
class WebPushApiTest extends ApiTestSupport {

    private static final String FCM = "https://fcm.googleapis.com/fcm/send/abc123";
    private static final String APPLE = "https://web.push.apple.com/QGuQyavXutnMH";

    private static String subscription(String endpoint) {
        KeyPair browser = WebPushCrypto.newKeyPair();
        byte[] auth = new byte[16];
        new java.security.SecureRandom().nextBytes(auth);
        return """
                {"endpoint":"%s","p256dh":"%s","auth":"%s"}
                """.formatted(endpoint, WebPushCrypto.b64(WebPushCrypto.rawPublic(browser.getPublic())),
                WebPushCrypto.b64(auth));
    }

    @Test
    void 브라우저를_구독하면_앱처럼_알림을_받는다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String joiner = signup("anam", "이안암", 60);
        get("/api/push/web-key", host).andExpect(status().isOk()).andExpect(jsonPath("$.publicKey").isNotEmpty());

        post("/api/me/push/web", host, subscription(FCM)).andExpect(status().isNoContent());
        post("/api/me/push/web", host, subscription(FCM)).andExpect(status().isNoContent()); // 다시 알려도 하나
        assertThat(jdbc.queryForObject("select count(*) from push_devices where platform = 'web'", Integer.class))
                .isEqualTo(1);

        long id = createMeetup(host, 3, null, Duration.ofHours(5), Duration.ofHours(3), null);
        post("/api/meetups/" + id + "/join", joiner, null).andExpect(status().isOk());

        assertThat(webPushes.to(FCM)).extracting(PushMessage::type).containsExactly(PushType.JOIN);
        assertThat(pushes.all()).isEmpty(); // 앱 기기는 없다
    }

    @Test
    void 구독이_끝난_브라우저는_지운다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String joiner = signup("anam", "이안암", 60);
        post("/api/me/push/web", host, subscription(APPLE)).andExpect(status().isNoContent());
        webPushes.markDead(APPLE);

        long id = createMeetup(host, 3, null, Duration.ofHours(5), Duration.ofHours(3), null);
        post("/api/meetups/" + id + "/join", joiner, null).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("select count(*) from push_devices", Integer.class)).isZero();
    }

    @Test
    void 알려진_푸시_서비스_주소만_받는다() throws Exception {
        String me = signup("godae", "김고대", 61);
        for (String bad : new String[] { "http://fcm.googleapis.com/fcm/send/x", "https://169.254.169.254/latest",
                "https://evil.example.com/push", "https://fcm.googleapis.com.evil.com/x",
                "https://user@fcm.googleapis.com/x", "https://fcm.googleapis.com:8443/x" }) {
            post("/api/me/push/web", me, subscription(bad)).andExpect(status().isBadRequest());
        }
        post("/api/me/push/web", me, """
                {"endpoint":"%s","p256dh":"not-a-key","auth":"AAAAAAAAAAAAAAAAAAAAAA"}
                """.formatted(FCM)).andExpect(status().isBadRequest());
        post("/api/me/push/web", null, subscription(FCM)).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select count(*) from push_devices", Integer.class)).isZero();
    }

    @Test
    void 로그아웃하면_구독을_지운다() throws Exception {
        String me = signup("godae", "김고대", 61);
        post("/api/me/push/web", me, subscription(FCM)).andExpect(status().isNoContent());
        post("/api/push/unregister", null, "{\"token\":\"" + FCM + "\"}").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from push_devices", Integer.class)).isZero();
    }
}
