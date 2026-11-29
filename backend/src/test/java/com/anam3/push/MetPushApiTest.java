package com.anam3.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.anam3.support.ApiTestSupport;

/** 함께했던 원우의 새 3교시: 한 번 모였던 원우에게는 학교 전체 알림 대신 이 알림이 간다 */
class MetPushApiTest extends ApiTestSupport {

    private List<PushType> types(String device) {
        return pushes.to(device).stream().map(PushMessage::type).toList();
    }

    /** host 와 anam 이 실제로 모였다 (성사 → 모임 시간 지남) */
    private void gathered(String host, String anam) throws Exception {
        long id = createMeetup(host, 2, null, Duration.ofHours(3), Duration.ofHours(2), null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        clock.advance(Duration.ofHours(4));
    }

    @Test
    void 함께했던_원우는_새_3교시를_따로_받는다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        String horang = signup("horang", "박호랑", 61);
        gathered(host, anam);
        registerDevice(anam, "anam-phone");
        registerDevice(horang, "horang-phone");

        createMeetup(host, 3, null, Duration.ofHours(7), Duration.ofHours(6), null); // T0 기준 (지금은 +4시간)

        assertThat(types("anam-phone")).containsExactly(PushType.MET);
        assertThat(pushes.to("anam-phone").getFirst().title()).isEqualTo("함께했던 원우의 새 3교시");
        assertThat(types("horang-phone")).containsExactly(PushType.SCHOOL);
        // 알림함에도 남는다
        assertThat(jdbc.queryForObject("select count(*) from notifications where type = 'MET'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void 함께했던_원우_알림만_켜_둘_수_있다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        gathered(host, anam);
        registerDevice(anam, "anam-phone");
        put("/api/me/push/settings", anam, "{\"off\":[\"SCHOOL\",\"FEDERATION\"]}").andExpect(status().isOk());

        createMeetup(host, 3, null, Duration.ofHours(7), Duration.ofHours(6), null);
        assertThat(types("anam-phone")).containsExactly(PushType.MET);

        // 반대로 함께했던 원우 알림을 끄면 우리 학교 새 3교시로 받는다
        pushes.clear();
        put("/api/me/push/settings", anam, "{\"off\":[\"MET\"]}").andExpect(status().isOk());
        createMeetup(host, 3, null, Duration.ofHours(10), Duration.ofHours(9), null);
        assertThat(types("anam-phone")).containsExactly(PushType.SCHOOL);
    }

    @Test
    void 모이지_못한_3교시와_못_보는_3교시는_세지_않는다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        String sinchon = signup("sinchon@yonsei.ac.kr", "최신촌", 30);
        // 무산된 3교시를 함께했다
        long failed = createMeetup(host, 3, null, Duration.ofHours(3), Duration.ofHours(2), null);
        post("/api/meetups/" + failed + "/join", anam, null).andExpect(status().isOk());
        clock.advance(Duration.ofHours(4));
        registerDevice(anam, "anam-phone");
        registerDevice(sinchon, "sinchon-phone");

        createMeetup(host, 3, null, Duration.ofHours(7), Duration.ofHours(6), null);
        assertThat(types("anam-phone")).containsExactly(PushType.SCHOOL);
        assertThat(types("sinchon-phone")).isEmpty(); // 다른 학교는 우리 학교 3교시를 받지 않는다
    }
}
