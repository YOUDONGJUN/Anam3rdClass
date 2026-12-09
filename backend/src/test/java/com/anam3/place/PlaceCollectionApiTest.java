package com.anam3.place;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.anam3.support.ApiTestSupport;

/** 가게 모음: 우리 학교에서 실제로 모인 곳 (많은 순 · 후기 만족도) · 내 단골 */
class PlaceCollectionApiTest extends ApiTestSupport {

    private static final String URL = "/api/places/collection";
    private static final String FAVORITES = "/api/me/place-favorites";
    private static final String KAKAO = "https://place.map.kakao.com/12345";

    /** days 일 뒤 18:00 에 place 에서 모이는 3교시 (2명이면 성사) */
    private long open(String host, int days, String place, boolean located) throws Exception {
        String body = meetupJson("치맥 번개", 2, 6, T0.plus(Duration.ofDays(days)), T0.plus(Duration.ofHours(1)), null);
        String extra = located
                ? ",\"location\":{\"lat\":37.5868,\"lng\":127.0297},\"region\":\"서울 성북구\",\"placeUrl\":\"" + KAKAO + "\""
                : "";
        body = body.replace("\"place\":\"안암역 앞\"", "\"place\":\"" + place + "\"" + extra);
        return ((Number) read(post("/api/meetups", host, body).andExpect(status().isCreated()), "$.id")).longValue();
    }

    private void join(long id, String... people) throws Exception {
        for (String p : people) {
            post("/api/meetups/" + id + "/join", p, null).andExpect(status().isOk());
        }
    }

    private void rate(long id, String who, String rating) throws Exception {
        post("/api/meetups/" + id + "/feedback", who, "{\"met\":true,\"rating\":\"" + rating + "\"}")
                .andExpect(status().isNoContent());
    }

    @Test
    void 자주_간_곳은_실제로_모인_곳만_많은_순으로_만족도는_후기가_다섯_개부터() throws Exception {
        String host = signup("godae", "김고대", 61);
        String a = signup("a", "이가", 61);
        String b = signup("b", "이나", 61);
        String c = signup("c", "이다", 61);
        String d = signup("d", "이라", 61);
        String e = signup("e", "이마", 61);

        long chamsari = open(host, 1, "참살이 치킨", true);
        join(chamsari, a, b, c, d);
        join(open(a, 2, " 참살이  치킨", false), e); // 띄어쓰기만 다르면 같은 가게
        join(open(b, 3, "안암역 앞", false), c);
        open(c, 4, "고대 포차", false); // 혼자라 성사 안 됨 → 빠진다
        long canceled = open(d, 5, "취소 주점", false);
        join(canceled, e);
        post("/api/meetups/" + canceled + "/cancel", d, null).andExpect(status().isOk());

        clock.set(T0.plus(Duration.ofDays(6)));
        rate(chamsari, a, "GOOD");
        rate(chamsari, b, "GOOD");
        rate(chamsari, c, "GOOD");
        rate(chamsari, d, "BAD");

        get(URL, a).andExpect(status().isOk())
                .andExpect(jsonPath("$.places", hasSize(2)))
                .andExpect(jsonPath("$.places[0].name").value("참살이 치킨"))
                .andExpect(jsonPath("$.places[0].meetups").value(2))
                .andExpect(jsonPath("$.places[0].region").value("서울 성북구"))
                .andExpect(jsonPath("$.places[0].placeUrl").value(KAKAO))
                .andExpect(jsonPath("$.places[0].location.lat").value(37.5868))
                .andExpect(jsonPath("$.places[0].goodPercent").isEmpty()) // 후기 4개: 아직 안 보여 준다
                .andExpect(jsonPath("$.places[0].favorite").value(false))
                .andExpect(jsonPath("$.places[1].name").value("안암역 앞"))
                .andExpect(jsonPath("$.favorites", hasSize(0)));

        rate(chamsari, host, "GOOD");
        get(URL, a).andExpect(jsonPath("$.places[0].goodPercent").value(80));

        // 다른 학교에서는 안 보인다
        get(URL, signup("sinchon@yonsei.ac.kr", "이신촌", 30)).andExpect(jsonPath("$.places", hasSize(0)));
    }

    @Test
    void 단골은_이름으로_하나씩_넣고_빼고_탈퇴하면_지운다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String a = signup("a", "이가", 61);
        join(open(host, 1, "참살이 치킨", true), a);
        clock.set(T0.plus(Duration.ofDays(2)));

        String chamsari = "{\"name\":\" 참살이   치킨 \",\"location\":{\"lat\":37.5868,\"lng\":127.0297},"
                + "\"region\":\"서울 성북구\",\"placeUrl\":\"" + KAKAO + "\"}";
        post(FAVORITES, a, chamsari).andExpect(status().isOk())
                .andExpect(jsonPath("$.favorites", hasSize(1)))
                .andExpect(jsonPath("$.favorites[0].name").value("참살이 치킨"))
                .andExpect(jsonPath("$.favorites[0].meetups").value(1))
                .andExpect(jsonPath("$.favorites[0].favorite").value(true))
                .andExpect(jsonPath("$.places[0].favorite").value(true));
        // 대소문자 · 띄어쓰기만 다르면 같은 단골
        post(FAVORITES, a, "{\"name\":\"참살이 치킨\"}").andExpect(jsonPath("$.favorites", hasSize(1)));
        // 아직 모인 적 없는 곳도 넣을 수 있다
        post(FAVORITES, a, "{\"name\":\"새 가게\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.favorites[0].name").value("새 가게"))
                .andExpect(jsonPath("$.favorites[0].meetups").value(0))
                .andExpect(jsonPath("$.favorites[0].lastMetAt").isEmpty());

        post(FAVORITES, a, "{\"name\":\"" + KAKAO + "\"}").andExpect(status().isBadRequest());
        post(FAVORITES, a, "{\"name\":\"가게\",\"placeUrl\":\"https://example.com\"}").andExpect(status().isBadRequest());
        post(FAVORITES, a, "{\"name\":\" \"}").andExpect(status().isBadRequest());
        post(FAVORITES, null, "{\"name\":\"가게\"}").andExpect(status().isUnauthorized());

        delete(FAVORITES + "?name=참살이 치킨", a).andExpect(status().isOk())
                .andExpect(jsonPath("$.favorites", hasSize(1)))
                .andExpect(jsonPath("$.places[0].favorite").value(false));

        // 30곳까지
        for (int i = 0; i < 29; i++) {
            post(FAVORITES, a, "{\"name\":\"가게 " + i + "\"}").andExpect(status().isOk());
        }
        post(FAVORITES, a, "{\"name\":\"하나 더\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOO_MANY_FAVORITES"));

        delete("/api/me", a).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from place_favorites", Integer.class)).isZero();
    }
}
