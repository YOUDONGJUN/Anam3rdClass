package com.anam3.meetup;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.anam3.support.ApiTestSupport;

/** 장소의 지도 링크: 카카오맵 · 네이버지도 링크를 장소 이름과 따로 붙인다 → 상세의 [지도 보기]가 바로 연다 */
class PlaceLinkApiTest extends ApiTestSupport {

    private static final String NAVER = "https://naver.me/GoDsa5ML";
    private static final String KAKAO_COORD = "https://map.kakao.com/link/map/%EC%B0%B8%EC%82%B4%EC%9D%B4%20%EC%B9%98%ED%82%A8,37.5868,127.0297";

    private static String openBody(String place, String placeUrl) {
        String base = meetupJson("치맥 번개", null, null, T0.plus(Duration.ofDays(1)), T0.plus(Duration.ofHours(20)),
                null);
        return base.replace("\"place\":\"안암역 앞\"",
                "\"place\":\"" + place + "\"" + (placeUrl == null ? "" : ",\"placeUrl\":\"" + placeUrl + "\""));
    }

    private static String editBody(String place, String placeUrl) {
        return "{\"title\":\"치맥 번개\",\"description\":\"\",\"place\":\"" + place
                + "\",\"categories\":[\"BEER\"],\"purposes\":[],\"openChatUrl\":\"\""
                + (placeUrl == null ? "" : ",\"placeUrl\":\"" + placeUrl + "\"") + "}";
    }

    private long open(String token, String body) throws Exception {
        return ((Number) read(request(MockMvcRequestBuilders.post("/api/meetups"), token, body)
                .andExpect(status().isCreated()), "$.id")).longValue();
    }

    @Test
    void 지도_링크를_붙여_열면_상세에_실리고_수정에서_지우거나_장소를_바꾸면_사라진다() throws Exception {
        String godae = signup("godae", "김고대", 61);
        long id = open(godae, openBody("○○포차", NAVER));
        get("/api/meetups/" + id, godae).andExpect(jsonPath("$.place").value("○○포차"))
                .andExpect(jsonPath("$.placeUrl").value(NAVER));

        // 링크를 보내지 않고(예전 화면) 장소 이름이 그대로면 링크도 그대로
        put("/api/meetups/" + id, godae, editBody("○○포차", null)).andExpect(status().isOk());
        get("/api/meetups/" + id, godae).andExpect(jsonPath("$.placeUrl").value(NAVER));

        // 장소 이름을 바꾸면 예전 링크는 다른 곳이라 지운다
        put("/api/meetups/" + id, godae, editBody("△△호프", null)).andExpect(status().isOk());
        get("/api/meetups/" + id, godae).andExpect(jsonPath("$.placeUrl").value(nullValue()));

        // 새로 붙이고, 빈 글자로 지운다
        put("/api/meetups/" + id, godae, editBody("△△호프", KAKAO_COORD)).andExpect(status().isOk());
        get("/api/meetups/" + id, godae).andExpect(jsonPath("$.placeUrl").value(KAKAO_COORD));
        put("/api/meetups/" + id, godae, editBody("△△호프", "")).andExpect(status().isOk());
        get("/api/meetups/" + id, godae).andExpect(jsonPath("$.placeUrl").value(nullValue()));
    }

    @Test
    void 지도_주소가_아니면_받지_않는다() throws Exception {
        String godae = signup("godae", "김고대", 61);
        request(MockMvcRequestBuilders.post("/api/meetups"), godae, openBody("○○포차", "https://evil.example/naver.me"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PLACE_URL"));
        request(MockMvcRequestBuilders.post("/api/meetups"), godae, openBody("○○포차", "http://naver.me/GoDsa5ML"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 장소_칸에_링크만_써_넣으면_지도_링크로도_두고_장소_추천에서는_뺀다() throws Exception {
        String godae = signup("godae", "김고대", 61);
        open(godae, openBody("참살이 치킨", null));
        clock.advance(Duration.ofMinutes(1));
        long id = open(godae, openBody(NAVER, null));
        get("/api/meetups/" + id, godae).andExpect(jsonPath("$.placeUrl").value(NAVER));

        get("/api/meetups/places", godae).andExpect(jsonPath("$[*].name", contains("참살이 치킨")));
    }

    @Test
    void 붙인_링크로_가게_이름을_알아낸다() throws Exception {
        String godae = signup("godae", "김고대", 61);
        // 카카오맵 좌표 링크: 주소 안의 이름
        link(godae, KAKAO_COORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.site").value("KAKAO"))
                .andExpect(jsonPath("$.name").value("참살이 치킨"));
        // 네이버지도: 이름을 알려 주지 않는다
        link(godae, NAVER).andExpect(status().isOk())
                .andExpect(jsonPath("$.site").value("NAVER"))
                .andExpect(jsonPath("$.name").value(nullValue()));
        link(godae, "https://example.com/x").andExpect(status().isBadRequest());
    }

    private org.springframework.test.web.servlet.ResultActions link(String token, String url) throws Exception {
        return request(MockMvcRequestBuilders.get("/api/places/link").param("url", url), token, null);
    }

    @Test
    void 톡방에서_장소를_확정할_때도_링크를_붙이고_없으면_예전_링크를_지운다() throws Exception {
        String godae = signup("godae", "김고대", 61);
        long id = open(godae, openBody("○○포차", NAVER));
        put("/api/meetups/" + id + "/place", godae, "{\"place\":\"△△호프\",\"placeUrl\":\"" + KAKAO_COORD + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.placeUrl").value(KAKAO_COORD));
        put("/api/meetups/" + id + "/place", godae, "{\"place\":\"□□주점\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.placeUrl").value(nullValue()));
    }
}
