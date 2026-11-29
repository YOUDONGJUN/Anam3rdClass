package com.anam3.push.web;

import java.security.KeyPair;
import java.time.Clock;
import java.sql.Timestamp;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 웹 푸시 서명 키 (VAPID). 처음 필요할 때 만들어 DB(app_secrets)에 두고 계속 쓴다 — 환경변수를 따로 넣지 않아도 된다.
 * 키가 바뀌면 브라우저 구독이 모두 끊기므로 한 번 만든 키는 바꾸지 않는다.
 */
@Component
public class VapidKeys {

    private static final String PRIVATE = "vapid_private";
    private static final String PUBLIC = "vapid_public";

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private volatile KeyPair cached;
    private volatile String cachedPublic;

    public VapidKeys(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public KeyPair keyPair() {
        KeyPair pair = cached;
        if (pair == null) {
            synchronized (this) {
                if (cached == null) {
                    load();
                }
                pair = cached;
            }
        }
        return pair;
    }

    /** base64url 공개 키 (브라우저 applicationServerKey) */
    public String publicKey() {
        keyPair();
        return cachedPublic;
    }

    /** 테스트에서 DB 를 비운 뒤 */
    public synchronized void forget() {
        cached = null;
        cachedPublic = null;
    }

    private void load() {
        String priv = find(PRIVATE);
        String pub = find(PUBLIC);
        if (priv == null || pub == null) {
            KeyPair fresh = WebPushCrypto.newKeyPair();
            Timestamp now = Timestamp.from(clock.instant());
            try {
                jdbc.update("insert into app_secrets (name, secret_value, created_at) values (?, ?, ?)", PRIVATE,
                        WebPushCrypto.b64(WebPushCrypto.rawPrivate(fresh.getPrivate())), now);
                jdbc.update("insert into app_secrets (name, secret_value, created_at) values (?, ?, ?)", PUBLIC,
                        WebPushCrypto.b64(WebPushCrypto.rawPublic(fresh.getPublic())), now);
            } catch (DataIntegrityViolationException e) {
                // 다른 서버가 먼저 만들었다 → 그것을 쓴다
            }
            priv = find(PRIVATE);
            pub = find(PUBLIC);
        }
        cached = WebPushCrypto.keyPair(WebPushCrypto.unb64(priv), WebPushCrypto.unb64(pub));
        cachedPublic = pub;
    }

    private String find(String name) {
        List<String> found = jdbc.queryForList("select secret_value from app_secrets where name = ?", String.class, name);
        return found.isEmpty() ? null : found.getFirst();
    }
}
