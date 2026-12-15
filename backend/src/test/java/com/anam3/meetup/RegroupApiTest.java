package com.anam3.meetup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.anam3.push.PushMessage;
import com.anam3.support.ApiTestSupport;

/** 다시 모이기: 실제로 모인 지난 3교시를 다시 열며 그때 함께한 원우를 골라 부른다 */
class RegroupApiTest extends ApiTestSupport {

    private long gathered(String host, String... people) throws Exception {
        long id = createMeetup(host, 2, null, Duration.ofHours(3), Duration.ofHours(2), null);
        for (String p : people) {
            post("/api/meetups/" + id + "/join", p, null).andExpect(status().isOk());
        }
        clock.advance(Duration.ofHours(4));
        return id;
    }

    private String regroupJson(long from, List<Long> refs) {
        String body = meetupJson("다시 치맥", 2, null, T0.plus(Duration.ofHours(7)), T0.plus(Duration.ofHours(6)), null);
        String list = refs.stream().map(String::valueOf).collect(Collectors.joining(","));
        return body.replace("\"audience\":\"SCHOOL\"}",
                "\"audience\":\"SCHOOL\",\"regroupFrom\":" + from + ",\"regroupRefs\":[" + list + "]}");
    }

    private List<String> titles(String device) {
        return pushes.to(device).stream().map(PushMessage::title).toList();
    }

    @Test
    void 고른_원우에게만_다시_모여요_알림이_한_번_간다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        String horang = signup("horang", "박호랑", 61);
        String seoktap = signup("seoktap", "최석탑", 61);
        String minju = signup("minju", "정민주", 61);
        long before = gathered(host, anam, horang, seoktap, minju);
        // 0 연 사람 · 1 이안암 · 2 박호랑 · 3 최석탑(안 옴) · 4 정민주(연 사람을 차단)
        long anamRef = participantRef(host, before, 1);
        long seoktapRef = participantRef(host, before, 3);
        long minjuRef = participantRef(host, before, 4);
        jdbc.update("update participations set no_show = true where id = ?", seoktapRef);
        post("/api/blocks", minju, "{\"ref\":" + participantRef(minju, before, 0) + "}").andExpect(status().isCreated());
        for (String[] d : new String[][] { { anam, "anam-phone" }, { horang, "horang-phone" },
                { seoktap, "seoktap-phone" }, { minju, "minju-phone" } }) {
            registerDevice(d[0], d[1]);
        }

        long again = ((Number) read(post("/api/meetups", host, regroupJson(before, List.of(anamRef, seoktapRef, minjuRef)))
                .andExpect(status().isCreated()), "$.id")).longValue();

        // 부른 원우: "다시 모여요" 하나만 (함께했던 원우 알림 · 학교 알림은 겹쳐 오지 않는다)
        assertThat(titles("anam-phone")).containsExactly("다시 모여요");
        assertThat(pushes.to("anam-phone").getFirst().body()).startsWith("지난번 원우들과 다시 · 다시 치맥").doesNotContain("김고대");
        // 고르지 않은 원우는 늘 받던 함께했던 원우 알림
        assertThat(titles("horang-phone")).containsExactly("함께했던 원우의 새 3교시");
        // 안 온 원우 · 차단 관계는 조용히 빠진다
        assertThat(titles("seoktap-phone")).doesNotContain("다시 모여요");
        assertThat(titles("minju-phone")).isEmpty();
        assertThat(jdbc.queryForList("select member_id from meetup_invites where meetup_id = ?", Long.class, again))
                .containsExactly(memberId("anam"));
    }

    @Test
    void 실제로_함께_모인_3교시에서만_다시_모일_수_있다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        String horang = signup("horang", "박호랑", 61);
        long upcoming = createMeetup(host, 2, null, Duration.ofDays(2), Duration.ofDays(1), null);
        long before = gathered(host, anam);

        // 아직 모이기 전인 3교시
        post("/api/meetups", host, regroupJson(upcoming, List.of()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REGROUP_NOT_ALLOWED"));
        // 함께하지 않은 3교시
        post("/api/meetups", horang, regroupJson(before, List.of()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REGROUP_NOT_ALLOWED"));
        // 안 온 원우로 찍힌 3교시
        jdbc.update("update participations set no_show = true where meetup_id = ? and member_id = ?", before,
                memberId("anam"));
        post("/api/meetups", anam, regroupJson(before, List.of()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REGROUP_NOT_ALLOWED"));

        // 다른 3교시의 참여 번호는 무시한다 (그 3교시는 열린다)
        long otherRef = participantRef(host, upcoming, 0);
        long again = ((Number) read(post("/api/meetups", host, regroupJson(before, List.of(otherRef)))
                .andExpect(status().isCreated()), "$.id")).longValue();
        assertThat(jdbc.queryForObject("select count(*) from meetup_invites where meetup_id = ?", Long.class, again))
                .isZero();
    }
}
