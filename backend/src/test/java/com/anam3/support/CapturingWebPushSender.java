package com.anam3.support;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.anam3.push.PushMessage;
import com.anam3.push.PushSender;
import com.anam3.push.web.WebPushSender;
import com.anam3.push.web.WebSubscription;

/** 테스트용 웹 푸시: 보내는 대신 (푸시 주소, 알림)을 기억한다. dead 로 정한 주소는 "구독이 끝난 브라우저"처럼 답한다 */
public class CapturingWebPushSender implements WebPushSender {

    public record Sent(String endpoint, PushMessage message) {
    }

    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private final Set<String> dead = ConcurrentHashMap.newKeySet();

    @Override
    public PushSender.Result send(WebSubscription subscription, PushMessage message) {
        if (dead.contains(subscription.endpoint())) {
            return PushSender.Result.INVALID_TOKEN;
        }
        sent.add(new Sent(subscription.endpoint(), message));
        return PushSender.Result.SENT;
    }

    @Override
    public String publicKey() {
        return "BTestPublicKey";
    }

    public List<PushMessage> to(String endpoint) {
        return sent.stream().filter(s -> s.endpoint().equals(endpoint)).map(Sent::message).toList();
    }

    public void markDead(String endpoint) {
        dead.add(endpoint);
    }

    public void clear() {
        sent.clear();
        dead.clear();
    }
}
