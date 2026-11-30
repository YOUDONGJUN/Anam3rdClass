package com.anam3.meetup;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import com.anam3.common.ApiException;

/**
 * 공유 링크 미리보기 (로그인 없이).
 * 카톡 단톡방에 /meetups/12 를 붙이면 카톡이 이 주소의 HTML 을 읽어 미리보기를 만든다 → index.html 의 og 태그를 그 3교시로 바꿔 준다.
 * 가입 전 원우에게도 같은 내용을 보여 준다. 밖으로 나가는 글이라 장소 · 이름 · 설명은 넣지 않는다 (제목 · 시간 · 인원만).
 */
@RestController
public class MeetupPreviewController {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm", Locale.KOREAN);

    private final MeetupRepository meetups;
    private final Clock clock;

    public MeetupPreviewController(MeetupRepository meetups, Clock clock) {
        this.meetups = meetups;
        this.clock = clock;
    }

    /** 가입 전 미리보기에 쓰는 내용 */
    public record MeetupPreview(Long id, String title, Instant meetAt, int participantCount, Integer minPeople,
            Integer maxPeople, MeetupStatus status, String schoolShortName, String serviceName) {
    }

    @Transactional(readOnly = true)
    @GetMapping("/api/public/meetups/{id}/preview")
    public MeetupPreview preview(@PathVariable Long id) {
        Meetup m = meetups.findById(id).orElseThrow(() -> ApiException.notFound("없는 3교시예요"));
        return toPreview(m, clock.instant());
    }

    /** 화면 주소: index.html 그대로 + 미리보기 태그만 이 3교시로 */
    @Transactional(readOnly = true)
    @GetMapping(value = "/meetups/{id}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> page(@PathVariable String id) throws IOException {
        ClassPathResource index = new ClassPathResource("/static/index.html");
        if (!index.exists()) {
            return ResponseEntity.notFound().build(); // 로컬 개발(화면은 Vite)
        }
        String html = index.getContentAsString(StandardCharsets.UTF_8);
        if (id.matches("\\d{1,18}")) {
            Meetup m = meetups.findById(Long.valueOf(id)).orElse(null);
            if (m != null) {
                html = withPreview(html, toPreview(m, clock.instant()));
            }
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.TEXT_HTML).body(html);
    }

    static MeetupPreview toPreview(Meetup m, Instant now) {
        return new MeetupPreview(m.getId(), m.getTitle(), m.getMeetAt(), m.getParticipantCount(), m.getMinPeople(),
                m.getMaxPeople(), m.statusAt(now),
                m.getSchool().getShortName(), m.getSchool().getPlace() + "3교시");
    }

    /** "[안암3교시] 수업 끝나고 치맥 한잔?" / "12월 1일 (화) 19:00 · 2/6명 · 3명이면 성사" */
    static String withPreview(String html, MeetupPreview p) {
        String title = "[" + p.serviceName() + "] " + p.title();
        StringBuilder desc = new StringBuilder(WHEN.format(p.meetAt().atZone(SEOUL)))
                .append(" · ").append(p.participantCount())
                .append(p.maxPeople() == null ? "명" : "/" + p.maxPeople() + "명");
        switch (p.status()) {
            case RECRUITING -> desc.append(p.minPeople() == null ? " · 누구나 와요" : " · " + p.minPeople() + "명이면 성사");
            case CONFIRMED -> desc.append(" · 성사!");
            default -> desc.append(" · 지난 3교시");
        }
        desc.append(" — 학교 메일로 가입하고 나도 콜");
        String t = HtmlUtils.htmlEscape(title, "UTF-8");
        String d = HtmlUtils.htmlEscape(desc.toString(), "UTF-8");
        return html
                .replaceFirst("(<meta property=\"og:title\" content=\")[^\"]*", "$1" + quote(t))
                .replaceFirst("(<meta property=\"og:description\" content=\")[^\"]*", "$1" + quote(d))
                .replaceFirst("<title>[^<]*</title>", "<title>" + quote(t) + "</title>");
    }

    private static String quote(String s) {
        return java.util.regex.Matcher.quoteReplacement(s);
    }
}
