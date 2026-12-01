package com.anam3.meetup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.anam3.push.PushMessage;
import com.anam3.push.PushType;
import com.anam3.support.ApiTestSupport;

/** 1차 장소 바꿔 확정하기: 톡방에서 이야기하다 장소가 바뀌면 연 사람이 바로 바꾼다 */
class PlaceChangeApiTest extends ApiTestSupport {

    private static final String CHICKEN = """
            {"place":"참살이 치킨","location":{"lat":37.5868,"lng":127.0297},"region":"서울 성북구"}""";

    private String host;
    private String anam;
    private long meetupId;

    private void room() throws Exception {
        host = signup("godae", "김고대", 61);
        anam = signup("anam", "이안암", 61);
        registerDevice(anam, "anam-phone");
        meetupId = createMeetup(host, 2, null, Duration.ofHours(5), Duration.ofHours(3), null);
        post("/api/meetups/" + meetupId + "/join", anam, null).andExpect(status().isOk());
        pushes.clear();
    }

    private String url() {
        return "/api/meetups/" + meetupId;
    }

    @Test
    void 연_사람이_바꾸면_확정되고_알림과_톡방_안내가_간다() throws Exception {
        room();
        get(url(), anam).andExpect(jsonPath("$.placeConfirmedAt").value(nullValue()));
        get(url() + "/chat", host).andExpect(jsonPath("$.canChangePlace").value(true));
        get(url() + "/chat", anam).andExpect(jsonPath("$.canChangePlace").value(false));

        put(url() + "/place", host, CHICKEN).andExpect(status().isOk())
                .andExpect(jsonPath("$.place").value("참살이 치킨"))
                .andExpect(jsonPath("$.location.lat").value(37.5868))
                .andExpect(jsonPath("$.region").value("서울 성북구"))
                .andExpect(jsonPath("$.placeConfirmedAt").value(notNullValue()));

        assertThat(pushes.to("anam-phone")).filteredOn(p -> p.type() == PushType.CHANGED)
                .extracting(PushMessage::body).containsExactly("장소가 바뀌었어요 · 참살이 치킨");
        get(url() + "/chat", anam)
                .andExpect(jsonPath("$.messages[-1].kind").value("PLACE"))
                .andExpect(jsonPath("$.messages[-1].body").value("참살이 치킨"));
        get("/api/me/chats", anam)
                .andExpect(jsonPath("$.rooms[0].lastPreview").value("📍 김고대님이 장소를 확정했어요: 참살이 치킨"));

        // 같은 장소로 다시 보내면 아무것도 하지 않는다
        pushes.clear();
        put(url() + "/place", host, CHICKEN).andExpect(status().isOk());
        assertThat(pushes.to("anam-phone")).isEmpty();
    }

    @Test
    void 참여자는_못_바꾸고_모임이_지나면_못_바꾼다() throws Exception {
        room();
        put(url() + "/place", anam, CHICKEN).andExpect(status().isForbidden());
        put(url() + "/place", host, "{\"place\":\"\"}").andExpect(status().isBadRequest());

        clock.set(T0.plus(Duration.ofHours(6)));
        put(url() + "/place", host, CHICKEN).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_OPEN"));
        get(url() + "/chat", host).andExpect(jsonPath("$.canChangePlace").value(false));
    }

    @Test
    void 수정_화면에서_장소를_바꿔도_확정으로_남는다() throws Exception {
        room();
        String body = """
                {"title":"치맥 번개","description":"","place":"새 호프","categories":["BEER"],"purposes":[],"openChatUrl":""}""";
        put(url(), host, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.place").value("새 호프"))
                .andExpect(jsonPath("$.placeConfirmedAt").value(notNullValue()));
        get(url() + "/chat", anam).andExpect(jsonPath("$.messages[-1].kind").value("PLACE"));
    }
}
