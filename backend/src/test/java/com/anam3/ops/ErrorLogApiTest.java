package com.anam3.ops;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.anam3.support.ApiTestSupport;

/** 운영 오류 기록: 화면 오류 받기 · 같은 오류는 한 줄로 · 대학원장만 본다 · 개인정보는 지운다. 보안 머리글 */
class ErrorLogApiTest extends ApiTestSupport {

    @Autowired
    ErrorLogService errors;

    @BeforeEach
    void clean() {
        jdbc.update("delete from error_logs");
    }

    private static String clientError(String message) {
        return """
                {"source":"WEB","message":"%s","stack":"TypeError: x\\n    at render (https://anam3/assets/index-abc.js:1:2345)","path":"/meetups/12?tab=chat"}
                """.formatted(message);
    }

    @Test
    void 화면_오류는_로그인_없이도_받고_같은_오류는_횟수만_는다() throws Exception {
        post("/api/client-errors", null, clientError("Cannot read properties of undefined (reading 'id')"))
                .andExpect(status().isNoContent());
        clock.advance(Duration.ofMinutes(1));
        post("/api/client-errors", signup("godae", "김고대", 61),
                clientError("Cannot read properties of undefined (reading 'id')")).andExpect(status().isNoContent());

        String owner = ownerToken();
        get("/api/admin/errors", owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.open").value(1))
                .andExpect(jsonPath("$.items[0].hits").value(2))
                .andExpect(jsonPath("$.items[0].source").value("WEB"))
                .andExpect(jsonPath("$.items[0].path").value("/meetups/12"));

        long id = ((Number) read(get("/api/admin/errors", owner), "$.items[0].id")).longValue();
        post("/api/admin/errors/" + id + "/resolve", owner, null).andExpect(jsonPath("$.open").value(0));
        // 다시 나면 해결 표시가 풀린다
        post("/api/client-errors", null, clientError("Cannot read properties of undefined (reading 'id')"));
        get("/api/admin/errors", owner).andExpect(jsonPath("$.open").value(1));
    }

    @Test
    void 서버_오류도_모으고_이메일과_토큰은_지운다() throws Exception {
        errors.recordServer(new IllegalStateException("godae@korea.ac.kr 의 3교시 12 를 못 찾음"), "GET /api/meetups/12");
        errors.recordServer(new IllegalStateException("godae@korea.ac.kr 의 3교시 13 를 못 찾음"), "GET /api/meetups/13");
        get("/api/admin/errors", ownerToken())
                .andExpect(jsonPath("$.items", hasSize(1))) // 같은 곳에서 난 같은 종류
                .andExpect(jsonPath("$.items[0].source").value("SERVER"))
                .andExpect(jsonPath("$.items[0].message", containsString("[이메일]")))
                .andExpect(jsonPath("$.items[0].message", not(containsString("korea.ac.kr"))));
    }

    @Test
    void 대학원장만_본다() throws Exception {
        String manager = managerToken("prof", "박교수", 50);
        get("/api/admin/errors", manager).andExpect(status().isForbidden());
        get("/api/admin/errors", signup("godae", "김고대", 61)).andExpect(status().isForbidden());
        post("/api/client-errors", null, "{\"source\":\"SERVER\",\"message\":\"가짜 서버 오류\"}")
                .andExpect(status().isNoContent());
        get("/api/admin/errors", ownerToken()).andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void 화면을_지키는_머리글() throws Exception {
        get("/api/health", null)
                .andExpect(header().string("Content-Security-Policy", containsString("script-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'self'")))
                // 카카오톡 공유: 스크립트는 여전히 우리 서버 것만, 연결 · 양식만 카카오 두 곳
                .andExpect(header().string("Content-Security-Policy", containsString("form-action 'self' https://sharer.kakao.com;")))
                .andExpect(header().string("Content-Security-Policy", containsString("https://kapi.kakao.com")))
                .andExpect(header().string("Permissions-Policy", containsString("camera=()")))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }
}
