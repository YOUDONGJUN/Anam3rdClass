package com.anam3.push;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.anam3.common.AppleDeveloperKey;
import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.jwt.JWTClaimsSet;

/**
 * Apple 푸시 서버(APNs, HTTP/2)로 아이폰 앱에 알림을 보낸다. Firebase 를 거치지 않는다.
 * 인증은 Apple 개발자 키(.p8)로 서명한 토큰 — Apple 이 20분~1시간마다 새로 만들라고 해서 40분마다 바꾼다.
 */
public class ApnsPushSender implements IosPushSender {

    private static final Logger log = LoggerFactory.getLogger(ApnsPushSender.class);
    static final String PRODUCTION = "https://api.push.apple.com";
    static final String SANDBOX = "https://api.sandbox.push.apple.com";
    private static final Duration TOKEN_TTL = Duration.ofMinutes(40);
    /** apns-collapse-id 는 64바이트까지 */
    private static final int MAX_COLLAPSE_BYTES = 64;

    private final AppleDeveloperKey key;
    private final String host;
    private final String topic;
    private final Clock clock;
    private final HttpClient http;

    private String providerToken;
    private Instant providerTokenAt = Instant.EPOCH;

    public ApnsPushSender(AppleDeveloperKey key, String bundleId, boolean sandbox, Clock clock) {
        this.key = key;
        this.host = sandbox ? SANDBOX : PRODUCTION;
        this.topic = bundleId;
        this.clock = clock;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        log.info("아이폰 푸시: APNs {} 로 보냅니다 ({})", sandbox ? "개발 서버" : "운영 서버", bundleId);
    }

    @Override
    public PushSender.Result send(String token, PushMessage message) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(host + "/3/device/" + token))
                .timeout(Duration.ofSeconds(10))
                .header("authorization", "bearer " + providerToken())
                .header("apns-topic", topic)
                .header("apns-push-type", "alert")
                .header("apns-priority", "10")
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload(message), StandardCharsets.UTF_8));
        if (message.tag() != null && message.tag().getBytes(StandardCharsets.UTF_8).length <= MAX_COLLAPSE_BYTES) {
            request.header("apns-collapse-id", message.tag()); // 같은 tag 의 알림은 새 것으로 바뀐다
        }
        HttpResponse<String> res;
        try {
            res = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            log.warn("아이폰 푸시를 보내지 못했습니다: {}", e.getMessage());
            return PushSender.Result.FAILED;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return PushSender.Result.FAILED;
        }
        return result(res.statusCode(), res.body());
    }

    /** APNs 응답 → 결과. 앱을 지웠거나 토큰이 바뀐 기기는 INVALID_TOKEN (지운다) */
    PushSender.Result result(int status, String body) {
        if (status == 200) {
            return PushSender.Result.SENT;
        }
        String reason = reason(body);
        // 410: 앱을 지움. 400 BadDeviceToken: 토큰이 틀림 · DeviceTokenNotForTopic: 다른 앱의 토큰
        if (status == 410 || "BadDeviceToken".equals(reason) || "DeviceTokenNotForTopic".equals(reason)) {
            return PushSender.Result.INVALID_TOKEN;
        }
        if (status == 403 && ("ExpiredProviderToken".equals(reason) || "InvalidProviderToken".equals(reason))) {
            clearProviderToken();
        }
        log.warn("아이폰 푸시를 보내지 못했습니다: {} {}", status, reason);
        return PushSender.Result.FAILED;
    }

    /** 알림 내용. path · type 은 알림을 누르면 앱이 여는 화면 (lib/native.ts — 안드로이드 data 와 같은 이름) */
    static String payload(PushMessage message) {
        Map<String, Object> aps = new LinkedHashMap<>();
        aps.put("alert", Map.of("title", message.title(), "body", message.body()));
        aps.put("sound", "default");
        if (message.tag() != null) {
            aps.put("thread-id", message.tag()); // 알림 센터에서 같은 3교시 알림끼리 묶는다
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("aps", aps);
        body.put("path", message.path());
        body.put("type", message.type().name());
        return JSONObjectUtils.toJSONString(body);
    }

    private static String reason(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        try {
            return JSONObjectUtils.parse(body).get("reason") instanceof String r ? r : "";
        } catch (java.text.ParseException e) {
            return "";
        }
    }

    private synchronized String providerToken() {
        Instant now = clock.instant();
        if (providerToken == null || !now.isBefore(providerTokenAt.plus(TOKEN_TTL))) {
            providerToken = key.sign(new JWTClaimsSet.Builder()
                    .issuer(key.teamId())
                    .issueTime(Date.from(now))
                    .build());
            providerTokenAt = now;
        }
        return providerToken;
    }

    private synchronized void clearProviderToken() {
        providerToken = null;
    }
}
