package com.anam3.meetup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.anam3.push.PushMessage;
import com.anam3.push.PushType;
import com.anam3.settlement.SettlementService;
import com.anam3.support.ApiTestSupport;

/**
 * 모인 뒤의 빈틈: 정산(톡방 안내 줄 · 저절로 다시 알리기 · 탈퇴) · 끝난 톡방 · 부르기 알림 · 후기 시각 · 노쇼 · 원우 활동
 * (docs/planning/2026-12-08-flow-gaps.md). T0 = 3/2(월) 18:00 한국 시간, 3교시는 23:00 에 모인다
 */
class AfterMeetupGapsApiTest extends ApiTestSupport {

    private static final Duration MEET_IN = Duration.ofHours(5);
    /** 모인 뒤: 3/2 23:30 */
    private static final Instant AFTER = T0.plus(MEET_IN).plus(Duration.ofMinutes(30));

    @Autowired
    SettlementService settlements;

    private String host;   // 김고대
    private String anam;   // 이안암
    private String horang; // 박호랑
    private long meetupId;

    @BeforeEach
    void users() throws Exception {
        host = signup("godae", "김고대", 61);
        anam = signup("anam", "이안암", 61);
        horang = signup("horang", "박호랑", 61);
        registerDevice(host, "host-phone");
        registerDevice(anam, "anam-phone");
        registerDevice(horang, "horang-phone");
    }

    /** 김고대가 열고 이안암 · 박호랑이 참여해 성사된 3교시 (23:00) */
    private void gathered() throws Exception {
        meetupId = createMeetup(host, 2, null, MEET_IN, Duration.ofHours(3), null);
        post("/api/meetups/" + meetupId + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + meetupId + "/join", horang, null).andExpect(status().isOk());
    }

    private String settlementUrl() {
        return "/api/meetups/" + meetupId + "/settlement";
    }

    private String chatUrl() {
        return "/api/meetups/" + meetupId + "/chat";
    }

    private List<String> bodies(String device, PushType type) {
        return pushes.to(device).stream().filter(p -> p.type() == type).map(PushMessage::body).toList();
    }

    // ---------- 정산 ----------

    @Test
    void 정산을_요청하면_톡방에_안내_줄이_남고_3일_뒤_한_번_저절로_다시_알린다() throws Exception {
        gathered();
        clock.set(AFTER);
        post(settlementUrl(), host, "{\"total\":30000,\"refs\":[%d,%d]}".formatted(participantRef(host, meetupId, 1),
                participantRef(host, meetupId, 2))).andExpect(status().isOk());
        get(chatUrl(), anam)
                .andExpect(jsonPath("$.messages[-1].kind").value("SETTLE"))
                .andExpect(jsonPath("$.messages[-1].body").value("10000"));
        get(settlementUrl().replace("/settlement", ""), host)
                .andExpect(jsonPath("$.settlement.autoRemind").value(true))
                .andExpect(jsonPath("$.settlement.autoRemindAt").value(AFTER.plus(Duration.ofDays(3)).toString()));
        put(settlementUrl() + "/sent", anam, "{\"sent\":true}").andExpect(status().isOk());
        pushes.clear();

        clock.set(AFTER.plus(Duration.ofDays(3)).minusSeconds(60));
        assertThat(settlements.autoRemind()).isZero();
        clock.set(AFTER.plus(Duration.ofDays(3)));
        assertThat(settlements.autoRemind()).isEqualTo(1);
        assertThat(bodies("horang-phone", PushType.SETTLE)).containsExactly("아직 안 보낸 정산이 있어요 · 1인 10,000원");
        assertThat(bodies("anam-phone", PushType.SETTLE)).isEmpty(); // 이미 보냈다
        assertThat(settlements.autoRemind()).isZero(); // 한 번만
    }

    @Test
    void 저절로_다시_알리기를_끄면_보내지_않고_밤에도_보내지_않는다() throws Exception {
        gathered();
        clock.set(AFTER);
        post(settlementUrl(), host, "{\"total\":30000,\"refs\":[%d]}".formatted(participantRef(host, meetupId, 1)))
                .andExpect(status().isOk());
        put(settlementUrl() + "/auto-remind", anam, "{\"on\":false}").andExpect(status().isForbidden());
        put(settlementUrl() + "/auto-remind", host, "{\"on\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.settlement.autoRemind").value(false))
                .andExpect(jsonPath("$.settlement.autoRemindAt").doesNotExist());
        clock.set(AFTER.plus(Duration.ofDays(4)));
        assertThat(settlements.autoRemind()).isZero();

        put(settlementUrl() + "/auto-remind", host, "{\"on\":true}").andExpect(status().isOk());
        clock.set(AFTER.plus(Duration.ofDays(4)).plus(Duration.ofHours(1))); // 3/7 00:30 — 밤
        assertThat(settlements.autoRemind()).isZero();
        clock.set(AFTER.plus(Duration.ofDays(4)).plus(Duration.ofHours(9))); // 3/7 08:30
        assertThat(settlements.autoRemind()).isEqualTo(1);
    }

    @Test
    void 계산한_원우가_탈퇴하면_정산이_닫히고_보낼_원우에게_알린다() throws Exception {
        gathered();
        clock.set(AFTER);
        post(settlementUrl(), host, "{\"total\":30000,\"refs\":[%d,%d]}".formatted(participantRef(host, meetupId, 1),
                participantRef(host, meetupId, 2))).andExpect(status().isOk());
        get("/api/me/settlements", anam).andExpect(jsonPath("$", hasSize(1)));
        pushes.clear();

        delete("/api/me", host).andExpect(status().isNoContent());
        get("/api/me/settlements", anam).andExpect(jsonPath("$", hasSize(0)));
        // 기록은 남는다 (닫힌 정산)
        get("/api/meetups/" + meetupId, anam)
                .andExpect(jsonPath("$.settlement.closed").value(true))
                .andExpect(jsonPath("$.settlement.payer.name").value("탈퇴한 원우"));
        put(settlementUrl() + "/sent", anam, "{\"sent\":true}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_CLOSED"));
        assertThat(bodies("anam-phone", PushType.SETTLE)).containsExactly(
                "계산한 원우가 탈퇴해서 정산이 닫혔어요 · 보낼 돈은 톡방에서 이야기해 주세요");
    }

    @Test
    void 보낼_원우가_탈퇴하면_그_몫은_빠지고_남은_원우가_다_보냈으면_정산_끝() throws Exception {
        gathered();
        clock.set(AFTER);
        post(settlementUrl(), anam, "{\"total\":30000,\"refs\":[%d,%d]}".formatted(participantRef(anam, meetupId, 0),
                participantRef(anam, meetupId, 2))).andExpect(status().isOk());
        put(settlementUrl() + "/sent", horang, "{\"sent\":true}").andExpect(status().isOk());
        pushes.clear();

        delete("/api/me", host).andExpect(status().isNoContent());
        get("/api/meetups/" + meetupId, anam).andExpect(jsonPath("$.settlement.done").value(true));
        assertThat(bodies("anam-phone", PushType.SETTLE)).containsExactly("정산 끝! 모두 보냈어요");
    }

    // ---------- 톡방 ----------

    @Test
    void 무산된_3교시_톡방은_모임_시간이_지나면_읽기만_된다() throws Exception {
        meetupId = createMeetup(host, 3, 6, MEET_IN, Duration.ofHours(3), null);
        post("/api/meetups/" + meetupId + "/join", anam, null).andExpect(status().isOk());
        clock.set(T0.plus(Duration.ofHours(4))); // 마감이 지나 무산 — 되살릴 수 있으니 아직 이야기한다
        post(chatUrl(), host, "{\"body\":\"다시 할까요?\"}").andExpect(status().isOk());
        clock.set(AFTER);
        post(chatUrl(), host, "{\"body\":\"다음에 봐요\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHAT_CLOSED"))
                .andExpect(jsonPath("$.message").value("모이지 못한 3교시 톡방이라 읽기만 할 수 있어요"));
        get(chatUrl(), anam).andExpect(jsonPath("$.canWrite").value(false));
    }

    @Test
    void 모인_3교시_톡방은_7일이_지나면_읽기만_된다() throws Exception {
        gathered();
        clock.set(T0.plus(MEET_IN).plus(Duration.ofDays(7)).minusSeconds(60));
        post(chatUrl(), anam, "{\"body\":\"사진 올렸어요\"}").andExpect(status().isOk());
        clock.set(T0.plus(MEET_IN).plus(Duration.ofDays(7)));
        post(chatUrl(), anam, "{\"body\":\"또 봐요\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHAT_CLOSED"));
        get(chatUrl(), anam).andExpect(jsonPath("$.canWrite").value(false));
    }

    @Test
    void 같은_원우가_부르는_알림은_10분에_한_번이고_알림을_끈_톡방이면_알림함에만_담는다() throws Exception {
        gathered();
        long anamRef = participantRef(host, meetupId, 1);
        long horangRef = participantRef(host, meetupId, 2);
        String call = "{\"body\":\"어디예요?\",\"mentions\":[%d]}";
        post(chatUrl(), host, call.formatted(anamRef)).andExpect(status().isOk());
        post(chatUrl(), host, call.formatted(anamRef)).andExpect(status().isOk());
        assertThat(bodies("anam-phone", PushType.CHAT)).filteredOn(b -> b.contains("나를 불렀어요")).hasSize(1);
        clock.advance(Duration.ofMinutes(10));
        post(chatUrl(), host, call.formatted(anamRef)).andExpect(status().isOk());
        assertThat(bodies("anam-phone", PushType.CHAT)).filteredOn(b -> b.contains("나를 불렀어요")).hasSize(2);

        put(chatUrl() + "/mute", horang, "{\"muted\":true}").andExpect(status().isNoContent());
        post(chatUrl(), host, call.formatted(horangRef)).andExpect(status().isOk());
        assertThat(bodies("horang-phone", PushType.CHAT)).filteredOn(b -> b.contains("나를 불렀어요")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from notifications where member_id = ? and body like ?",
                Integer.class, memberId("horang"), "%나를 불렀어요%")).isEqualTo(1);
    }

    // ---------- 후기 · 노쇼 ----------

    @Test
    void 후기는_다음_날_오전_9시부터_묻고_둘_이상이_안_왔다고_고르면_노쇼로_친다() throws Exception {
        String choi = signup("choi", "최석탑", 61);
        gathered();
        post("/api/meetups/" + meetupId + "/join", choi, null).andExpect(status().isOk());
        long choiRef = participantRef(host, meetupId, 3);

        clock.set(T0.plus(Duration.ofHours(7))); // 3/3 01:00 — 2차 자리에서는 묻지 않는다
        get("/api/feedback/pending", anam).andExpect(jsonPath("$", hasSize(0)));
        clock.set(T0.plus(Duration.ofHours(15))); // 3/3 09:00
        get("/api/feedback/pending", anam)
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].people", hasSize(3)))
                .andExpect(jsonPath("$[0].people[?(@.ref == " + choiRef + ")].name").value("최석탑"));

        String noShow = "{\"met\":true,\"rating\":\"GOOD\",\"noShowRefs\":[%d]}";
        post("/api/meetups/" + meetupId + "/feedback", host, "{\"met\":true,\"rating\":\"GOOD\",\"noShowRefs\":[99999]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BAD_NO_SHOW"));
        post("/api/meetups/" + meetupId + "/feedback", anam, noShow.formatted(choiRef)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select no_show from participations where id = ?", Boolean.class, choiRef))
                .isFalse(); // 한 명만 골랐다
        post("/api/meetups/" + meetupId + "/feedback", horang, noShow.formatted(choiRef)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select no_show from participations where id = ?", Boolean.class, choiRef))
                .isTrue();

        get("/api/admin/members/" + memberId("choi") + "/activity", ownerToken())
                .andExpect(jsonPath("$.days").value(90))
                .andExpect(jsonPath("$.joined").value(1))
                .andExpect(jsonPath("$.noShows").value(1))
                .andExpect(jsonPath("$.noShowMarked").value(1));
        get("/api/admin/members/" + memberId("godae") + "/activity", ownerToken())
                .andExpect(jsonPath("$.hosted").value(1))
                .andExpect(jsonPath("$.canceledHosted").value(0));
    }

    @Test
    void 내_정보에_Apple_로그인_여부가_있다() throws Exception {
        get("/api/me", anam).andExpect(jsonPath("$.appleLinked").value(false));
    }
}
