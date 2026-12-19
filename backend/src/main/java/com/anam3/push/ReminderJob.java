package com.anam3.push;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.anam3.meetup.MeetupService;
import com.anam3.storage.PhotoUploads;

/**
 * 때가 된 알림을 보낸다 (app.push.reminders=false 면 끈다 — 테스트).
 * 모집 마감 30분 전 · 모임 1시간 전 · 10분 전 · 정기 3교시 다음 회차 · 정산 다시 알리기 · 밤사이 미룬 알림 (아침 8시부터).
 * 1분마다 깨지만 DB 는 다음 알림 시각이 됐거나 원우가 무언가 바꿨을 때(ReminderWake)만 본다 — 그 사이 DB(Neon)가 잠들어 요금이 덜 나온다.
 * 하루 한 번(새벽 4시 30분) 30일 지난 알림함 알림, '성사된 3교시에서 나간 기록', 올리고 보내지 않은 사진을 지운다
 */
@Component
@ConditionalOnProperty(prefix = "app.push", name = "reminders", havingValue = "true", matchIfMissing = true)
public class ReminderJob {

    /** 기다리는 알림이 없어도 이만큼 지나면 한 번은 본다 (혹시 놓친 것이 있을까 봐) */
    static final Duration MAX_SLEEP = Duration.ofHours(6);
    /** 하나라도 실패하면 이만큼 뒤에 다시 본다 */
    static final Duration RETRY_AFTER = Duration.ofMinutes(10);

    private static final Logger log = LoggerFactory.getLogger(ReminderJob.class);

    private final PushNotifier notifier;
    private final NotificationService notifications;
    private final MeetupService meetupService;
    private final PhotoUploads photoUploads;
    private final com.anam3.ops.ErrorLogService errorLog;
    private final com.anam3.hand.HandService hands;
    private final com.anam3.meetup.MeetupSeriesService series;
    private final com.anam3.settlement.SettlementService settlements;
    private final ReminderWake wake;
    private final Clock clock;

    /** 다음에 DB 를 볼 때 (null: 서버가 켜지고 아직 안 봤다) */
    private Instant nextCheckAt;

    public ReminderJob(PushNotifier notifier, NotificationService notifications, MeetupService meetupService,
            PhotoUploads photoUploads, com.anam3.ops.ErrorLogService errorLog, com.anam3.hand.HandService hands,
            com.anam3.meetup.MeetupSeriesService series, com.anam3.settlement.SettlementService settlements,
            ReminderWake wake, Clock clock) {
        this.settlements = settlements;
        this.series = series;
        this.errorLog = errorLog;
        this.hands = hands;
        this.notifier = notifier;
        this.notifications = notifications;
        this.meetupService = meetupService;
        this.photoUploads = photoUploads;
        this.wake = wake;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void run() {
        Instant now = clock.instant();
        if (!wake.takeChanged() && nextCheckAt != null && now.isBefore(nextCheckAt)) {
            return; // 아직 때가 아니다 — DB 를 깨우지 않는다
        }
        nextCheckAt = sendDue(now);
    }

    /** 때가 된 알림을 보내고 다음에 DB 를 볼 때를 돌려준다. 하나가 실패해도 나머지는 보낸다 */
    Instant sendDue(Instant now) {
        boolean ok = attempt(notifier::remindDeadlines, "마감 알림을 찾다가");
        ok &= attempt(notifier::remindMeetups, "모임 1시간 전 알림을 찾다가");
        ok &= attempt(notifier::remindSoon, "모임 10분 전 알림을 찾다가");
        ok &= attempt(series::rollOver, "정기 3교시 다음 회차를 열다가");
        ok &= attempt(settlements::autoRemind, "정산을 저절로 다시 알리다가");
        ok &= attempt(notifier::announceHeld, "밤사이 미룬 알림을 보내다가");

        // 보내기 전 시각(now)으로 찾는다: 보내는 사이에 때가 된 알림도 놓치지 않는다
        Instant next = now.plus(MAX_SLEEP);
        try {
            next = Stream.of(notifier.nextReminderAt(now), series.nextRollOverAt(now), settlements.nextAutoRemindAt(now),
                    next).filter(t -> t != null).min(Instant::compareTo).orElseThrow();
        } catch (RuntimeException e) {
            log.warn("다음 알림 시각을 찾다가 문제가 생겼습니다", e);
            errorLog.recordServer(e, "작업: 다음 알림 시각을 찾다가");
            ok = false;
        }
        Instant retry = now.plus(RETRY_AFTER);
        return ok || next.isBefore(retry) ? next : retry;
    }

    /** 다음에 DB 를 볼 때 (테스트) */
    Instant nextCheckAt() {
        return nextCheckAt;
    }

    private boolean attempt(Runnable work, String doing) {
        try {
            work.run();
            return true;
        } catch (RuntimeException e) {
            log.warn("{} 문제가 생겼습니다", doing, e);
            errorLog.recordServer(e, "작업: " + doing);
            return false;
        }
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void purgeNotifications() {
        try {
            int n = notifications.purgeOld();
            if (n > 0) {
                log.info("30일 지난 알림 {}개를 지웠습니다", n);
            }
        } catch (RuntimeException e) {
            log.warn("지난 알림을 지우다가 문제가 생겼습니다", e);
            errorLog.recordServer(e, "작업: 지난 알림을 지우다가");
        }
        try {
            meetupService.purgeOldLeaves();
        } catch (RuntimeException e) {
            log.warn("지난 3교시 나간 기록을 지우다가 문제가 생겼습니다", e);
            errorLog.recordServer(e, "작업: 지난 3교시 나간 기록을 지우다가");
        }
        try {
            hands.purge();
        } catch (RuntimeException e) {
            log.warn("지난 손들기를 지우다가 문제가 생겼습니다", e);
            errorLog.recordServer(e, "작업: 지난 손들기를 지우다가");
        }
        try {
            int n = photoUploads.purge();
            if (n > 0) {
                log.info("올리고 보내지 않은 사진 {}장을 지웠습니다", n);
            }
        } catch (RuntimeException e) {
            log.warn("보내지 않은 사진을 지우다가 문제가 생겼습니다", e);
            errorLog.recordServer(e, "작업: 보내지 않은 사진을 지우다가");
        }
    }
}
