package com.anam3.support;

import java.util.List;

import com.anam3.push.IosPushSender;
import com.anam3.push.PushMessage;
import com.anam3.push.PushSender;

/** 테스트용 아이폰 푸시 (APNs 대신): 안드로이드(CapturingPushSender)와 따로 기억해서 어느 쪽으로 갔는지 볼 수 있다 */
public class CapturingIosPushSender implements IosPushSender {

    private final CapturingPushSender inner = new CapturingPushSender();

    @Override
    public PushSender.Result send(String token, PushMessage message) {
        return inner.send(token, message);
    }

    public List<PushMessage> to(String token) {
        return inner.to(token);
    }

    public void markDead(String token) {
        inner.markDead(token);
    }

    public void clear() {
        inner.clear();
    }
}
