package com.anam3.school;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.anam3.support.ApiTestSupport;

/** 특수대학원: 학교마다 대학원이 여럿 — 대학원별 최신 기수, 우리 기수만 3교시는 같은 대학원 같은 기수끼리 */
class SpecialGraduateSchoolApiTest extends ApiTestSupport {

    private static final Duration IN_2H = Duration.ofHours(2);
    private static final Duration IN_1H = Duration.ofHours(1);

    @Test
    void 학교마다_특수대학원이_학과_목록에_있다() throws Exception {
        get("/api/auth/signup-options", null)
                .andExpect(status().isOk())
                // 고려대: SW·AI융합대학원 전공 셋 다음에 그 대학원의 그 외 전공 줄, 그리고 다른 특수대학원
                .andExpect(jsonPath("$.schools[0].departments[0].name").value("소프트웨어보안학과"))
                .andExpect(jsonPath("$.schools[0].departments[3].name").value("SW·AI융합대학원"))
                .andExpect(jsonPath("$.schools[0].departments[3].graduateSchool").isEmpty())
                .andExpect(jsonPath("$.schools[0].departments[3].latestCohort").isEmpty())
                .andExpect(jsonPath("$.schools[0].departments[*].name").value(hasItems("교육대학원", "정책대학원",
                        "미디어대학원", "법무대학원")))
                .andExpect(jsonPath("$.schools[0].departments[?(@.name == '교육대학원')].graduateSchool")
                        .value(contains("교육대학원")))
                .andExpect(jsonPath("$.schools[0].departments[?(@.name == '교육대학원')].latestCohort")
                        .value(contains(99)))
                // 연세대 공학대학원: 이미 있던 인공지능전공 말고 그 외 전공 줄
                .andExpect(jsonPath("$.schools[1].departments[?(@.graduateSchool == '공학대학원')].name")
                        .value(contains("인공지능전공", "공학대학원")))
                .andExpect(jsonPath("$.schools[2].departments[*].name").value(hasItems("정보통신대학원", "유학대학원")))
                .andExpect(jsonPath("$.schools[3].departments[*].name").value(hasItems("AI·SW대학원", "교육대학원")))
                .andExpect(jsonPath("$.schools[4].departments[*].name").value(hasItems("인공지능융합대학원", "공학대학원")));
    }

    @Test
    void 기수는_대학원마다_다르다() throws Exception {
        long education = departmentId("KU", "교육");
        long ai = departmentId("KU", "인융");

        // 고려대 최신 기수는 62기지만 교육대학원은 따로 (임시 99기)
        String token = signup("edu", "김교육", 80, education);
        get("/api/me", token)
                .andExpect(jsonPath("$.graduateSchool").value("교육대학원"))
                .andExpect(jsonPath("$.departmentLabel").value("교육대학원"))
                .andExpect(jsonPath("$.cohort").value(80));

        String profileToken = verifyEmail(startSignup("ai80"), "ai80@korea.ac.kr");
        post("/api/auth/signup", null, profileJson(profileToken, "이인융", 80, ai))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_COHORT"));
        post("/api/auth/signup", null, profileJson(profileToken, "이인융", 62, ai)).andExpect(status().isCreated());

        // 대학원장이 대학원을 더하면서 최신 기수를 정하고, 나중에 고친다 (비우면 학교의 최신 기수)
        String owner = ownerToken();
        post("/api/admin/schools/" + schoolId("KU") + "/departments", owner,
                "{\"name\":\"경영대학원\",\"shortName\":\"경영\",\"graduateSchool\":\"경영대학원\",\"latestCohort\":85}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].departments[?(@.shortName == '경영')].latestCohort").value(contains(85)));
        long business = departmentId("KU", "경영");
        String late = verifyEmail(startSignup("biz86"), "biz86@korea.ac.kr");
        post("/api/auth/signup", null, profileJson(late, "박경영", 86, business))
                .andExpect(jsonPath("$.code").value("INVALID_COHORT"));
        put("/api/admin/departments/" + business, owner,
                "{\"name\":\"경영대학원\",\"shortName\":\"경영\",\"graduateSchool\":\"경영대학원\",\"latestCohort\":90}")
                .andExpect(status().isOk());
        post("/api/auth/signup", null, profileJson(late, "박경영", 86, business)).andExpect(status().isCreated());
    }

    @Test
    void 우리_기수만_3교시는_같은_대학원_같은_기수만_보고_참여한다() throws Exception {
        String host = signup("godae", "김고대", 61, departmentId("KU", "인융"));       // SW·AI융합대학원 61기
        String sameGrad = signup("sobo", "이소보", 61, departmentId("KU", "소보"));   // SW·AI융합대학원 61기
        String otherGrad = signup("edu", "박교육", 61, departmentId("KU", "교육"));   // 교육대학원 61기
        registerDevice(sameGrad, "same-phone");
        registerDevice(otherGrad, "other-phone");

        long id = createMeetup(host, 2, 6, IN_2H, IN_1H, null, "COHORT");

        // 알림도 같은 대학원 같은 기수에게만
        assertThat(pushes.to("same-phone")).hasSize(1);
        assertThat(pushes.to("other-phone")).isEmpty();

        get("/api/meetups", sameGrad).andExpect(jsonPath("$", hasSize(1)));
        post("/api/meetups/" + id + "/join", sameGrad, null).andExpect(status().isOk());

        // 기수 번호만 같은 다른 대학원: 목록에 안 보이고, 링크로 들어와도 안내만, 참여도 막힌다
        get("/api/meetups", otherGrad).andExpect(jsonPath("$", hasSize(0)));
        get("/api/meetups/" + id, otherGrad)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COHORT_ONLY"))
                .andExpect(jsonPath("$.message").value("고려대 SW·AI융합대학원 61기 전용 3교시예요"));
        post("/api/meetups/" + id + "/join", otherGrad, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COHORT_ONLY"));

        // 우리 학교 3교시는 대학원이 달라도 같은 학교면 누구나
        long school = createMeetup(host, 2, 6, IN_2H, IN_1H, null, "SCHOOL");
        get("/api/meetups/" + school, otherGrad)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canJoin").value(true));
    }
}
