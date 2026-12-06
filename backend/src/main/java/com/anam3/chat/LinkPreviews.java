package com.anam3.chat;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 톡방 지도 링크 카드. 메시지에 카카오맵 · 네이버지도 링크가 있으면 카톡처럼 이름 · 주소 · 사진 카드를 붙인다.
 * <ul>
 * <li>카카오 장소(place.map.kakao.com · kko.to): 서버가 그 페이지의 미리보기 태그(og)를 읽는다</li>
 * <li>카카오 좌표 링크(map.kakao.com/link/map/이름,위도,경도 — 3교시 장소 버튼이 만드는 링크): 주소에서 이름만 꺼낸다</li>
 * <li>네이버지도: 장소 정보를 주지 않아 "네이버지도" 기본 카드</li>
 * </ul>
 * 밖을 읽을 때는 이 지도 주소만, https 만, 넘겨주기(redirect)도 허용 목록 안에서 3번까지, 3초 · 512KB 안에서만 (서버가
 * 아무 주소나 대신 열어 주지 않게). 같은 주소는 하루 동안 다시 읽지 않는다
 */
@Component
public class LinkPreviews {

    private static final Logger log = LoggerFactory.getLogger(LinkPreviews.class);

    public enum Site { KAKAO, NAVER }

    public record LinkPreview(String url, Site site, String title, String description, String imageUrl) {
    }

    /** 서버가 읽어도 되는 곳 (카카오 장소 페이지와 그 짧은 주소) */
    static final Set<String> FETCH_HOSTS = Set.of("place.map.kakao.com", "kko.to", "map.kakao.com", "m.map.kakao.com");
    private static final Set<String> KAKAO_HOSTS = Set.of("place.map.kakao.com", "kko.to", "map.kakao.com",
            "m.map.kakao.com");
    private static final Set<String> NAVER_HOSTS = Set.of("naver.me", "map.naver.com", "m.map.naver.com",
            "m.place.naver.com", "pcmap.place.naver.com");
    private static final String NAVER_IMAGE = "https://ssl.pstatic.net/static/maps/assets/images/og-map-400x200.png";

    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"']+");
    private static final Pattern TRAILING = Pattern.compile("[.,!?;:)\\]}>'\"」』]+$");
    private static final Pattern META = Pattern.compile("<meta\\s[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR = Pattern.compile("(property|name|content)\\s*=\\s*\"([^\"]*)\"",
            Pattern.CASE_INSENSITIVE);
    private static final Duration TIMEOUT = Duration.ofSeconds(3);
    private static final int MAX_BYTES = 512 * 1024;
    private static final int MAX_REDIRECTS = 3;
    private static final Duration CACHE = Duration.ofDays(1);

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(TIMEOUT)
            .build();
    /** 한 번에 하나씩, 밀리면 버린다 (카드가 없어도 메시지는 그대로) */
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 60, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100), new ThreadPoolExecutor.DiscardPolicy());
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(LinkPreview preview, Instant until) {
    }

    public LinkPreviews(JdbcTemplate jdbc, NamedParameterJdbcTemplate named, Clock clock) {
        this.jdbc = jdbc;
        this.named = named;
        this.clock = clock;
    }

    /** 글 속 첫 지도 링크 (없으면 null) */
    static String findMapUrl(String body) {
        if (body == null) {
            return null;
        }
        Matcher m = URL.matcher(body);
        while (m.find()) {
            String url = TRAILING.matcher(m.group()).replaceAll("");
            String host = hostOf(url);
            if (host != null && (KAKAO_HOSTS.contains(host) || NAVER_HOSTS.contains(host))) {
                return url;
            }
        }
        return null;
    }

    /** 밖을 읽지 않고 만들 수 있는 카드 (카카오 좌표 링크 · 네이버). 읽어야 하면 null */
    static LinkPreview quick(String url) {
        String host = hostOf(url);
        if (host == null) {
            return null;
        }
        if (NAVER_HOSTS.contains(host)) {
            return new LinkPreview(url, Site.NAVER, "네이버지도", null, NAVER_IMAGE);
        }
        String path = URI.create(url).getRawPath();
        if (host.equals("map.kakao.com") && path != null
                && (path.startsWith("/link/map/") || path.startsWith("/link/to/"))) {
            String rest = path.substring(path.indexOf("/link/") + 6);
            rest = rest.substring(rest.indexOf('/') + 1);
            String name = URLDecoder.decode(rest.split(",")[0], StandardCharsets.UTF_8).strip();
            return new LinkPreview(url, Site.KAKAO, name.isEmpty() ? "카카오맵" : cut(name, 200), null, null);
        }
        return null;
    }

    /**
     * 장소 칸에 붙인 카카오맵 링크의 가게 이름 (못 읽으면 null). 네이버지도는 장소 정보를 주지 않아 늘 null.
     * 기다렸다 바로 돌려준다 (3초 안, 같은 주소는 하루 동안 다시 읽지 않는다)
     */
    public String placeName(String url) {
        String host = hostOf(url);
        if (host == null || !KAKAO_HOSTS.contains(host)) {
            return null;
        }
        LinkPreview p = quick(url);
        if (p == null) {
            p = fetchCached(url);
        }
        if (p == null || p.title() == null) {
            return null;
        }
        String name = p.title().replaceFirst("\\s*[|\\-]\\s*카카오맵$", "").strip();
        return name.isEmpty() || name.equals("카카오맵") ? null : name;
    }

    /** 메시지를 보냈다: 지도 링크가 있으면 뒤에서 카드를 만들어 저장하고 onSaved (화면에 알린다) */
    public void attachLater(Long messageId, String body, Runnable onSaved) {
        String url = findMapUrl(body);
        if (url == null) {
            return;
        }
        executor.execute(() -> {
            try {
                LinkPreview p = quick(url);
                if (p == null) {
                    p = fetchCached(url);
                }
                if (p != null && save(messageId, p)) {
                    onSaved.run();
                }
            } catch (RuntimeException e) {
                log.debug("링크 카드를 만들지 못했어요: {}", url, e);
            }
        });
    }

    /** 메시지들의 카드 */
    public Map<Long, LinkPreview> of(Collection<Long> messageIds) {
        Map<Long, LinkPreview> out = new HashMap<>();
        if (messageIds.isEmpty()) {
            return out;
        }
        named.query("select message_id, url, site, title, description, image_url from chat_link_previews"
                + " where message_id in (:ids)", Map.of("ids", messageIds), rs -> {
                    out.put(rs.getLong(1), new LinkPreview(rs.getString(2), Site.valueOf(rs.getString(3)),
                            rs.getString(4), rs.getString(5), rs.getString(6)));
                });
        return out;
    }

    private boolean save(Long messageId, LinkPreview p) {
        try {
            jdbc.update("insert into chat_link_previews (message_id, url, site, title, description, image_url, created_at)"
                    + " values (?, ?, ?, ?, ?, ?, ?)", messageId, cut(p.url(), 1000), p.site().name(),
                    cut(p.title(), 200), cut(p.description(), 300), cut(p.imageUrl(), 1000),
                    Timestamp.from(clock.instant()));
            return true;
        } catch (DataIntegrityViolationException e) {
            return false; // 메시지가 지워졌거나 이미 있다
        }
    }

    private LinkPreview fetchCached(String url) {
        Instant now = clock.instant();
        Cached hit = cache.get(url);
        if (hit != null && hit.until().isAfter(now)) {
            return hit.preview();
        }
        LinkPreview p = fetch(url);
        if (cache.size() > 500) {
            cache.clear();
        }
        cache.put(url, new Cached(p, now.plus(CACHE)));
        return p;
    }

    /** 허용한 카카오 주소만 https 로 읽어 og 태그로 카드를 만든다. 못 읽으면 null */
    LinkPreview fetch(String url) {
        String current = url.startsWith("http://") ? "https://" + url.substring(7) : url;
        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                String host = hostOf(current);
                if (host == null || !FETCH_HOSTS.contains(host) || !current.startsWith("https://")) {
                    return null;
                }
                HttpRequest req = HttpRequest.newBuilder(URI.create(current)).timeout(TIMEOUT)
                        .header("User-Agent", "Mozilla/5.0 (compatible; anam3-link-preview/1.0)")
                        .header("Accept", "text/html").GET().build();
                HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
                int code = res.statusCode();
                if (code >= 300 && code < 400) {
                    String next = res.headers().firstValue("Location").orElse(null);
                    res.body().close();
                    if (next == null) {
                        return null;
                    }
                    current = URI.create(current).resolve(next).toString();
                    continue;
                }
                if (code != 200) {
                    res.body().close();
                    return null;
                }
                String html;
                try (InputStream in = res.body()) {
                    html = new String(in.readNBytes(MAX_BYTES), StandardCharsets.UTF_8);
                }
                return fromOg(url, html);
            }
        } catch (IOException | IllegalArgumentException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        return null;
    }

    /** og:title · og:description · og:image 로 카드 (사진은 카카오 이미지 서버 것만 — 화면 보안 정책) */
    static LinkPreview fromOg(String url, String html) {
        Map<String, String> og = new HashMap<>();
        Matcher meta = META.matcher(html);
        while (meta.find()) {
            String key = null;
            String content = null;
            Matcher a = ATTR.matcher(meta.group());
            while (a.find()) {
                String name = a.group(1).toLowerCase(Locale.ROOT);
                if (name.equals("content")) {
                    content = a.group(2);
                } else {
                    key = a.group(2).toLowerCase(Locale.ROOT);
                }
            }
            if (key != null && content != null && key.startsWith("og:")) {
                og.putIfAbsent(key, unescape(content));
            }
        }
        String title = og.get("og:title");
        if (title == null || title.isBlank()) {
            return null;
        }
        String image = og.get("og:image");
        if (image != null && image.startsWith("//")) {
            image = "https:" + image;
        }
        String imageHost = image == null ? null : hostOf(image);
        if (imageHost == null || !imageHost.endsWith(".kakaocdn.net") || !image.startsWith("https://")) {
            image = null;
        }
        return new LinkPreview(url, Site.KAKAO, cut(title, 200), cut(og.get("og:description"), 300), image);
    }

    static String hostOf(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null ? null : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String unescape(String s) {
        return s.replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&amp;", "&");
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
