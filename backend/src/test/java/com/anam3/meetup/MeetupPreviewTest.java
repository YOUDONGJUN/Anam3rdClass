package com.anam3.meetup;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.anam3.meetup.MeetupPreviewController.MeetupPreview;

class MeetupPreviewTest {

    private static final String HTML = """
            <title>안암3교시 · 수업 끝나고 번개</title>
            <meta property="og:title" content="안암3교시 · 수업 끝나고 번개" />
            <meta property="og:description" content="기본 설명" />
            """;

    @Test
    void 공유_미리보기는_제목_시간_인원만_넣고_특수문자를_이스케이프한다() {
        MeetupPreview p = new MeetupPreview(1L, "치맥 \"한잔\" & $1", Instant.parse("2026-12-01T10:00:00Z"), 2, 3, 6,
                MeetupStatus.RECRUITING, "고려대", "안암3교시");

        String html = MeetupPreviewController.withPreview(HTML, p);

        assertThat(html).contains("<meta property=\"og:title\" content=\"[안암3교시] 치맥 &quot;한잔&quot; &amp; $1\" />");
        assertThat(html).contains("12월 1일 (화) 19:00 · 2/6명 · 3명이면 성사");
        assertThat(html).contains("<title>[안암3교시] 치맥");
        assertThat(html).doesNotContain("기본 설명");
    }
}
