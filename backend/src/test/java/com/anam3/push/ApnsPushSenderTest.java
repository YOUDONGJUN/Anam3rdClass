package com.anam3.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.anam3.common.AppleDeveloperKey;
import com.nimbusds.jose.util.JSONObjectUtils;

/** APNs: 보내는 내용과 응답 처리 (실제로 보내지는 않는다) */
class ApnsPushSenderTest {

    private static String p8() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(gen.generateKeyPair().getPrivate().getEncoded());
        return "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----";
    }

    private static ApnsPushSender sender() throws Exception {
        AppleDeveloperKey key = new AppleDeveloperKey("TEAM123456", "KEY1234567", p8());
        return new ApnsPushSender(key, "kr.anam3.app", false, Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    @SuppressWarnings("unchecked")
    void 알림_내용에_제목_본문과_누르면_열_화면을_넣는다() throws Exception {
        Map<String, Object> json = JSONObjectUtils.parse(ApnsPushSender.payload(
                new PushMessage(PushType.JOIN, "치맥 번개", "한 명이 참여했어요", "/meetups/12", "meetup-12")));
        Map<String, Object> aps = (Map<String, Object>) json.get("aps");
        assertThat((Map<String, Object>) aps.get("alert")).containsEntry("title", "치맥 번개").containsEntry("body", "한 명이 참여했어요");
        assertThat(aps).containsEntry("sound", "default").containsEntry("thread-id", "meetup-12");
        assertThat(json).containsEntry("path", "/meetups/12").containsEntry("type", "JOIN");
    }

    @Test
    void 지운_앱이나_틀린_토큰은_지우고_나머지는_실패로() throws Exception {
        ApnsPushSender sender = sender();
        assertThat(sender.result(200, "")).isEqualTo(PushSender.Result.SENT);
        assertThat(sender.result(410, "{\"reason\":\"Unregistered\"}")).isEqualTo(PushSender.Result.INVALID_TOKEN);
        assertThat(sender.result(400, "{\"reason\":\"BadDeviceToken\"}")).isEqualTo(PushSender.Result.INVALID_TOKEN);
        assertThat(sender.result(400, "{\"reason\":\"DeviceTokenNotForTopic\"}")).isEqualTo(PushSender.Result.INVALID_TOKEN);
        assertThat(sender.result(403, "{\"reason\":\"ExpiredProviderToken\"}")).isEqualTo(PushSender.Result.FAILED);
        assertThat(sender.result(429, "{\"reason\":\"TooManyRequests\"}")).isEqualTo(PushSender.Result.FAILED);
        assertThat(sender.result(500, "oops")).isEqualTo(PushSender.Result.FAILED);
    }

    @Test
    void p8_키는_줄바꿈_그대로_역슬래시n_base64_모두_읽는다() throws Exception {
        String pem = p8();
        new AppleDeveloperKey("T", "K", pem);
        new AppleDeveloperKey("T", "K", pem.replace("\n", "\\n"));
        new AppleDeveloperKey("T", "K", Base64.getEncoder().encodeToString(pem.getBytes()));
    }
}
