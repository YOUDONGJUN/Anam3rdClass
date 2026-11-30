package com.anam3.common;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * Apple 개발자 키 (.p8, ES256). 아이폰 푸시(APNs) 인증 토큰과 Apple 로그인 client_secret 을 서명한다.
 * 키 하나에 "Apple Push Notifications service" 와 "Sign in with Apple" 을 함께 켜 두면 둘 다 이 키로 된다
 */
public final class AppleDeveloperKey {

    private final String teamId;
    private final String keyId;
    private final ECDSASigner signer;

    public AppleDeveloperKey(String teamId, String keyId, String privateKeyPem) {
        this.teamId = teamId.strip();
        this.keyId = keyId.strip();
        try {
            this.signer = new ECDSASigner(parse(privateKeyPem));
        } catch (JOSEException e) {
            throw new IllegalStateException("APPLE_PRIVATE_KEY 로 서명할 수 없어요", e);
        }
    }

    public static AppleDeveloperKey of(AppProperties.Apple apple) {
        return new AppleDeveloperKey(apple.teamId(), apple.keyId(), apple.privateKey());
    }

    public String teamId() {
        return teamId;
    }

    /** 이 키로 서명한 JWT (헤더에 키 ID) */
    public String sign(JWTClaimsSet claims) {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(keyId).build(), claims);
        try {
            jwt.sign(signer);
        } catch (JOSEException e) {
            throw new IllegalStateException("Apple 키로 서명하지 못했어요", e);
        }
        return jwt.serialize();
    }

    /**
     * .p8 내용. 환경변수에 줄바꿈 그대로 · \n 으로 · 통째로 base64 로 넣어도 읽는다
     */
    static ECPrivateKey parse(String raw) {
        String text = raw.strip().replace("\\n", "\n");
        if (!text.contains("BEGIN")) {
            try {
                String decoded = new String(Base64.getDecoder().decode(text.replaceAll("\\s", "")), StandardCharsets.UTF_8);
                if (decoded.contains("BEGIN")) {
                    text = decoded;
                }
            } catch (IllegalArgumentException e) {
                // 머리글 없이 키 본문(base64)만 넣은 경우: 그대로 읽는다
            }
        }
        String base64 = text.replaceAll("-----(BEGIN|END) [A-Z ]*-----", "").replaceAll("\\s", "");
        try {
            return (ECPrivateKey) KeyFactory.getInstance("EC")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (GeneralSecurityException | IllegalArgumentException | ClassCastException e) {
            throw new IllegalStateException("APPLE_PRIVATE_KEY 는 Apple 개발자 키(.p8) 내용이어야 해요", e);
        }
    }
}
