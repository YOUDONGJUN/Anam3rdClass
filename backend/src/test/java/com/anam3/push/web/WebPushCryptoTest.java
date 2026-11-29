package com.anam3.push.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class WebPushCryptoTest {

    /** RFC 8291 5장의 예시를 그대로 넣으면 RFC 에 적힌 본문이 나와야 한다 (브라우저와 같은 방식인지) */
    @Test
    void matchesRfc8291Example() {
        KeyPair as = WebPushCrypto.keyPair(
                WebPushCrypto.unb64("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"),
                WebPushCrypto.unb64("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8"));
        byte[] uaPublic = WebPushCrypto.unb64(
                "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4");
        byte[] auth = WebPushCrypto.unb64("BTBZMqHH6r4Tts7J_aSIgg");
        byte[] salt = WebPushCrypto.unb64("DGv6ra1nlYgDCS1FRnbzlw");

        byte[] body = WebPushCrypto.encrypt("When I grow up, I want to be a watermelon".getBytes(StandardCharsets.UTF_8),
                uaPublic, auth, as, salt);

        assertThat(WebPushCrypto.b64(body)).isEqualTo("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlml"
                + "MoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWG"
                + "NWQexSgSxsj_Qulcy4a-fN");
    }

    @Test
    void browserCanDecryptWhatWeSend() throws Exception {
        KeyPair ua = WebPushCrypto.newKeyPair();
        byte[] auth = WebPushCrypto.randomBytes(16);
        byte[] message = "{\"title\":\"새 3교시\",\"body\":\"오늘 7시 안암\"}".getBytes(StandardCharsets.UTF_8);

        byte[] body = WebPushCrypto.encrypt(message, WebPushCrypto.rawPublic(ua.getPublic()), auth);

        assertThat(WebPushCrypto.decrypt(body, ua, auth)).isEqualTo(message);
    }

    @Test
    void vapidTokenIsVerifiableEs256() throws Exception {
        KeyPair vapid = WebPushCrypto.newKeyPair();
        String jwt = WebPushCrypto.vapidJwt("https://fcm.googleapis.com", "https://anam3.onrender.com", 1_800_000_000L,
                vapid.getPrivate());
        String[] parts = jwt.split("\\.");
        assertThat(parts).hasSize(3);
        assertThat(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8))
                .contains("\"aud\":\"https://fcm.googleapis.com\"").contains("\"exp\":1800000000");

        Signature verify = Signature.getInstance("SHA256withECDSAinP1363Format");
        verify.initVerify(vapid.getPublic());
        verify.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verify.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
    }

    @Test
    void rawKeysRoundTrip() {
        KeyPair pair = WebPushCrypto.newKeyPair();
        byte[] pub = WebPushCrypto.rawPublic(pair.getPublic());
        byte[] priv = WebPushCrypto.rawPrivate(pair.getPrivate());
        assertThat(pub).hasSize(65);
        assertThat(priv).hasSize(32);
        KeyPair again = WebPushCrypto.keyPair(priv, pub);
        assertThat(WebPushCrypto.rawPublic(again.getPublic())).isEqualTo(pub);
    }
}
