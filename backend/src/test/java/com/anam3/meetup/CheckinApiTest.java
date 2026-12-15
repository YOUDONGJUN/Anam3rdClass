package com.anam3.meetup;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.anam3.support.ApiTestSupport;

/** 현장 체크인: 연 사람 폰의 숫자(QR)로, 모이기 30분 전부터 모인 뒤 3시간까지 */
class CheckinApiTest extends ApiTestSupport {

    private String code(String host, long id) throws Exception {
        return (String) read(get("/api/meetups/" + id + "/checkin", host).andExpect(status().isOk()), "$.code");
    }

    private ResultActions checkIn(String token, long id, String code) throws Exception {
        return post("/api/meetups/" + id + "/checkin", token, "{\"code\":\"" + code + "\"}");
    }

    private static String wrong(String code) {
        return String.format("%04d", (Integer.parseInt(code) + 5000) % 10_000);
    }

    @Test
    void 연_사람_폰의_숫자로_체크인하고_함께한_원우끼리_본다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        String horang = signup("horang", "박호랑", 61);
        String seoktap = signup("seoktap", "최석탑", 61);
        String outsider = signup("minju", "정민주", 61);
        long id = createMeetup(host, 2, null, Duration.ofHours(3), Duration.ofHours(2), null);
        for (String p : new String[] { anam, horang, seoktap }) {
            post("/api/meetups/" + id + "/join", p, null).andExpect(status().isOk());
        }

        // 모이기 30분 전보다 이르면 아직
        get("/api/meetups/" + id + "/checkin", host).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHECKIN_CLOSED"));
        get("/api/meetups/" + id, anam).andExpect(jsonPath("$.checkin.open").value(false));

        clock.advance(Duration.ofMinutes(160)); // 모이기 20분 전
        get("/api/meetups/" + id + "/checkin", anam).andExpect(status().isForbidden()); // 연 사람만 띄운다
        String now = code(host, id);
        get("/api/meetups/" + id + "/checkin", host).andExpect(jsonPath("$.checkedIn").value(1))
                .andExpect(jsonPath("$.total").value(4));

        checkIn(anam, id, wrong(now)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WRONG_CODE"));
        checkIn(anam, id, now).andExpect(status().isOk()).andExpect(jsonPath("$.checkedIn").value(true));
        checkIn(anam, id, "0000").andExpect(status().isOk()); // 이미 했으면 그대로
        checkIn(outsider, id, now).andExpect(status().isForbidden());

        // 방금 바뀐 숫자도 받는다 (30초 뒤 앞 숫자) · 그보다 오래된 숫자는 안 받는다
        clock.advance(Duration.ofSeconds(30));
        checkIn(horang, id, now).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(60));
        checkIn(seoktap, id, now).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WRONG_CODE"));

        // 함께한 원우: 누가 체크인했는지 · 체크인을 썼는지 (안 온 원우 미리 고르기)
        get("/api/meetups/" + id, seoktap).andExpect(jsonPath("$.checkin.open").value(true))
                .andExpect(jsonPath("$.checkin.checkedIn").value(false))
                .andExpect(jsonPath("$.checkin.count").value(3))
                .andExpect(jsonPath("$.checkin.used").value(true))
                .andExpect(jsonPath("$.participants[0].checkedIn").value(true))
                .andExpect(jsonPath("$.participants[1].checkedIn").value(true))
                .andExpect(jsonPath("$.participants[3].checkedIn").value(false));
        // 함께하지 않은 원우에게는 없다
        get("/api/meetups/" + id, outsider).andExpect(jsonPath("$.checkin").doesNotExist())
                .andExpect(jsonPath("$.participants[1].checkedIn").value(false));

        // 모인 뒤 3시간이 지나면 닫힌다
        clock.advance(Duration.ofHours(4));
        get("/api/meetups/" + id + "/checkin", host).andExpect(status().isBadRequest());
        checkIn(seoktap, id, now).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHECKIN_CLOSED"));
        get("/api/meetups/" + id, seoktap).andExpect(jsonPath("$.checkin.open").value(false))
                .andExpect(jsonPath("$.checkin.used").value(true));
    }

    @Test
    void 숫자는_10분에_10번까지_넣어_볼_수_있다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        long id = createMeetup(host, 2, null, Duration.ofHours(3), Duration.ofHours(2), null);
        post("/api/meetups/" + id + "/join", anam, null).andExpect(status().isOk());
        clock.advance(Duration.ofMinutes(170));
        String now = code(host, id);
        for (int i = 0; i < 10; i++) {
            checkIn(anam, id, wrong(now)).andExpect(status().isBadRequest());
        }
        checkIn(anam, id, now).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("TOO_MANY"));
    }

    @Test
    void 성사되지_않은_3교시는_체크인하지_않는다() throws Exception {
        String host = signup("godae", "김고대", 61);
        long id = createMeetup(host, 3, null, Duration.ofHours(3), Duration.ofHours(2), null);
        clock.advance(Duration.ofMinutes(170));
        get("/api/meetups/" + id + "/checkin", host).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHECKIN_CLOSED"));
        get("/api/meetups/" + id, host).andExpect(jsonPath("$.checkin").doesNotExist());
    }
}
