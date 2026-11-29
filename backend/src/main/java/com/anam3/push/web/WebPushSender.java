package com.anam3.push.web;

import com.anam3.push.PushMessage;
import com.anam3.push.PushSender;

/** 브라우저 하나에 웹 푸시 보내기. 운영은 HttpWebPushSender, 테스트는 CapturingWebPushSender */
public interface WebPushSender {

    PushSender.Result send(WebSubscription subscription, PushMessage message);

    /** 브라우저가 구독할 때 쓰는 서버 공개 키 (base64url, 65바이트) */
    String publicKey();
}
