package com.anam3.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.anam3.push.PushMessage;
import com.anam3.push.PushType;
import com.anam3.support.ApiTestSupport;

/** 2차 가기: 모인 뒤 톡방에서 "2차 갈 사람?" 카드 → 장소 고르기 · 집 갈래요 → 정하기 */
class AfterPartyApiTest extends ApiTestSupport {

    private static final Duration MEET_IN = Duration.ofHours(5);
    private static final String TWO_PLACES = """
            {"options":[{"label":"참살이 치킨","location":{"lat":37.5868,"lng":127.0297}},{"label":"노래방"}]}""";

    private String host;
    private String anam;
    private String horang;
    private long meetupId;

    /** 김고대가 연 3교시(최소 3명)에 이안암 · 박호랑이 참여 → 성사 */
    private void room() throws Exception {
        host = signup("godae", "김고대", 61);
        anam = signup("anam", "이안암", 61);
        horang = signup("horang", "박호랑", 61);
        registerDevice(host, "host-phone");
        meetupId = createMeetup(host, 3, null, MEET_IN, Duration.ofHours(3), null);
        post("/api/meetups/" + meetupId + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + meetupId + "/join", horang, null).andExpect(status().isOk());
        pushes.clear();
    }

    private String url() {
        return "/api/meetups/" + meetupId + "/chat";
    }

    /** 모임 시간이 지나 다 모였다 */
    private void gathered() {
        clock.set(T0.plus(MEET_IN).plus(Duration.ofMinutes(30)));
    }

    private long start(String token) throws Exception {
        return ((Number) read(post(url() + "/after", token, TWO_PLACES).andExpect(status().isOk()), "$.id")).longValue();
    }

    @Test
    void 모인_뒤에만_연다() throws Exception {
        room();
        get(url(), anam).andExpect(jsonPath("$.canStartAfter").value(false));
        post(url() + "/after", anam, TWO_PLACES).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AFTER_NOT_YET"));

        gathered();
        get(url(), anam).andExpect(jsonPath("$.canStartAfter").value(true));

        // 8시간이 지나면 닫힌다
        clock.set(T0.plus(MEET_IN).plus(ChatService.AFTER_WINDOW));
        get(url(), anam).andExpect(jsonPath("$.canStartAfter").value(false));
    }

    @Test
    void 카드를_열고_고르고_집에_가고_정한다() throws Exception {
        room();
        gathered();
        long card = ((Number) read(post(url() + "/after", anam, TWO_PLACES)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("🍻 2차 갈 사람?"))
                .andExpect(jsonPath("$.poll.multiple").value(true))
                .andExpect(jsonPath("$.poll.options", hasSize(2)))
                .andExpect(jsonPath("$.poll.options[0].location.lat").value(37.5868))
                .andExpect(jsonPath("$.poll.options[1].location").value(nullValue()))
                .andExpect(jsonPath("$.poll.after.passes").value(0))
                .andExpect(jsonPath("$.poll.after.decidedOptionId").value(nullValue())), "$.id")).longValue();
        assertThat(pushes.to("host-phone")).filteredOn(p -> p.type() == PushType.CHAT)
                .extracting(PushMessage::body).containsExactly("이안암: 🍻 2차 갈 사람?");

        // 3교시마다 하나
        post(url() + "/after", host, TWO_PLACES).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AFTER_EXISTS"));
        get(url(), host).andExpect(jsonPath("$.canStartAfter").value(false));

        List<Number> options = read(get(url(), host), "$.messages[-1].poll.options[*].id");
        long chicken = options.get(0).longValue();
        long sing = options.get(1).longValue();
        put(url() + "/" + card + "/vote", host, "{\"optionIds\":[" + chicken + "]}").andExpect(status().isOk());

        // 집 갈래요 ↔ 장소 고르기는 서로 풀린다
        put(url() + "/" + card + "/after-pass", horang, "{\"pass\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.poll.after.passes").value(1))
                .andExpect(jsonPath("$.poll.after.passed").value(true));
        put(url() + "/" + card + "/vote", horang, "{\"optionIds\":[" + sing + "]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.poll.after.passes").value(0))
                .andExpect(jsonPath("$.poll.voters").value(2));
        put(url() + "/" + card + "/after-pass", horang, "{\"pass\":true}")
                .andExpect(jsonPath("$.poll.voters").value(1))
                .andExpect(jsonPath("$.poll.options[1].count").value(0));

        // 정하기: 카드를 연 원우 · 연 사람만. 고르지 않으면 가장 많이 고른 곳
        post(url() + "/" + card + "/after-decide", horang, null).andExpect(status().isForbidden());
        post(url() + "/" + card + "/after-decide", anam, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.poll.closed").value(true))
                .andExpect(jsonPath("$.poll.after.decidedOptionId").value(chicken));
        get(url(), horang)
                .andExpect(jsonPath("$.messages[-1].body").value("🍻 2차는 참살이 치킨! 1명 가요"))
                .andExpect(jsonPath("$.messages[-1].reply.id").value(card));

        put(url() + "/" + card + "/after-pass", horang, "{\"pass\":false}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("POLL_CLOSED"));
        post(url() + "/" + card + "/after-decide", host, null).andExpect(status().isBadRequest());
    }

    @Test
    void 연_사람은_장소를_골라_정할_수_있고_아무도_안_골랐으면_못_정한다() throws Exception {
        room();
        gathered();
        long card = start(anam);
        post(url() + "/" + card + "/after-decide", host, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AFTER_NO_VOTE"));
        List<Number> options = read(get(url(), host), "$.messages[-1].poll.options[*].id");
        post(url() + "/" + card + "/after-decide", host, "{\"optionId\":" + options.get(1) + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.poll.after.decidedOptionId").value(options.get(1).longValue()));
        get(url(), host).andExpect(jsonPath("$.messages[-1].body").value("🍻 2차는 노래방!"));
    }

    @Test
    void 지운_카드는_다시_열_수_있다() throws Exception {
        room();
        gathered();
        long card = start(anam);
        delete(url() + "/" + card, anam).andExpect(status().is2xxSuccessful());
        get(url(), host).andExpect(jsonPath("$.canStartAfter").value(true));
        start(host);
    }

    @Test
    void 장소는_3교시_근처에서_함께하는_원우만_찾는다() throws Exception {
        room();
        String outsider = signup("outsider", "최밖", 61);
        get(url() + "/after/places?q=치킨", anam).andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.places", hasSize(2)));
        get(url() + "/after/places?q=치킨", outsider).andExpect(status().isForbidden());
        get(url() + "/after/places?q=", anam).andExpect(status().isBadRequest());
    }

    @Test
    void 다른_메시지로는_2차를_고를_수_없다() throws Exception {
        room();
        gathered();
        long text = ((Number) read(post(url(), anam, "{\"body\":\"그냥 글\"}"), "$.id")).longValue();
        put(url() + "/" + text + "/after-pass", anam, "{\"pass\":true}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AFTER"));
        post(url() + "/after", anam, "{\"options\":[]}").andExpect(status().isBadRequest());
        post(url() + "/after", anam, "{\"options\":[{\"label\":\"바다\",\"location\":{\"lat\":10,\"lng\":10}}]}")
                .andExpect(status().isBadRequest());
    }
}
