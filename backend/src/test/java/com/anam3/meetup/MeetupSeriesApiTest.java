package com.anam3.meetup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import com.anam3.push.PushMessage;
import com.anam3.push.PushType;
import com.anam3.support.ApiTestSupport;

/** 정기 3교시: 지난 회차가 모이고 3시간 뒤 다음 주 회차를 연다 · 겹치면 건너뛴다 · 멈출 수 있다 */
@TestPropertySource(properties = "app.meetup.overlap-check=true")
class MeetupSeriesApiTest extends ApiTestSupport {

    @Autowired
    MeetupSeriesService series;

    private long weekly(String token, Duration meetIn, Duration deadlineIn) throws Exception {
        String body = meetupJson("목요일 수업 끝나고", 3, null, T0.plus(meetIn), T0.plus(deadlineIn), null, "SCHOOL")
                .replaceFirst("\\{", "{\"repeatWeekly\":true,");
        return ((Number) read(post("/api/meetups", token, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.series.active").value(true))
                .andExpect(jsonPath("$.series.canStop").value(true)), "$.id")).longValue();
    }

    private List<Long> seriesMeetups() {
        return jdbc.queryForList("select id from meetups where series_id is not null order by meet_at", Long.class);
    }

    private List<PushMessage> seriesPushes(String device) {
        return pushes.to(device).stream().filter(m -> m.type() == PushType.SERIES).toList();
    }

    @Test
    void 지난_회차가_모이고_나면_다음_주_회차를_연다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        registerDevice(host, "host-phone");
        long first = weekly(host, Duration.ofHours(3), Duration.ofHours(2));
        get("/api/meetups/" + first, anam).andExpect(jsonPath("$.series.active").value(true))
                .andExpect(jsonPath("$.series.canStop").value(false))
                .andExpect(jsonPath("$.series.nextAt").value(T0.plus(Duration.ofDays(7).plusHours(3)).toString()));
        get("/api/meetups", anam).andExpect(jsonPath("$[0].weekly").value(true));

        // 아직 이르다
        clock.advance(Duration.ofHours(5));
        assertThat(series.rollOver()).isZero();
        // 모임 시간 3시간 뒤
        clock.advance(Duration.ofHours(1));
        assertThat(series.rollOver()).isEqualTo(1);
        assertThat(series.rollOver()).isZero(); // 한 번만

        List<Long> ids = seriesMeetups();
        assertThat(ids).hasSize(2);
        Instant meetAt = T0.plus(Duration.ofDays(7).plusHours(3));
        get("/api/meetups/" + ids.get(1), anam).andExpect(jsonPath("$.title").value("목요일 수업 끝나고"))
                .andExpect(jsonPath("$.meetAt").value(meetAt.toString()))
                .andExpect(jsonPath("$.deadlineAt").value(meetAt.minus(Duration.ofHours(1)).toString()))
                .andExpect(jsonPath("$.participantCount").value(1))
                .andExpect(jsonPath("$.hosting").value(false));
        assertThat(seriesPushes("host-phone")).extracting(PushMessage::body)
                .containsExactly("이번 주 정기 3교시를 열었어요 · 내용을 바꾸려면 수정해 주세요");
    }

    @Test
    void 그_시간에_다른_3교시가_있으면_그_주는_건너뛴다() throws Exception {
        String host = signup("godae", "김고대", 61);
        registerDevice(host, "host-phone");
        weekly(host, Duration.ofHours(3), Duration.ofHours(2));
        // 다음 주 같은 시간에 이미 다른 3교시를 열어 둠
        createMeetup(host, 3, null, Duration.ofDays(7).plusHours(3), Duration.ofDays(7).plusHours(2), null);
        clock.advance(Duration.ofHours(6));

        assertThat(series.rollOver()).isZero();
        assertThat(seriesMeetups()).hasSize(1);
        assertThat(seriesPushes("host-phone").getFirst().body()).startsWith("이번 주 정기 3교시는 열지 않았어요");
        // 그다음 주는 연다
        clock.advance(Duration.ofDays(7));
        assertThat(series.rollOver()).isEqualTo(1);
    }

    @Test
    void 연_사람이_멈추면_더_열지_않는다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        long first = weekly(host, Duration.ofHours(3), Duration.ofHours(2));
        post("/api/meetups/" + first + "/series/stop", anam, null).andExpect(status().isForbidden());
        post("/api/meetups/" + first + "/series/stop", host, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.series.active").value(false));
        clock.advance(Duration.ofHours(6));
        assertThat(series.rollOver()).isZero();

        long plain = createMeetup(host, 3, null, Duration.ofDays(2), Duration.ofDays(1), null);
        get("/api/meetups/" + plain, host).andExpect(jsonPath("$.series").doesNotExist());
        post("/api/meetups/" + plain + "/series/stop", host, null).andExpect(status().isBadRequest());
    }

    @Test
    void 두_회차_연속_모이지_않으면_멈추고_연_사람이_다시_켠다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        registerDevice(host, "host-phone");
        long first = weekly(host, Duration.ofHours(3), Duration.ofHours(2)); // 최소 3명 — 아무도 안 와서 무산
        clock.advance(Duration.ofHours(6));
        assertThat(series.rollOver()).isEqualTo(1); // 한 회차만 지났다
        clock.advance(Duration.ofDays(7)); // 두 번째 회차도 무산
        assertThat(series.rollOver()).isZero();
        assertThat(seriesPushes("host-phone").getLast().body()).startsWith("2주 연속 모이지 않아 정기 3교시를 멈췄어요");

        long second = seriesMeetups().getLast();
        get("/api/meetups/" + second, anam).andExpect(jsonPath("$.series.canResume").value(false));
        post("/api/meetups/" + second + "/series/resume", anam, null).andExpect(status().isForbidden());
        post("/api/meetups/" + second + "/series/resume", host, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.series.active").value(true))
                .andExpect(jsonPath("$.series.canStop").value(true));
        // 다시 켜기 전 회차는 세지 않으니 바로 다음 회차를 연다
        assertThat(series.rollOver()).isEqualTo(1);
        assertThat(seriesMeetups()).hasSize(3);
        get("/api/meetups/" + first, host).andExpect(jsonPath("$.series.active").value(true));
    }

    @Test
    void 회차를_넘겨받은_원우는_정기를_멈추지_않고_다음_회차는_정기를_연_원우로_열린다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        long first = weekly(host, Duration.ofHours(3), Duration.ofHours(2));
        post("/api/meetups/" + first + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + first + "/host", host, "{\"ref\":" + participantRef(host, first, 1) + "}")
                .andExpect(status().isOk());

        get("/api/meetups/" + first, anam).andExpect(jsonPath("$.hosting").value(true))
                .andExpect(jsonPath("$.series.canStop").value(false));
        get("/api/meetups/" + first, host).andExpect(jsonPath("$.series.canStop").value(true));
        post("/api/meetups/" + first + "/series/stop", anam, null).andExpect(status().isForbidden());

        clock.advance(Duration.ofHours(6));
        assertThat(series.rollOver()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select host_id from meetups where id = ?", Long.class,
                seriesMeetups().getLast())).isEqualTo(memberId("godae"));
    }
}
