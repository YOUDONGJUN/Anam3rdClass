package com.anam3.auth.apple;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.anam3.common.ApiException;
import com.anam3.common.AppProperties;
import com.anam3.common.AppleDeveloperKey;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

/**
 * Apple 로그인. identity token 은 Apple 공개 키(JWKS)로 서명 · 발급자 · 대상(앱 번들 ID) · 만료 · nonce 를 확인한다.
 * refresh token 받기와 연결 풀기는 Apple 개발자 키(APPLE_TEAM_ID · APPLE_KEY_ID · APPLE_PRIVATE_KEY)로 만든 client_secret 이 필요하다
 */
@Component
public class HttpAppleClient implements AppleClient {

    private static final Logger log = LoggerFactory.getLogger(HttpAppleClient.class);
    static final String ISSUER = "https://appleid.apple.com";
    private static final String KEYS_URL = ISSUER + "/auth/keys";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final String bundleId;
    private final AppleDeveloperKey key;
    private final Clock clock;
    private final RestClient rest;
    private final DefaultJWTProcessor<SecurityContext> processor;

    public HttpAppleClient(AppProperties props, Clock clock) {
        this.bundleId = props.appleBundleId();
        this.key = props.appleKey() == null ? null : AppleDeveloperKey.of(props.appleKey());
        this.clock = clock;

        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.rest = RestClient.builder().requestFactory(factory).build();

        JWKSource<SecurityContext> keys;
        try {
            keys = JWKSourceBuilder.<SecurityContext>create(URI.create(KEYS_URL).toURL()).retrying(true).build();
        } catch (java.net.MalformedURLException e) {
            throw new IllegalStateException(e);
        }
        this.processor = new DefaultJWTProcessor<>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keys));
        processor.setJWTClaimsSetVerifier(new DefaultJWTClaimsVerifier<>(bundleId,
                new JWTClaimsSet.Builder().issuer(ISSUER).build(), Set.of("sub", "exp", "iat", "nonce")));
        if (key == null) {
            log.info("Apple 개발자 키가 없어 Apple 로그인 탈퇴 시 연결 해제(revoke)는 하지 않습니다");
        }
    }

    @Override
    public String verify(String identityToken, String nonce) {
        JWTClaimsSet claims;
        try {
            claims = processor.process(identityToken, null);
        } catch (Exception e) { // 서명 · 만료 · 대상이 틀리거나 Apple 공개 키를 못 받음
            log.info("Apple 로그인 토큰을 확인하지 못했습니다: {}", e.getMessage());
            throw failed();
        }
        Object tokenNonce = claims.getClaim("nonce");
        if (!(tokenNonce instanceof String n) || !n.equals(sha256(nonce))) {
            throw failed();
        }
        String sub = claims.getSubject();
        if (sub == null || sub.isBlank() || sub.length() > 255) {
            throw failed();
        }
        return sub;
    }

    @Override
    public String refreshToken(String authorizationCode) {
        if (key == null || authorizationCode == null || authorizationCode.isBlank()) {
            return null;
        }
        MultiValueMap<String, String> form = clientForm();
        form.add("code", authorizationCode);
        form.add("grant_type", "authorization_code");
        try {
            Map<String, Object> res = rest.post()
                    .uri(ISSUER + "/auth/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JSON);
            return res != null && res.get("refresh_token") instanceof String token ? token : null;
        } catch (RestClientResponseException e) {
            log.warn("Apple refresh token 을 받지 못했습니다: {} {}", e.getStatusCode().value(), e.getResponseBodyAsString());
            return null;
        } catch (RestClientException e) {
            log.warn("Apple refresh token 을 받지 못했습니다: {}", e.getMessage());
            return null;
        }
    }

    @Override
    public void revoke(String refreshToken) {
        if (key == null || refreshToken == null) {
            return;
        }
        MultiValueMap<String, String> form = clientForm();
        form.add("token", refreshToken);
        form.add("token_type_hint", "refresh_token");
        try {
            rest.post()
                    .uri(ISSUER + "/auth/revoke")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("Apple 로그인 연결을 풀지 못했습니다: {}", e.getMessage());
        }
    }

    private MultiValueMap<String, String> clientForm() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", bundleId);
        form.add("client_secret", clientSecret());
        return form;
    }

    /** Apple 이 정한 client_secret: 팀 ID 가 발급하고 앱 번들 ID 가 주인인, 짧게 쓰는 JWT */
    private String clientSecret() {
        Instant now = clock.instant();
        return key.sign(new JWTClaimsSet.Builder()
                .issuer(key.teamId())
                .subject(bundleId)
                .audience(ISSUER)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(Duration.ofMinutes(5))))
                .build());
    }

    static ApiException failed() {
        return ApiException.badRequest("APPLE_LOGIN_FAILED", "Apple 로그인에 실패했어요. 다시 시도해 주세요");
    }

    /** 앱이 Apple 에 넘긴 nonce 는 원래 값의 SHA-256 (소문자 16진수) */
    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
