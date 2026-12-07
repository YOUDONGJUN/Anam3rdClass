package com.anam3.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 심사관용 고정 인증코드: REVIEW_CODE 가 있으면 그것, 없으면 심사용 비밀번호에서 만든 숫자 6자리 */
class ReviewCodeTest {

    private static AppProperties withReview(String email, String password, String code) {
        return new AppProperties(null, null, null, null, null, null, null,
                new AppProperties.Review(email, password, code), null, null);
    }

    @Test
    void 정해_둔_코드가_있으면_그_코드() {
        assertThat(withReview("review@anam3.app", "review2026pw", " 482913 ").reviewCode()).isEqualTo("482913");
        assertThat(withReview("review@anam3.app", "review2026pw", "12ab").reviewCode()).isNull();
    }

    @Test
    void 코드가_없으면_비밀번호에서_숫자_6자리를_만든다() {
        String code = withReview("review@anam3.app", "review2026pw", null).reviewCode();
        assertThat(code).matches("\\d{6}");
        assertThat(withReview("review@anam3.app", "review2026pw", "").reviewCode()).isEqualTo(code);
        assertThat(withReview("review@anam3.app", "other2026pw", null).reviewCode()).isNotEqualTo(code);
    }

    @Test
    void 심사용_계정이_없으면_쓰지_않는다() {
        assertThat(withReview(null, "review2026pw", "482913").reviewCode()).isNull();
        assertThat(withReview("review@anam3.app", null, "482913").reviewCode()).isNull();
        assertThat(withReview("review@anam3.app", "review2026pw", "482913").isReviewCodeEmail("REVIEW@anam3.app"))
                .isFalse(); // 서비스는 소문자로 바꾼 메일을 넘긴다
        assertThat(withReview("review@anam3.app", "review2026pw", "482913").isReviewCodeEmail("review@anam3.app"))
                .isTrue();
    }
}
