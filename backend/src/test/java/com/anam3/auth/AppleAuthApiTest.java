package com.anam3.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.anam3.support.ApiTestSupport;
import com.anam3.support.FakeAppleClient;

/** 아이폰 앱 Apple 로그인: 카카오처럼 처음이면 학교 이메일 인증, 이미 있는 학교 이메일이면 그 계정에 연결 */
class AppleAuthApiTest extends ApiTestSupport {

    private ResultActions appleLogin(String key) throws Exception {
        return post("/api/auth/apple", null, """
                {"identityToken":"%s","authorizationCode":"%s","nonce":"%s"}
                """.formatted(FakeAppleClient.token(key), FakeAppleClient.code(key), FakeAppleClient.NONCE));
    }

    private String appleSub(String email) {
        return jdbc.queryForObject("select apple_sub from members where email = ?", String.class, email);
    }

    @Test
    void 처음_온_Apple_계정은_학교_이메일_인증을_거쳐_비밀번호_없이_가입한다() throws Exception {
        String signupToken = read(appleLogin("godae").andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("EMAIL_REQUIRED")), "$.signupToken");
        String profileToken = verifyEmail(signupToken, "godae@korea.ac.kr");
        post("/api/auth/signup", null, profileJson(profileToken, "김고대", 61, departmentId("KU", "인융")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.step").value("DONE"));
        assertThat(appleSub("godae@korea.ac.kr")).isEqualTo(FakeAppleClient.sub("godae"));

        // 다음부터는 Apple 로그인만으로
        appleLogin("godae").andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("DONE"))
                .andExpect(jsonPath("$.member.name").value("김고대"));
    }

    @Test
    void 카카오로_가입한_원우가_Apple로_오면_학교_이메일_인증_뒤_같은_계정에_연결한다() throws Exception {
        signup("godae", "김고대", 61);
        long id = memberId("godae");

        String signupToken = read(appleLogin("godae-iphone").andExpect(status().isOk()), "$.signupToken");
        requestCode(signupToken, "godae@korea.ac.kr").andExpect(status().isOk());
        verifyCode(signupToken, "godae@korea.ac.kr", mailer.lastCode("godae@korea.ac.kr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("DONE"))
                .andExpect(jsonPath("$.member.id").value(id));
        assertThat(appleSub("godae@korea.ac.kr")).isEqualTo(FakeAppleClient.sub("godae-iphone"));

        // 카카오 로그인도 그대로 된다
        login("godae");
    }

    @Test
    void 다른_원우에_연결된_Apple_계정으로는_잇지_못한다() throws Exception {
        String signupToken = read(appleLogin("shared").andExpect(status().isOk()), "$.signupToken");
        String profileToken = verifyEmail(signupToken, "godae@korea.ac.kr");
        post("/api/auth/signup", null, profileJson(profileToken, "김고대", 61, departmentId("KU", "인융")))
                .andExpect(status().isCreated());
        signup("anam", "이안암", 60);

        // 같은 Apple 계정의 오래된 가입 토큰으로 다른 원우 이메일을 인증해도 연결되지 않는다
        requestCode(signupToken, "anam@korea.ac.kr").andExpect(status().isOk());
        verifyCode(signupToken, "anam@korea.ac.kr", mailer.lastCode("anam@korea.ac.kr"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLE_IN_USE"));
    }

    @Test
    void 토큰이나_nonce가_틀리면_실패() throws Exception {
        post("/api/auth/apple", null, """
                {"identityToken":"nope","authorizationCode":null,"nonce":"%s"}
                """.formatted(FakeAppleClient.NONCE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("APPLE_LOGIN_FAILED"));
        post("/api/auth/apple", null, """
                {"identityToken":"%s","nonce":"replayed"}
                """.formatted(FakeAppleClient.token("godae")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("APPLE_LOGIN_FAILED"));
    }

    @Test
    void 탈퇴하면_Apple_연결을_푼다() throws Exception {
        String signupToken = read(appleLogin("godae").andExpect(status().isOk()), "$.signupToken");
        String profileToken = verifyEmail(signupToken, "godae@korea.ac.kr");
        String token = read(post("/api/auth/signup", null,
                profileJson(profileToken, "김고대", 61, departmentId("KU", "인융")))
                .andExpect(status().isCreated()), "$.token");

        delete("/api/me", token).andExpect(status().isNoContent());
        assertThat(apple.revoked()).containsExactly("apple-rt-godae");

        // 같은 Apple 계정으로 다시 오면 새로 가입한다
        appleLogin("godae").andExpect(status().isOk()).andExpect(jsonPath("$.step").value("EMAIL_REQUIRED"));
    }
}
