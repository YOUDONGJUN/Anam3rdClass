package com.anam3.meetup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.anam3.push.PushMessage;
import com.anam3.support.ApiTestSupport;

/**
 * 3교시가 바뀌는 순간의 빈틈: 마감 뒤 시간 옮기기 · 되살리기 · 피하고 싶은 원우 · 연 사람 탈퇴 · 운영진 조치 · 알림
 * (docs/planning/2026-12-08-flow-gaps.md)
 */
class MeetupLifecycleGapsApiTest extends ApiTestSupport {

    private static final Duration IN_1H = Duration.ofHours(1);
    private static final Duration IN_3H = Duration.ofHours(3);

    private String host;   // 김고대
    private String anam;   // 이안암
    private String horang; // 박호랑

    @BeforeEach
    void users() throws Exception {
        host = signup("godae", "김고대", 61);
        anam = signup("anam", "이안암", 61);
        horang = signup("horang", "박호랑", 61);
        registerDevice(host, "host-phone");
        registerDevice(anam, "anam-phone");
        registerDevice(horang, "horang-phone");
    }

    private static String scheduleJson(java.time.Instant meetAt, java.time.Instant deadlineAt) {
        return """
                {"title":"치맥 번개","description":"수업 끝나고 한잔","place":"안암역 앞","categories":["BEER"],
                 "purposes":["친목"],"openChatUrl":null,
                 "schedule":{"meetAt":"%s","deadlineAt":"%s"}}
                """.formatted(meetAt, deadlineAt);
    }

    private static String lastBody(java.util.List<PushMessage> messages) {
        return messages.isEmpty() ? "" : messages.getLast().body();
    }

    @Test
    void 마감_뒤_연_사람이_시간을_옮기면_참여자는_모임_전까지_나갈_수_있고_횟수에_세지_않는다() throws Exception {
        long id = createMeetup(host, 2, 6, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(jsonPath("$.status").value("CONFIRMED"));
        clock.advance(Duration.ofMinutes(90)); // 마감이 지났다
        get("/api/meetups/" + id, anam)
                .andExpect(jsonPath("$.canLeave").value(false))
                .andExpect(jsonPath("$.lateLeave").doesNotExist());

        put("/api/meetups/" + id, host, scheduleJson(T0.plus(Duration.ofHours(5)), T0.plus(IN_1H)))
                .andExpect(status().isOk());
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("시간이 바뀌었어요").endsWith("못 가면 모임 전에 나가 주세요");
        get("/api/meetups/" + id, anam)
                .andExpect(jsonPath("$.canLeave").value(true))
                .andExpect(jsonPath("$.lateLeave").value("REOPENED"));

        delete("/api/meetups/" + id + "/join", anam).andExpect(status().isOk()).andExpect(jsonPath("$.joined").value(false));
        assertThat(jdbc.queryForObject("select excused from meetup_leaves where meetup_id = ?", Boolean.class, id)).isTrue();
        // 함께 있던 연 사람은 나간 원우를 볼 수 있다 (신고·차단)
        get("/api/meetups/" + id, host).andExpect(jsonPath("$.leftPeople", hasSize(1)));
    }

    @Test
    void 무산된_3교시를_되살리면_참여자는_모임_전까지_나갈_수_있다() throws Exception {
        long id = createMeetup(host, 4, 6, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        clock.advance(Duration.ofMinutes(90));
        // 무산된 3교시: 아직 실명을 보지 않았으니 되살리기 전에도 나갈 수 있다
        get("/api/meetups/" + id, anam)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.canLeave").value(true))
                .andExpect(jsonPath("$.lateLeave").doesNotExist());

        post("/api/meetups/" + id + "/confirm", host, null).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("다시 진행해요!").contains("못 가면 모임 전에 나가 주세요");
        get("/api/meetups/" + id, anam)
                .andExpect(jsonPath("$.canLeave").value(true))
                .andExpect(jsonPath("$.lateLeave").value("REOPENED"));
    }

    @Test
    void 마감_뒤라도_함께_있는_원우를_차단하면_모임_전까지_나갈_수_있다() throws Exception {
        long id = createMeetup(host, 2, 6, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + id + "/join", horang, null).andExpect(status().isOk());
        clock.advance(Duration.ofMinutes(90));
        delete("/api/meetups/" + id + "/join", anam).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CLOSED"));

        long horangRef = participantRef(anam, id, 2);
        post("/api/blocks", anam, "{\"ref\":" + horangRef + "}").andExpect(status().isCreated());
        get("/api/meetups/" + id, anam)
                .andExpect(jsonPath("$.canLeave").value(true))
                .andExpect(jsonPath("$.lateLeave").value("AVOIDING"));
        // 차단당한 쪽에는 아무것도 드러나지 않는다
        get("/api/meetups/" + id, horang).andExpect(jsonPath("$.canLeave").value(false));

        delete("/api/meetups/" + id + "/join", anam).andExpect(status().isOk());
        // 시간이 바뀐 것은 아니라 횟수에는 센다
        assertThat(jdbc.queryForObject("select excused from meetup_leaves where meetup_id = ?", Boolean.class, id)).isFalse();
    }

    @Test
    void 연_사람이_탈퇴하면_가장_먼저_참여한_원우에게_넘어가고_3교시는_그대로다() throws Exception {
        long id = createMeetup(host, 2, 6, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + id + "/join", horang, null).andExpect(status().isOk());
        // 아무도 없는 다른 3교시는 취소되고, 기다리던 원우에게도 알린다
        long alone = createMeetup(host, 2, 2, Duration.ofHours(8), Duration.ofHours(6), null);
        String choi = signup("choi", "최석탑", 61);
        registerDevice(choi, "choi-phone");
        post("/api/meetups/" + alone + "/join", choi, null).andExpect(status().isOk());
        String bomun = signup("bomun", "정보문", 61);
        registerDevice(bomun, "bomun-phone");
        post("/api/meetups/" + alone + "/wait", bomun, null).andExpect(status().isOk());
        delete("/api/meetups/" + alone + "/join", choi).andExpect(status().isOk()); // 이제 연 사람 혼자
        pushes.clear();

        delete("/api/me", host).andExpect(status().isNoContent());

        get("/api/meetups/" + id, anam)
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.hosting").value(true))
                .andExpect(jsonPath("$.participantCount").value(2));
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("연 사람이 못 오게 돼서 이 3교시를 넘겨받았어요");
        assertThat(pushes.to("horang-phone")).extracting(PushMessage::body).contains("연 사람이 바뀌었어요");
        assertThat(jdbc.queryForList("select kind from chat_messages where meetup_id = ? order by id", String.class, id))
                .endsWith("HOST", "LEAVE");

        get("/api/meetups/" + alone, anam).andExpect(jsonPath("$.status").value("CANCELED"));
        assertThat(lastBody(pushes.to("bomun-phone"))).startsWith("취소됐어요");
        assertThat(jdbc.queryForObject("select count(*) from meetup_waits where meetup_id = ?", Integer.class, alone))
                .isZero();
    }

    @Test
    void 못_가게_된_연_사람은_마감_뒤에도_넘기고_빠지며_나간_횟수에_세지_않는다() throws Exception {
        String prof = managerToken("prof", "나교수", 50);
        long id = createMeetup(host, 2, 6, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + id + "/join", horang, null).andExpect(status().isOk());
        clock.advance(Duration.ofMinutes(90)); // 성사된 채 마감이 지났다: 참여자는 그냥 나갈 수 없다
        long anamRef = participantRef(host, id, 1);
        String body = "{\"ref\":" + anamRef + ",\"leave\":true}";
        // 넘기고 빠지기는 연 사람만 (운영진이 연 사람을 빼지는 못한다)
        post("/api/meetups/" + id + "/host", prof, body).andExpect(status().isForbidden());
        pushes.clear();

        post("/api/meetups/" + id + "/host", host, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hosting").value(false))
                .andExpect(jsonPath("$.joined").value(false));
        get("/api/meetups/" + id, anam)
                .andExpect(jsonPath("$.hosting").value(true))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.participantCount").value(2));
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("연 사람이 못 오게 돼서 이 3교시를 넘겨받았어요");
        assertThat(lastBody(pushes.to("horang-phone"))).isEqualTo("연 사람이 바뀌었어요");
        // 나간 횟수에는 세지 않지만, 함께 있던 원우가 신고할 수 있게 기록은 남는다
        assertThat(jdbc.queryForObject("select excused from meetup_leaves where meetup_id = ?", Boolean.class, id)).isTrue();
        get("/api/meetups/" + id, horang).andExpect(jsonPath("$.leftPeople", hasSize(1)));
        // 톡방: 누가 연 사람이 됐는지, 그리고 누가 나갔는지
        assertThat(jdbc.queryForList("select kind from chat_messages where meetup_id = ? order by id", String.class, id))
                .endsWith("HOST", "LEAVE");
    }

    @Test
    void 연_사람을_넘기면_다른_참여자에게도_알린다() throws Exception {
        long id = createMeetup(host, 2, 6, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + id + "/join", horang, null).andExpect(status().isOk());
        pushes.clear();
        post("/api/meetups/" + id + "/host", host, "{\"ref\":" + participantRef(host, id, 1) + "}")
                .andExpect(status().isOk());
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("이 3교시의 연 사람이 됐어요");
        assertThat(lastBody(pushes.to("horang-phone"))).isEqualTo("연 사람이 바뀌었어요");
        assertThat(pushes.to("host-phone")).isEmpty();
    }

    @Test
    void 모집_마감만_바꿔도_참여자에게_알린다() throws Exception {
        long id = createMeetup(host, 3, 6, IN_3H, Duration.ofHours(2), null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        pushes.clear();
        put("/api/meetups/" + id, host, scheduleJson(T0.plus(IN_3H), T0.plus(IN_1H))).andExpect(status().isOk());
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("모집 마감이 바뀌었어요");
    }

    @Test
    void 교수는_자기_학교_3교시의_연_사람을_넘기고_고치며_기록에_남는다() throws Exception {
        String prof = managerToken("prof", "나교수", 50);
        long id = createMeetup(host, 2, 6, IN_3H, IN_1H, "https://open.kakao.com/o/abc");
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        get("/api/meetups/" + id, prof)
                .andExpect(jsonPath("$.canEdit").value(true))
                .andExpect(jsonPath("$.openChatUrl").doesNotExist());
        pushes.clear();

        // 교수가 고쳐도 볼 수 없던 단톡방 링크는 그대로 남는다
        put("/api/meetups/" + id, prof, """
                {"title":"치맥 번개 (장소 바뀜)","description":"","place":"고려대역","categories":["BEER"],"purposes":[],
                 "openChatUrl":""}
                """).andExpect(status().isOk());
        get("/api/meetups/" + id, host).andExpect(jsonPath("$.openChatUrl").value("https://open.kakao.com/o/abc"));
        assertThat(lastBody(pushes.to("host-phone"))).startsWith("운영진이 3교시를 수정했어요");
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("장소가 바뀌었어요");

        post("/api/meetups/" + id + "/host", prof, "{\"ref\":" + participantRef(host, id, 1) + "}")
                .andExpect(status().isOk());
        get("/api/meetups/" + id, anam).andExpect(jsonPath("$.hosting").value(true));
        assertThat(lastBody(pushes.to("host-phone"))).isEqualTo("운영진이 연 사람을 다른 원우에게 넘겼어요");
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("운영진이 이 3교시의 연 사람을 넘겨줬어요");

        get("/api/admin/actions", ownerToken())
                .andExpect(jsonPath("$[0].action").value("TRANSFER_HOST"))
                .andExpect(jsonPath("$[1].action").value("EDIT_MEETUP"));
    }

    @Test
    void 운영진이_취소하거나_내보내면_운영진이_했다고_알리고_기록한다() throws Exception {
        String prof = managerToken("prof", "나교수", 50);
        long id = createMeetup(host, 2, 6, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + id + "/join", horang, null).andExpect(status().isOk());
        pushes.clear();

        delete("/api/meetups/" + id + "/participants/" + participantRef(host, id, 2), prof).andExpect(status().isOk());
        assertThat(lastBody(pushes.to("horang-phone"))).startsWith("운영진이 참여를 취소했어요");

        post("/api/meetups/" + id + "/cancel", prof, null).andExpect(status().isOk());
        assertThat(lastBody(pushes.to("host-phone"))).startsWith("운영진이 3교시를 취소했어요");
        assertThat(lastBody(pushes.to("anam-phone"))).startsWith("취소됐어요");

        get("/api/admin/actions", ownerToken())
                .andExpect(jsonPath("$[0].action").value("CANCEL_MEETUP"))
                .andExpect(jsonPath("$[1].action").value("KICK"));
    }

    @Test
    void 운영진이_지운_3교시의_빈자리_대기자도_알림을_받는다() throws Exception {
        String prof = managerToken("prof", "나교수", 50);
        long id = createMeetup(host, 2, 2, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + id + "/wait", horang, null).andExpect(status().isOk());
        pushes.clear();
        delete("/api/meetups/" + id, prof).andExpect(status().isNoContent());
        assertThat(lastBody(pushes.to("horang-phone"))).startsWith("취소됐어요");
        assertThat(lastBody(pushes.to("host-phone"))).startsWith("운영진이 3교시를 삭제했어요");
    }

    @Test
    void 마감이_지나_탈_수_없는_대기는_기다리는_3교시에서_빠진다() throws Exception {
        long id = createMeetup(host, 2, 2, IN_3H, IN_1H, null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + id + "/wait", horang, null).andExpect(status().isOk());
        get("/api/me/waits", horang).andExpect(jsonPath("$", hasSize(1)));
        clock.advance(Duration.ofMinutes(90));
        get("/api/me/waits", horang).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void 관리_화면_3교시는_개수를_늘리고_제목으로_찾는다() throws Exception {
        String owner = ownerToken();
        createMeetup(host, 2, 6, IN_3H, IN_1H, null);
        createMeetup(host, 2, 6, Duration.ofHours(6), IN_1H, null);
        post("/api/meetups", host, meetupJson("방탈출 끝나고", 2, 6, T0.plus(Duration.ofHours(9)), T0.plus(IN_1H), null))
                .andExpect(status().isCreated());
        get("/api/admin/meetups?limit=2", owner).andExpect(jsonPath("$", hasSize(2)));
        get("/api/admin/meetups?q=방탈출", owner)
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].title").value("방탈출 끝나고"));
        get("/api/admin/reports?limit=5", owner).andExpect(status().isOk());
    }
}
