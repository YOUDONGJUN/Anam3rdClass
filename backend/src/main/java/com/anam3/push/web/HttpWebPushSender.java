package com.anam3.push.web;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.anam3.push.PushMessage;
import com.anam3.push.PushSender;

/**
 * 웹 푸시를 브라우저 푸시 서비스로 보낸다 (RFC 8030 + 8291 + 8292).
 * 404·410 은 구독이 끝난 브라우저 → 지운다.
 */
public class HttpWebPushSender implements WebPushSender {

    private static final Logger log = LoggerFactory.getLogger(HttpWebPushSender.class);
    /** 푸시 서비스가 못 전하면 하루까지 들고 있다가 버린다 */
    private static final int TTL_SECONDS = 24 * 60 * 60;
    /** Topic 머리글: base64url 글자 32자까지 (같은 Topic 의 안 받은 알림은 새 것으로 바뀐다) */
    private static final Pattern TOPIC = Pattern.compile("[A-Za-z0-9_-]{1,32}");

    private final VapidKeys keys;
    private final String subject;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public HttpWebPushSender(VapidKeys keys, String subject, Clock clock) {
        this.keys = keys;
        this.subject = subject;
        this.clock = clock;
    }

    @Override
    public String publicKey() {
        return keys.publicKey();
    }

    @Override
    public PushSender.Result send(WebSubscription sub, PushMessage message) {
        try {
            byte[] body = WebPushCrypto.encrypt(payload(message).getBytes(StandardCharsets.UTF_8),
                    WebPushCrypto.unb64(sub.p256dh()), WebPushCrypto.unb64(sub.auth()));
            long exp = clock.instant().getEpochSecond() + 12 * 60 * 60;
            String jwt = WebPushCrypto.vapidJwt(sub.audience(), subject, exp, keys.keyPair().getPrivate());
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(sub.endpoint()))
                    .timeout(Duration.ofSeconds(10))
                    .header("TTL", String.valueOf(TTL_SECONDS))
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("Urgency", "high")
                    .header("Authorization", "vapid t=" + jwt + ", k=" + keys.publicKey())
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body));
            if (message.tag() != null && TOPIC.matcher(message.tag()).matches()) {
                req.header("Topic", message.tag());
            }
            HttpResponse<String> res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
            int code = res.statusCode();
            if (code >= 200 && code < 300) {
                return PushSender.Result.SENT;
            }
            if (code == 404 || code == 410) {
                return PushSender.Result.INVALID_TOKEN;
            }
            log.warn("웹 푸시를 보내지 못했습니다: {} {}", code, shorten(res.body()));
            return PushSender.Result.FAILED;
        } catch (IOException | IllegalArgumentException e) {
            log.warn("웹 푸시를 보내지 못했습니다: {}", e.getMessage());
            return PushSender.Result.FAILED;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return PushSender.Result.FAILED;
        }
    }

    /** 서비스 워커(public/sw.js)가 읽는 내용 */
    static String payload(PushMessage m) {
        return "{\"type\":\"" + json(m.type().name()) + "\",\"title\":\"" + json(m.title()) + "\",\"body\":\""
                + json(m.body()) + "\",\"path\":\"" + json(m.path()) + "\",\"tag\":\"" + json(m.tag()) + "\"}";
    }

    private static String json(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    private static String shorten(String s) {
        return s == null ? "" : s.length() > 200 ? s.substring(0, 200) : s;
    }
}
