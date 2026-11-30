package com.anam3.meetup;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MeetupPreviewTest {

    private static final String HTML = """
            <title>안암3교시 · 수업 끝나고 번개</title>
            <meta property="og:title" content="안암3교시 · 수업 끝나고 번개" />
            <meta property="og:description" content="기본 설명" />
            """;

    @Test
    void 공유_미리보기는_3교시_정보_없이_초대_문구만_넣는다() {
        String html = MeetupPreviewController.withInvite(HTML);

        assertThat(html).contains("<meta property=\"og:title\" content=\"[안암3교시] 3교시에 초대받았어요\" />");
        assertThat(html).contains("<meta property=\"og:description\" content=\"학교 메일로 로그인하고 확인해 보세요\" />");
        assertThat(html).contains("<title>안암3교시 · 수업 끝나고 번개</title>");
        assertThat(html).doesNotContain("기본 설명");
    }
}
