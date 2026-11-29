package com.anam3.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.anam3.support.ApiTestSupport;

/** 다른 기기에서 모두 로그아웃: 예전 토큰은 끊기고, 이 기기는 새 토큰으로 이어서, 다른 기기로는 알림이 안 간다 */
class LogoutOthersApiTest extends ApiTestSupport {

    @Test
    void 다른_기기의_로그인과_알림을_끊는다() throws Exception {
        String phone = signup("godae", "김고대", 61);
        String laptop = login("godae");
        registerDevice(phone, "phone-token");
        registerDevice(laptop, "laptop-token");

        String fresh = read(post("/api/me/logout-others", phone, "{\"keepToken\":\"phone-token\"}")
                .andExpect(status().isOk()), "$.token");

        get("/api/me", laptop).andExpect(status().isUnauthorized());
        get("/api/me", phone).andExpect(status().isUnauthorized()); // 이 기기도 예전 토큰은 끊긴다
        get("/api/me", fresh).andExpect(status().isOk());
        assertThat(jdbc.queryForList("select token from push_devices", String.class)).containsExactly("phone-token");
    }

    @Test
    void 남길_기기를_안_보내면_알림_기기를_모두_지운다() throws Exception {
        String me = signup("godae", "김고대", 61);
        registerDevice(me, "a");
        String fresh = read(post("/api/me/logout-others", me, null).andExpect(status().isOk()), "$.token");
        get("/api/me", fresh).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from push_devices", Integer.class)).isZero();
        post("/api/me/logout-others", null, null).andExpect(status().isUnauthorized());
    }
}
