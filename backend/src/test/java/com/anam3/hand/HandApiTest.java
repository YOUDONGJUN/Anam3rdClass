package com.anam3.hand;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.anam3.push.PushMessage;
import com.anam3.push.PushType;
import com.anam3.support.ApiTestSupport;

/** "오늘 한잔?" 손들기: 익명 · 3명이면 다 같이 알림(하루 한 번) · 손든 원우가 열면 알림 · 새벽 3시까지 */
class HandApiTest extends ApiTestSupport {

    private List<PushMessage> hands(String device) {
        return pushes.to(device).stream().filter(m -> m.type() == PushType.HAND).toList();
    }

    @Test
    void 세_명이_손들면_손든_원우에게만_알린다() throws Exception {
        String a = signup("a", "김고대", 61);
        String b = signup("b", "이안암", 61);
        String c = signup("c", "박호랑", 60);
        String d = signup("d", "최정경", 60);
        String sinchon = signup("sinchon@yonsei.ac.kr", "최신촌", 30);
        for (String[] t : new String[][] { { a, "a" }, { b, "b" }, { c, "c" }, { d, "d" } }) {
            registerDevice(t[0], t[1] + "-phone");
        }

        put("/api/hands", a, null).andExpect(status().isOk()).andExpect(jsonPath("$.raised").value(true))
                .andExpect(jsonPath("$.count").value(1)).andExpect(jsonPath("$.gather").value(3));
        put("/api/hands", b, null).andExpect(jsonPath("$.count").value(2));
        assertThat(hands("a-phone")).isEmpty();

        put("/api/hands", c, null).andExpect(jsonPath("$.count").value(3));
        assertThat(hands("a-phone")).hasSize(1);
        assertThat(hands("b-phone")).hasSize(1);
        assertThat(hands("c-phone").getFirst().title()).isEqualTo("오늘 한잔? 3명 모였어요");
        assertThat(hands("d-phone")).isEmpty(); // 손들지 않은 원우는 모른다

        // 네 번째는 혼자 받는다 (앞의 셋에게 또 울리지 않는다)
        put("/api/hands", d, null).andExpect(jsonPath("$.count").value(4));
        assertThat(hands("d-phone")).hasSize(1);
        assertThat(hands("a-phone")).hasSize(1);

        // 누가 손들었는지는 보이지 않고, 다른 학교는 세지 않는다
        get("/api/hands", d).andExpect(jsonPath("$.raised").value(true)).andExpect(jsonPath("$.count").value(4));
        get("/api/hands", sinchon).andExpect(jsonPath("$.raised").value(false)).andExpect(jsonPath("$.count").value(0));

        // 내리면 줄고, 다시 3명이 돼도 오늘은 다시 다 같이 알리지 않는다
        delete("/api/hands", c).andExpect(jsonPath("$.raised").value(false)).andExpect(jsonPath("$.count").value(3));
        delete("/api/hands", d);
        put("/api/hands", c, null).andExpect(jsonPath("$.count").value(3));
        assertThat(hands("a-phone")).hasSize(1);
    }

    @Test
    void 손든_원우가_3교시를_열면_나머지에게_알리고_손은_내려간다() throws Exception {
        String a = signup("a", "김고대", 61);
        String b = signup("b", "이안암", 61);
        String c = signup("c", "박호랑", 60);
        registerDevice(b, "b-phone");
        put("/api/hands", a, null);
        put("/api/hands", b, null);
        put("/api/hands", c, null);
        pushes.clear();

        String body = meetupJson("오늘 한잔?", null, null, T0.plus(Duration.ofHours(2)), T0.plus(Duration.ofHours(1)),
                null, "SCHOOL").replaceFirst("\\{", "{\"fromHand\":true,");
        long id = ((Number) read(post("/api/meetups", a, body).andExpect(status().isCreated()), "$.id")).longValue();

        assertThat(hands("b-phone")).extracting(PushMessage::title).containsExactly("손든 원우가 3교시를 열었어요");
        assertThat(hands("b-phone").getFirst().path()).isEqualTo("/meetups/" + id);
        get("/api/hands", a).andExpect(jsonPath("$.raised").value(false)).andExpect(jsonPath("$.count").value(2));

        // 참여하면 손이 내려간다
        post("/api/meetups/" + id + "/join", b, null).andExpect(status().isOk());
        get("/api/hands", b).andExpect(jsonPath("$.raised").value(false)).andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void 손은_새벽_3시까지() throws Exception {
        String a = signup("a", "김고대", 61);
        put("/api/hands", a, null).andExpect(jsonPath("$.expiresAt").value("2026-03-02T18:00:00Z")); // 3/3 03:00 KST
        clock.advance(Duration.ofHours(8).plusMinutes(59)); // 3/3 02:59
        get("/api/hands", a).andExpect(jsonPath("$.raised").value(true));
        clock.advance(Duration.ofMinutes(1));
        get("/api/hands", a).andExpect(jsonPath("$.raised").value(false)).andExpect(jsonPath("$.count").value(0));
        put("/api/hands", null, null).andExpect(status().isUnauthorized());
    }
}
