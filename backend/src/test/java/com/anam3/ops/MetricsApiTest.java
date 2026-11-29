package com.anam3.ops;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.anam3.support.ApiTestSupport;

/** 운영 지표: 대학원장만 · 이번 주에 열고 모인 3교시 · 활동한 원우 */
class MetricsApiTest extends ApiTestSupport {

    @Test
    void 이번_주_지표를_센다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        long id = createMeetup(host, 2, null, Duration.ofHours(3), Duration.ofHours(2), null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + id + "/chat", anam, "{\"body\":\"곧 가요\"}").andExpect(status().isOk());
        createMeetup(host, 5, null, Duration.ofHours(30), Duration.ofHours(4), null); // 무산될 3교시
        clock.advance(Duration.ofHours(5));

        String owner = ownerToken();
        get("/api/admin/metrics", owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.weeks.length()").value(8))
                .andExpect(jsonPath("$.weeks[7].opened").value(2))
                .andExpect(jsonPath("$.weeks[7].gathered").value(1))
                .andExpect(jsonPath("$.weeks[7].failed").value(1))
                .andExpect(jsonPath("$.weeks[7].joins").value(1))
                .andExpect(jsonPath("$.weeks[7].chats").value(1))
                .andExpect(jsonPath("$.weeks[7].activeMembers").value(2))
                .andExpect(jsonPath("$.gatherRate").value(0.5))
                .andExpect(jsonPath("$.schools[?(@.name == '고려대')].activeMembers").value(2));

        get("/api/admin/metrics", managerToken("prof", "박교수", 50)).andExpect(status().isForbidden());
    }
}
