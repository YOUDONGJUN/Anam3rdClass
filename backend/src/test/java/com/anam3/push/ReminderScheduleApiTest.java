package com.anam3.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.anam3.hand.HandService;
import com.anam3.meetup.MeetupSeriesService;
import com.anam3.meetup.MeetupService;
import com.anam3.ops.ErrorLogService;
import com.anam3.settlement.SettlementService;
import com.anam3.storage.PhotoUploads;
import com.anam3.support.ApiTestSupport;

/**
 * 알림 작업은 다음 알림 시각까지 DB 를 건드리지 않는다 (DB 가 잠들게).
 * 다음 알림 시각을 맞게 잡는지, 원우가 무언가 바꾸면 다시 보는지 (T0 = 3/2(월) 18:00 한국 시간)
 */
class ReminderScheduleApiTest extends ApiTestSupport {

    /** 3/3(화) 01:00 한국 시간 */
    private static final Instant NIGHT = T0.plus(Duration.ofHours(7));
    /** 3/3(화) 08:00 한국 시간 */
    private static final Instant MORNING = T0.plus(Duration.ofHours(14));

    @Autowired
    PushNotifier notifier;
    @Autowired
    MeetupSeriesService series;
    @Autowired
    SettlementService settlements;
    @Autowired
    NotificationService notificationService;
    @Autowired
    MeetupService meetupService;
    @Autowired
    PhotoUploads photoUploads;
    @Autowired
    ErrorLogService errorLog;
    @Autowired
    HandService hands;
    @Autowired
    ReminderWake wake;

    private ReminderJob job;

    @BeforeEach
    void freshJob() {
        job = new ReminderJob(notifier, notificationService, meetupService, photoUploads, errorLog, hands, series,
                settlements, wake, clock);
    }

    @Test
    void 마감_30분_전_모임_1시간_전_10분_전_순서로_다음_알림_시각을_잡는다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 61);
        // 23:00 모임 · 21:00 마감 · 최소 2명
        long id = createMeetup(host, 2, null, Duration.ofHours(5), Duration.ofHours(3), null);
        assertThat(notifier.nextReminderAt(T0)).isEqualTo(T0.plus(Duration.ofMinutes(150))); // 마감 30분 전

        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk()); // 성사
        assertThat(notifier.nextReminderAt(T0)).isEqualTo(T0.plus(Duration.ofHours(4))); // 모임 1시간 전

        clock.set(T0.plus(Duration.ofHours(4)));
        assertThat(notifier.remindMeetups()).isEqualTo(1);
        assertThat(notifier.nextReminderAt(clock.instant())).isEqualTo(T0.plus(Duration.ofMinutes(290))); // 10분 전

        clock.set(T0.plus(Duration.ofMinutes(290)));
        assertThat(notifier.remindSoon()).isEqualTo(1);
        assertThat(notifier.nextReminderAt(clock.instant())).isNull(); // 더 기다리는 알림이 없다
    }

    @Test
    void 밤에_미룬_새_3교시_알림이_있으면_아침_8시에_본다() throws Exception {
        clock.set(NIGHT);
        String host = signup("godae", "김고대", 61);
        createMeetup(host, null, null, Duration.ofHours(20), Duration.ofHours(19), null); // 밤에 열었다 → 아침에 알린다
        assertThat(notifier.nextReminderAt(NIGHT)).isEqualTo(MORNING);

        clock.set(MORNING);
        assertThat(notifier.announceHeld()).isEqualTo(1);
        assertThat(notifier.nextReminderAt(MORNING)).isNull();
    }

    @Test
    void 정기_3교시는_모임_3시간_뒤에_다음_회차를_열러_본다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String body = meetupJson("목요일 수업 끝나고", 3, null, T0.plus(Duration.ofHours(3)), T0.plus(Duration.ofHours(2)),
                null, "SCHOOL").replaceFirst("\\{", "{\"repeatWeekly\":true,");
        post("/api/meetups", host, body).andExpect(status().isCreated());
        assertThat(series.nextRollOverAt(T0)).isEqualTo(T0.plus(Duration.ofHours(6)));

        clock.set(T0.plus(Duration.ofHours(6)));
        assertThat(series.rollOver()).isEqualTo(1);
        assertThat(series.nextRollOverAt(clock.instant())).isEqualTo(T0.plus(Duration.ofDays(7).plusHours(6)));
    }

    @Test
    void 정산은_3일_뒤에_다시_알리러_보고_그때가_밤이면_아침_8시에_본다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 61);
        long id = createMeetup(host, 2, null, Duration.ofHours(5), Duration.ofHours(3), null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        Instant after = T0.plus(Duration.ofMinutes(330)); // 3/2 23:30 모인 뒤
        clock.set(after);
        post("/api/meetups/" + id + "/settlement", host,
                "{\"total\":20000,\"refs\":[%d]}".formatted(participantRef(host, id, 1))).andExpect(status().isOk());
        assertThat(settlements.nextAutoRemindAt(after)).isEqualTo(after.plus(Duration.ofDays(3))); // 3/5 23:30

        // 그때 서버가 못 보고 밤(3/6 00:30)이 됐다 → 아침 8시
        Instant night = after.plus(Duration.ofDays(3)).plusSeconds(3600);
        clock.set(night);
        assertThat(settlements.autoRemind()).isZero();
        Instant morning = after.plus(Duration.ofDays(3)).plus(Duration.ofMinutes(510)); // 3/6 08:00
        assertThat(settlements.nextAutoRemindAt(night)).isEqualTo(morning);

        clock.set(morning);
        assertThat(settlements.autoRemind()).isEqualTo(1);
        assertThat(settlements.nextAutoRemindAt(morning)).isNull(); // 한 번만
    }

    @Test
    void 기다리는_알림이_없으면_6시간_뒤에_한_번_본다() {
        job.run();
        assertThat(job.nextCheckAt()).isEqualTo(T0.plus(ReminderJob.MAX_SLEEP));
    }

    @Test
    void 쓰기_요청만_알림_작업을_깨운다() throws Exception {
        String host = signup("godae", "김고대", 61);
        wake.takeChanged();
        get("/api/me", host).andExpect(status().isOk());
        assertThat(wake.takeChanged()).isFalse();
        registerDevice(host, "host-phone");
        assertThat(wake.takeChanged()).isTrue();
    }

    @Test
    void 알림_작업은_때가_되거나_원우가_무언가_바꿨을_때만_DB_를_본다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 61);
        registerDevice(anam, "anam-phone");
        long id = createMeetup(host, 2, null, Duration.ofHours(5), Duration.ofHours(3), null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        pushes.clear();

        job.run(); // 서버가 켜지고 처음
        assertThat(job.nextCheckAt()).isEqualTo(T0.plus(Duration.ofHours(4))); // 모임 1시간 전까지 쉰다

        // 원우를 거치지 않고(API 없이) 모임을 50분 뒤로 당긴다: 알림 작업은 모른다
        jdbc.update("update meetups set meet_at = ?, deadline_at = ?, created_at = ? where id = ?",
                Timestamp.from(T0.plus(Duration.ofMinutes(50))), Timestamp.from(T0.plus(Duration.ofMinutes(30))),
                Timestamp.from(T0.minus(Duration.ofDays(1))), id);
        clock.advance(Duration.ofMinutes(1));
        job.run();
        assertThat(pushes.to("anam-phone")).isEmpty(); // 때가 아니라 DB 를 보지 않았다

        registerDevice(host, "host-phone"); // 원우가 무언가 바꿨다
        clock.advance(Duration.ofMinutes(1));
        job.run();
        assertThat(pushes.to("anam-phone")).extracting(PushMessage::type).containsExactly(PushType.REMINDER);
    }
}
