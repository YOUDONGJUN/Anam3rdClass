package com.anam3.push;

import com.anam3.push.web.WebSubscription;

/** 알림 받을 기기 하나: 누구의 기기인지, 그 사람이 끈 알림 종류, 토큰(웹이면 푸시 주소와 키) */
public record PushTarget(Long memberId, String pushOff, String token, String platform, String p256dh,
        String authSecret) {

    public PushTarget(Long memberId, String pushOff, String token) {
        this(memberId, pushOff, token, "android", null, null);
    }

    public boolean isWeb() {
        return PushDevice.WEB.equals(platform);
    }

    public boolean isIos() {
        return PushDevice.IOS.equals(platform);
    }

    public WebSubscription webSubscription() {
        return new WebSubscription(token, p256dh, authSecret);
    }
}
