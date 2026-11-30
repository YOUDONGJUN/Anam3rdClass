package com.anam3.push;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import org.springframework.beans.factory.annotation.Value;

import com.anam3.common.AppProperties;
import com.anam3.common.AppleDeveloperKey;
import com.anam3.push.web.HttpWebPushSender;
import com.anam3.push.web.VapidKeys;
import com.anam3.push.web.WebPushSender;

/**
 * 앱 푸시: 안드로이드는 Firebase 키, 아이폰은 Apple 개발자 키가 있으면 진짜로 보내고, 없으면 로그만 남긴다.
 * 마감 알림용 스케줄러도 켠다
 */
@Configuration
@EnableScheduling
public class PushConfig {

    private static final Logger log = LoggerFactory.getLogger(PushConfig.class);

    @Bean
    PushSender pushSender(AppProperties props, Clock clock) {
        String serviceAccount = props.firebaseServiceAccount();
        if (serviceAccount == null) {
            log.info("FIREBASE_SERVICE_ACCOUNT 가 없어 앱 푸시를 보내지 않고 로그에만 남깁니다");
            return new LoggingPushSender();
        }
        return new FcmPushSender(serviceAccount, clock);
    }

    @Bean
    IosPushSender iosPushSender(AppProperties props, Clock clock) {
        AppProperties.Apple apple = props.appleKey();
        if (apple == null) {
            log.info("APPLE_TEAM_ID · APPLE_KEY_ID · APPLE_PRIVATE_KEY 가 없어 아이폰 푸시를 보내지 않고 로그에만 남깁니다");
            LoggingPushSender logging = new LoggingPushSender();
            return logging::send;
        }
        return new ApnsPushSender(AppleDeveloperKey.of(apple), props.appleBundleId(), props.apnsSandbox(), clock);
    }

    /** 웹 푸시: 서명 키는 서버가 처음에 만들어 DB 에 둔다. subject 는 푸시 서비스가 연락할 수 있는 이 서비스 주소 */
    @Bean
    WebPushSender webPushSender(VapidKeys keys, Clock clock,
            @Value("${app.public-url:https://anam3.onrender.com}") String publicUrl) {
        return new HttpWebPushSender(keys, publicUrl.strip().replaceAll("/+$", ""), clock);
    }

    @Bean
    PushDispatcher pushDispatcher() {
        return new AsyncPushDispatcher();
    }
}
