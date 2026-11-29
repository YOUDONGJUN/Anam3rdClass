package com.anam3.ops;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.anam3.common.ApiException;

/**
 * 운영 오류 기록. 같은 오류는 한 줄로 모아 횟수만 늘린다 (fingerprint: 어디서 · 무슨 오류 · 맨 위 코드 위치).
 * 오류가 난 요청의 트랜잭션과 따로 저장한다 — 그 요청이 되돌려져도 기록은 남게.
 * 기록하다 실패해도 원래 요청에는 영향을 주지 않는다.
 */
@Service
public class ErrorLogService {

    private static final Logger log = LoggerFactory.getLogger(ErrorLogService.class);
    /** 이만큼 넘게 쌓이면 오래된(해결한 것부터) 기록을 지운다 */
    static final int MAX_ROWS = 300;
    /** 해결한 지 이만큼 지난 기록은 지운다 */
    static final Duration KEEP_RESOLVED = Duration.ofDays(30);
    private static final Pattern NUMBERS = Pattern.compile("\\d+");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    private static final Pattern TOKEN = Pattern.compile("(?i)(bearer\\s+)?eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+");

    public enum Source {
        SERVER,
        WEB,
        APP
    }

    public record ErrorView(Long id, Source source, String message, String detail, String path, String userAgent,
            int hits, Instant firstSeenAt, Instant lastSeenAt, boolean resolved) {
    }

    public record ErrorList(List<ErrorView> items, long open) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate newTx;
    private final Clock clock;

    public ErrorLogService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, Clock clock) {
        this.jdbc = jdbc;
        this.newTx = new TransactionTemplate(transactionManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /** 서버에서 처리하지 못한 오류 */
    public void recordServer(Throwable e, String path) {
        StackTraceElement top = firstOwnFrame(e);
        String where = top == null ? "" : top.getClassName() + "." + top.getMethodName();
        String message = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        record(Source.SERVER, message, stack(e), path, null, e.getClass().getName() + "|" + where);
    }

    /** 화면에서 난 오류 (ClientErrorController) */
    public void recordClient(Source source, String message, String stack, String path, String userAgent) {
        String firstLine = stack == null ? "" : stack.lines().filter(l -> !l.isBlank()).skip(1).findFirst().orElse("");
        record(source, message, stack, path, userAgent, normalize(message) + "|" + normalize(firstLine));
    }

    private void record(Source source, String message, String detail, String path, String userAgent, String key) {
        try {
            String clean = scrub(shorten(message == null || message.isBlank() ? "(내용 없음)" : message, 500));
            String fingerprint = sha256(source + "|" + key);
            Timestamp now = Timestamp.from(clock.instant());
            newTx.executeWithoutResult(status -> {
                int updated = jdbc.update("""
                        update error_logs set hits = hits + 1, last_seen_at = ?, resolved = false, path = ?
                        where fingerprint = ?
                        """, now, shorten(stripQuery(path), 300), fingerprint);
                if (updated == 0) {
                    jdbc.update("""
                            insert into error_logs (fingerprint, source, message, detail, path, user_agent, hits,
                                first_seen_at, last_seen_at, resolved)
                            values (?, ?, ?, ?, ?, ?, 1, ?, ?, false)
                            """, fingerprint, source.name(), clean, scrub(shorten(detail, 4000)),
                            shorten(stripQuery(path), 300), shorten(userAgent, 300), now, now);
                    trim();
                }
            });
        } catch (RuntimeException e) {
            log.warn("오류 기록을 남기지 못했습니다: {}", e.getMessage());
        }
    }

    public ErrorList list() {
        List<ErrorView> items = jdbc.query("""
                select id, source, message, detail, path, user_agent, hits, first_seen_at, last_seen_at, resolved
                from error_logs order by resolved, last_seen_at desc, id desc
                """, (rs, i) -> new ErrorView(rs.getLong("id"), Source.valueOf(rs.getString("source")),
                rs.getString("message"), rs.getString("detail"), rs.getString("path"), rs.getString("user_agent"),
                rs.getInt("hits"), rs.getTimestamp("first_seen_at").toInstant(),
                rs.getTimestamp("last_seen_at").toInstant(), rs.getBoolean("resolved")));
        return new ErrorList(items, items.stream().filter(e -> !e.resolved()).count());
    }

    public long openCount() {
        Long n = jdbc.queryForObject("select count(*) from error_logs where resolved = false", Long.class);
        return n == null ? 0 : n;
    }

    public void resolve(Long id) {
        if (jdbc.update("update error_logs set resolved = true where id = ?", id) == 0) {
            throw ApiException.notFound("오류 기록을 찾을 수 없어요");
        }
    }

    public void resolveAll() {
        jdbc.update("update error_logs set resolved = true where resolved = false");
    }

    private void trim() {
        Instant now = clock.instant();
        jdbc.update("delete from error_logs where resolved = true and last_seen_at < ?",
                Timestamp.from(now.minus(KEEP_RESOLVED)));
        Long rows = jdbc.queryForObject("select count(*) from error_logs", Long.class);
        if (rows != null && rows > MAX_ROWS) {
            List<Long> oldest = jdbc.queryForList(
                    "select id from error_logs order by resolved desc, last_seen_at asc limit ?", Long.class,
                    rows - MAX_ROWS);
            oldest.forEach(id -> jdbc.update("delete from error_logs where id = ?", id));
        }
    }

    /** 우리 코드(com.anam3)에서 가장 먼저 나오는 줄 (없으면 맨 위) */
    private static StackTraceElement firstOwnFrame(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        for (StackTraceElement el : root.getStackTrace()) {
            if (el.getClassName().startsWith("com.anam3.")) {
                return el;
            }
        }
        return root.getStackTrace().length > 0 ? root.getStackTrace()[0] : null;
    }

    private static String stack(Throwable e) {
        StringBuilder out = new StringBuilder();
        Throwable t = e;
        int depth = 0;
        while (t != null && depth < 3) {
            out.append(depth == 0 ? "" : "Caused by: ").append(t).append('\n');
            int lines = 0;
            for (StackTraceElement el : t.getStackTrace()) {
                if (lines++ >= 12) {
                    break;
                }
                out.append("  at ").append(el).append('\n');
            }
            t = t.getCause() == t ? null : t.getCause();
            depth++;
        }
        return out.toString();
    }

    /** 숫자(번호·시각)가 달라도 같은 오류로 모은다 */
    private static String normalize(String s) {
        return s == null ? "" : NUMBERS.matcher(s.strip().toLowerCase(Locale.ROOT)).replaceAll("#");
    }

    /** 이메일·토큰이 섞여 들어와도 지운다 */
    static String scrub(String s) {
        if (s == null) {
            return null;
        }
        return EMAIL.matcher(TOKEN.matcher(s).replaceAll("[토큰]")).replaceAll("[이메일]");
    }

    private static String stripQuery(String path) {
        if (path == null) {
            return null;
        }
        int q = path.indexOf('?');
        int h = path.indexOf('#');
        int cut = q < 0 ? h : h < 0 ? q : Math.min(q, h);
        return cut < 0 ? path : path.substring(0, cut);
    }

    private static String shorten(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
