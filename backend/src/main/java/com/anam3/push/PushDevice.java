package com.anam3.push;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.anam3.member.Member;

/**
 * 알림 받는 기기 하나. 안드로이드 앱은 Firebase 토큰, 아이폰 앱은 APNs 기기 토큰, 웹(web)은 브라우저 푸시 주소(endpoint)와 키.
 * 같은 기기에서 다른 사람이 로그인하면 그 사람 것으로 바뀐다
 */
@Entity
@Table(name = "push_devices")
public class PushDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    /** 안드로이드: Firebase 토큰, 아이폰: APNs 기기 토큰, 웹: 푸시 주소 */
    @Column(nullable = false, length = 1024, unique = true)
    private String token;

    /** android | ios | web */
    @Column(nullable = false, length = 10)
    private String platform;

    /** 웹만: 브라우저 공개 키 (base64url) */
    @Column(length = 200)
    private String p256dh;

    /** 웹만: 인증 비밀 (base64url) */
    @Column(name = "auth_secret", length = 100)
    private String authSecret;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** 앱이 마지막으로 토큰을 알려 준 때 (앱을 열 때마다) */
    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    protected PushDevice() {
    }

    public PushDevice(Member member, String token, String platform, Instant now) {
        this.member = member;
        this.token = token;
        this.platform = platform;
        this.createdAt = now;
        this.lastSeenAt = now;
    }

    /** 웹 브라우저 */
    public static PushDevice web(Member member, String endpoint, String p256dh, String authSecret, Instant now) {
        PushDevice device = new PushDevice(member, endpoint, WEB, now);
        device.p256dh = p256dh;
        device.authSecret = authSecret;
        return device;
    }

    public static final String WEB = "web";
    public static final String IOS = "ios";

    /** 다시 알려 옴: 로그인한 사람이 바뀌었으면 그 사람 것으로 */
    public void seen(Member member, String platform, Instant now) {
        this.member = member;
        this.platform = platform;
        this.lastSeenAt = now;
    }

    /** 웹 구독을 다시 알려 옴 (키가 바뀌었을 수 있다) */
    public void seenWeb(Member member, String p256dh, String authSecret, Instant now) {
        seen(member, WEB, now);
        this.p256dh = p256dh;
        this.authSecret = authSecret;
    }

    public Long getId() {
        return id;
    }

    public String getToken() {
        return token;
    }
}
