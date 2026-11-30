package com.anam3.push;

/**
 * 아이폰 기기 하나에 알림 보내기 (APNs 기기 토큰). 운영은 ApnsPushSender, Apple 개발자 키가 없으면 로그만.
 * 안드로이드(Firebase)는 PushSender
 */
@FunctionalInterface
public interface IosPushSender {

    PushSender.Result send(String token, PushMessage message);
}
