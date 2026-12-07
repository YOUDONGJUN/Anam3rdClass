package com.anam3.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.anam3.bootstrap.ReviewerBootstrap;
import com.anam3.common.AppProperties;
import com.anam3.member.MemberRepository;
import com.anam3.school.DepartmentRepository;
import com.anam3.school.SchoolRepository;
import com.anam3.support.ApiTestSupport;
import com.anam3.support.FakeAppleClient;

/**
 * 스토어 심사관: Apple 로 로그인한 뒤 학교 이메일 칸에 심사용 계정 메일을 넣으면 메일 없이 정해 둔 코드로 통과하고,
 * 그 심사용 계정에 Apple 이 이어진다 (학교 메일이 없어 인증코드를 받을 수 없으니)
 */
@TestPropertySource(properties = {
        "app.review.email=" + ReviewerAppleCodeApiTest.REVIEW_EMAIL,
        "app.review.password=review2026pw",
        "app.review.code=" + ReviewerAppleCodeApiTest.REVIEW_CODE,
})
class ReviewerAppleCodeApiTest extends ApiTestSupport {

    static final String REVIEW_EMAIL = "review@anam3.app";
    static final String REVIEW_CODE = "482913";

    @Autowired
    AppProperties props;

    @Autowired
    MemberRepository members;

    @Autowired
    SchoolRepository schools;

    @Autowired
    DepartmentRepository departments;

    @Autowired
    PlatformTransactionManager transactionManager;

    @BeforeEach
    void createReviewer() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                new ReviewerBootstrap(props, members, schools, departments, clock).run(null));
    }

    private String appleSignupToken(String key) throws Exception {
        return read(post("/api/auth/apple", null, """
                {"identityToken":"%s","authorizationCode":"%s","nonce":"%s"}
                """.formatted(FakeAppleClient.token(key), FakeAppleClient.code(key), FakeAppleClient.NONCE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("EMAIL_REQUIRED")), "$.signupToken");
    }

    private ResultActions emailStartCode(String email) throws Exception {
        String token = read(post("/api/auth/email/start", null, "{}").andExpect(status().isOk()), "$.signupToken");
        return requestCode(token, email);
    }

    @Test
    void Apple로_시작하면_심사용_메일과_정해_둔_코드로_심사용_계정에_이어진다() throws Exception {
        String signupToken = appleSignupToken("reviewer");
        requestCode(signupToken, REVIEW_EMAIL).andExpect(status().isOk())
                .andExpect(jsonPath("$.schoolName").value("고려대학교"));
        assertThat(mailer.sentTo(REVIEW_EMAIL)).isFalse();

        verifyCode(signupToken, REVIEW_EMAIL, REVIEW_CODE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("DONE"))
                .andExpect(jsonPath("$.member.email").value(REVIEW_EMAIL));
        assertThat(jdbc.queryForObject("select apple_sub from members where email = ?", String.class, REVIEW_EMAIL))
                .isEqualTo(FakeAppleClient.sub("reviewer"));
    }

    @Test
    void 틀린_코드로는_통과하지_못한다() throws Exception {
        String signupToken = appleSignupToken("reviewer");
        requestCode(signupToken, REVIEW_EMAIL).andExpect(status().isOk());
        verifyCode(signupToken, REVIEW_EMAIL, "000000")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_CODE"));
    }

    @Test
    void 이메일로_시작하면_심사용_메일은_학교_메일이_아니라_막힌다() throws Exception {
        // 정해 둔 코드로 심사용 계정 비밀번호를 바꾸지 못하게
        emailStartCode(REVIEW_EMAIL).andExpect(status().isBadRequest());
        assertThat(mailer.sentTo(REVIEW_EMAIL)).isFalse();
    }
}
