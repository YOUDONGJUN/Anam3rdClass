package com.anam3.meetup;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 공유 링크 미리보기. 카톡 단톡방에 /meetups/12 를 붙이면 카톡이 이 주소의 HTML 을 읽어 미리보기를 만든다.
 * 로그인 전에는 3교시를 볼 수 없으므로 DB 는 보지 않는다 — 제목 · 시간 · 인원은 물론 그 3교시가 있는지도 알리지 않고,
 * "초대 링크"라는 것만 알린다 (화면은 index.html 그대로, 로그인하면 그 3교시로 간다).
 */
@RestController
public class MeetupPreviewController {

    static final String INVITE_TITLE = "[안암3교시] 3교시에 초대받았어요";
    static final String INVITE_DESCRIPTION = "학교 메일로 로그인하고 확인해 보세요";

    @GetMapping(value = "/meetups/{id:\\d{1,18}}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> page(@PathVariable String id) throws IOException {
        ClassPathResource index = new ClassPathResource("/static/index.html");
        if (!index.exists()) {
            return ResponseEntity.notFound().build(); // 로컬 개발(화면은 Vite)
        }
        String html = withInvite(index.getContentAsString(StandardCharsets.UTF_8));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.TEXT_HTML).body(html);
    }

    /** index.html 의 미리보기 태그(og:title · og:description)만 초대 문구로 */
    static String withInvite(String html) {
        return html
                .replaceFirst("(<meta property=\"og:title\" content=\")[^\"]*",
                        "$1" + Matcher.quoteReplacement(INVITE_TITLE))
                .replaceFirst("(<meta property=\"og:description\" content=\")[^\"]*",
                        "$1" + Matcher.quoteReplacement(INVITE_DESCRIPTION));
    }
}
