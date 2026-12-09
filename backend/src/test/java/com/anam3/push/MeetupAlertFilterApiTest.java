package com.anam3.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.anam3.support.ApiTestSupport;

/** 원하는 3교시만 알림: 새 3교시 알림을 요일 · 시간대 · 지역으로 거른다 (T0 = 3/2(월) 18:00) */
class MeetupAlertFilterApiTest extends ApiTestSupport {

    private static final String URL = "/api/me/push/meetup-filter";

    private static String filter(String days, String times, String regions) {
        return "{\"days\":[" + days + "],\"times\":[" + times + "],\"regions\":[" + regions + "]}";
    }

    /** meetAt 에 모이는 우리 학교(또는 연합) 3교시를 연다. region 이 null 이면 지역을 모르는 3교시 */
    private void open(String host, Instant meetAt, String region, String audience) throws Exception {
        String body = meetupJson("치맥 번개", null, null, meetAt, T0.plus(Duration.ofHours(1)), null, audience);
        if (region != null) {
            body = body.replace("\"place\":\"안암역 앞\"",
                    "\"place\":\"참살이 치킨\",\"location\":{\"lat\":37.5868,\"lng\":127.0297},\"region\":\"" + region + "\"");
        }
        post("/api/meetups", host, body).andExpect(status().isCreated());
    }

    private int received(String deviceToken) {
        return pushes.to(deviceToken).size();
    }

    @Test
    void 고른_것을_저장하고_지역_고르기_칸을_준다() throws Exception {
        String godae = signup("godae", "김고대", 61);
        get(URL, godae).andExpect(status().isOk())
                .andExpect(jsonPath("$.days", empty()))
                .andExpect(jsonPath("$.times", empty()))
                .andExpect(jsonPath("$.regions", empty()))
                .andExpect(jsonPath("$.regionOptions", empty()));

        open(godae, T0.plus(Duration.ofDays(2)), "서울 성북구", "SCHOOL");
        get(URL, godae).andExpect(jsonPath("$.regionOptions[0].region").value("서울 성북구"))
                .andExpect(jsonPath("$.regionOptions[0].count").value(1));

        // 요일 · 시간대는 순서대로, 지역은 앞뒤 공백을 떼고 한 번씩
        put(URL, godae, filter("\"FRIDAY\",\"MONDAY\"", "\"NIGHT\",\"EVENING\"", "\" 서울 성북구 \",\"서울 성북구\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days", contains("MONDAY", "FRIDAY")))
                .andExpect(jsonPath("$.times", contains("EVENING", "NIGHT")))
                .andExpect(jsonPath("$.regions", contains("서울 성북구")));
        get(URL, godae).andExpect(jsonPath("$.days", contains("MONDAY", "FRIDAY")));

        put(URL, godae, filter("\"FUNDAY\"", "", "")).andExpect(status().isBadRequest());
        put(URL, godae, "{\"days\":[]}").andExpect(status().isBadRequest());
        String eleven = String.join(",", java.util.stream.IntStream.range(0, 11).mapToObj(i -> "\"구" + i + "\"").toList());
        put(URL, godae, filter("", "", eleven)).andExpect(status().isBadRequest());
        put(URL, null, filter("", "", "")).andExpect(status().isUnauthorized());

        // 모두 비우면 거르기를 지운다 (모두 받음)
        put(URL, godae, filter("", "", "")).andExpect(status().isOk()).andExpect(jsonPath("$.days", empty()));
        assertThat(jdbc.queryForObject("select count(*) from meetup_alert_filters", Integer.class)).isZero();
    }

    @Test
    void 새_3교시_알림을_요일_시간대_지역으로_거른다() throws Exception {
        String evening = signup("evening", "이저녁", 61);
        String jongno = signup("jongno", "박종로", 61);
        String friday = signup("friday", "최금요", 61);
        String all = signup("all", "정전부", 61);
        registerDevice(evening, "evening-phone");
        registerDevice(jongno, "jongno-phone");
        registerDevice(friday, "friday-phone");
        registerDevice(all, "all-phone");
        put(URL, evening, filter("", "\"EVENING\"", "")).andExpect(status().isOk());
        put(URL, jongno, filter("", "", "\"서울 종로구\"")).andExpect(status().isOk());
        put(URL, friday, filter("\"FRIDAY\"", "", "")).andExpect(status().isOk());

        // 3/4(수) 18:00 · 지역 모름: 저녁 ○, 종로구(지역을 모르면 받는다) ○, 금요일 ✕
        open(signup("host1", "김하나", 61), T0.plus(Duration.ofDays(2)), null, "SCHOOL");
        assertThat(received("evening-phone")).isEqualTo(1);
        assertThat(received("jongno-phone")).isEqualTo(1);
        assertThat(received("friday-phone")).isZero();
        assertThat(received("all-phone")).isEqualTo(1);

        // 3/4(수) 22:00 · 성북구: 저녁 ✕(밤), 종로구 ✕
        open(signup("host2", "김두울", 61), T0.plus(Duration.ofDays(2)).plus(Duration.ofHours(4)), "서울 성북구", "SCHOOL");
        assertThat(received("evening-phone")).isEqualTo(1);
        assertThat(received("jongno-phone")).isEqualTo(1);
        assertThat(received("all-phone")).isEqualTo(2);

        // 3/7(토) 01:00 은 금요일 밤으로 친다
        open(signup("host3", "김세엣", 61), T0.plus(Duration.ofDays(4)).plus(Duration.ofHours(7)), null, "SCHOOL");
        assertThat(received("friday-phone")).isEqualTo(1);
        assertThat(received("all-phone")).isEqualTo(3);

        // 연합 3교시도 거른다: 3/5(목) 18:00 → 금요일만 받는 원우는 ✕
        open(signup("host4", "김네엣", 61), T0.plus(Duration.ofDays(3)), null, "ALL");
        assertThat(pushes.to("friday-phone")).extracting(PushMessage::type).containsExactly(PushType.SCHOOL);
        assertThat(pushes.to("all-phone").getLast().type()).isEqualTo(PushType.FEDERATION);
    }
}
