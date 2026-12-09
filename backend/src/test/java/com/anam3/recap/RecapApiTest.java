package com.anam3.recap;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.anam3.support.ApiTestSupport;

/** 내 3교시 돌아보기: 실제로 함께한 3교시만 · 함께한 원우(차단 빼고) · 가게 · 학기별 (T0 = 3/2(월) 18:00) */
class RecapApiTest extends ApiTestSupport {

    private static final String URL = "/api/me/recap";

    /** meetAt 에 place 에서 모이는 3교시 (2명이면 성사) */
    private long open(String host, Instant meetAt, String place) throws Exception {
        String body = meetupJson("치맥 번개", 2, 6, meetAt, meetAt.minus(Duration.ofHours(2)), null)
                .replace("\"place\":\"안암역 앞\"", "\"place\":\"" + place + "\"");
        return ((Number) read(post("/api/meetups", host, body).andExpect(status().isCreated()), "$.id")).longValue();
    }

    private void join(long id, String... people) throws Exception {
        for (String p : people) {
            post("/api/meetups/" + id + "/join", p, null).andExpect(status().isOk());
        }
    }

    @Test
    void 실제로_함께한_3교시만_세고_함께한_원우와_가게를_많은_순으로() throws Exception {
        String me = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 61);
        String horang = signup("horang", "박호랑", 61);
        String junior = signup("junior", "최후배", 62);

        join(open(me, T0.plus(Duration.ofDays(1)), "참살이 치킨"), anam, horang); // 3/3(화)
        join(open(anam, T0.plus(Duration.ofDays(2)), "참살이  치킨"), me, horang); // 3/4(수), 띄어쓰기만 다름
        long third = open(horang, T0.plus(Duration.ofDays(3)), "안암역 앞"); // 3/5(목)
        join(third, me);
        long noShow = open(junior, T0.plus(Duration.ofDays(4)), "고대 포차");
        join(noShow, me);
        jdbc.update("update participations set no_show = true where meetup_id = ? and member_id = ?", noShow,
                memberId("godae"));
        open(me, T0.plus(Duration.ofDays(5)), "혼자 주점"); // 아무도 안 와서 성사 안 됨

        // 아직 모이기 전에는 없다
        get(URL, me).andExpect(status().isOk()).andExpect(jsonPath("$.meetups").value(0))
                .andExpect(jsonPath("$.periods[*].key", contains("all")));

        clock.set(T0.plus(Duration.ofDays(6)));
        get(URL, me).andExpect(jsonPath("$.period").value("all"))
                .andExpect(jsonPath("$.periods[*].key", contains("all", "2026-1")))
                .andExpect(jsonPath("$.periods[1].label").value("2026년 1학기"))
                .andExpect(jsonPath("$.meetups").value(3))
                .andExpect(jsonPath("$.hosted").value(1))
                .andExpect(jsonPath("$.people").value(2))
                .andExpect(jsonPath("$.topPeople[*].name", contains("박호랑", "이안암")))
                .andExpect(jsonPath("$.topPeople[0].count").value(3))
                .andExpect(jsonPath("$.places").value(2))
                .andExpect(jsonPath("$.topPlaces[0].name").value("참살이 치킨"))
                .andExpect(jsonPath("$.topPlaces[0].count").value(2))
                .andExpect(jsonPath("$.topCategory").value("BEER"))
                .andExpect(jsonPath("$.topWeekday").value("TUESDAY"))
                .andExpect(jsonPath("$.firstMetAt").value(T0.plus(Duration.ofDays(1)).toString()));

        // 차단한 원우는 함께한 원우 이름에서 뺀다 (수는 그대로)
        post("/api/blocks", me, "{\"ref\":" + participantRef(me, third, 0) + "}").andExpect(status().isCreated());
        get(URL, me).andExpect(jsonPath("$.topPeople[*].name", contains("이안암")))
                .andExpect(jsonPath("$.people").value(2));
        // 차단당한 쪽에서도 뺀다
        get(URL, horang).andExpect(jsonPath("$.topPeople[*].name", contains("이안암")));
    }

    @Test
    void 학기별로_나눠_본다() throws Exception {
        String me = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 61);
        join(open(anam, T0.plus(Duration.ofDays(1)), "참살이 치킨"), me);

        // 9월: 2학기 (로그인이 풀려서 다시 로그인)
        Instant september = Instant.parse("2026-09-10T09:00:00Z");
        clock.set(september);
        me = login("godae");
        anam = login("anam");
        join(open(anam, september.plus(Duration.ofDays(1)), "안암역 앞"), me);
        clock.set(september.plus(Duration.ofDays(2)));

        get(URL, me).andExpect(jsonPath("$.periods[*].key", contains("all", "2026-2", "2026-1")))
                .andExpect(jsonPath("$.meetups").value(2));
        get(URL + "?period=2026-2", me).andExpect(jsonPath("$.period").value("2026-2"))
                .andExpect(jsonPath("$.meetups").value(1))
                .andExpect(jsonPath("$.topPlaces[0].name").value("안암역 앞"));
        get(URL + "?period=2026-1", me).andExpect(jsonPath("$.meetups").value(1))
                .andExpect(jsonPath("$.topPlaces", hasSize(1)));
        get(URL + "?period=2025-1", me).andExpect(jsonPath("$.meetups").value(0));
        get(URL + "?period=whenever", me).andExpect(status().isBadRequest());
        get(URL, null).andExpect(status().isUnauthorized());
    }
}
