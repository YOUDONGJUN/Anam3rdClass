package com.anam3.ops;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.anam3.common.ApiException;
import com.anam3.storage.BackupKeys;
import com.anam3.storage.PhotoStorage;

/**
 * DB 백업: 모든 표를 CSV 로(첫 줄은 열 이름) 떠서 zip 하나로 묶어 사진 저장소(R2)의 backups/db/ 에 올린다.
 * 비밀 값을 따로 넣지 않아도 서버가 가진 DB 연결 · 저장소 키로 한다. 14일이 지난 백업은 지운다.
 * <p>
 * CSV 는 PostgreSQL COPY 와 같은 규칙이다: 빈 칸은 NULL, 빈 글자는 "" (복구는 docs/deployment.md).
 * 메모리 512MB 서버라 한 줄씩 임시 파일에 쓴다.
 */
@Service
public class DbBackupService {

    private static final Logger log = LoggerFactory.getLogger(DbBackupService.class);
    /** 이만큼 지난 백업은 지운다 */
    static final Duration KEEP = Duration.ofDays(14);
    /** "지금 백업"은 10분에 한 번 */
    static final Duration MANUAL_GAP = Duration.ofMinutes(10);
    private static final Pattern TABLE = Pattern.compile("[a-z_][a-z0-9_]*");

    public record BackupView(Long id, String key, Instant createdAt, long sizeBytes, int tableCount, long rowCount,
            String downloadUrl) {
    }

    /** durable: 다시 배포해도 남는 저장소(R2)인지 — 아니면 화면이 경고한다 */
    public record BackupList(List<BackupView> items, boolean durable, Instant lastAt) {
    }

    private final JdbcTemplate jdbc;
    private final PhotoStorage storage;
    private final Clock clock;

    public DbBackupService(JdbcTemplate jdbc, PhotoStorage storage, Clock clock) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.clock = clock;
    }

    /** 대학원장의 "지금 백업" — 방금 떴으면 막는다 */
    public BackupList backupNow() {
        Instant last = lastAt();
        if (last != null && clock.instant().isBefore(last.plus(MANUAL_GAP))) {
            throw ApiException.badRequest("TOO_SOON", "방금 백업했어요. 10분 뒤에 다시 할 수 있어요");
        }
        backup();
        return list();
    }

    /** 백업 하나를 떠서 올리고, 오래된 백업을 지운다. 올린 key */
    public synchronized String backup() {
        Instant now = clock.instant();
        String key = BackupKeys.create(now);
        Path tmp = null;
        try {
            tmp = Files.createTempFile("anam3-backup-", ".zip");
            AtomicLong rows = new AtomicLong();
            List<String> tables = tables();
            try (OutputStream file = Files.newOutputStream(tmp); ZipOutputStream zip = new ZipOutputStream(file)) {
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8));
                StringBuilder meta = new StringBuilder();
                meta.append("안암3교시 DB 백업\ncreated_at=").append(now).append('\n')
                        .append("flyway_version=").append(flywayVersion()).append('\n');
                for (String table : tables) {
                    zip.putNextEntry(new ZipEntry(table + ".csv"));
                    long n = writeTable(table, out);
                    out.flush();
                    zip.closeEntry();
                    rows.addAndGet(n);
                    meta.append(table).append('=').append(n).append('\n');
                }
                zip.putNextEntry(new ZipEntry("_backup.txt"));
                out.write(meta.toString());
                out.flush();
                zip.closeEntry();
            }
            long size = Files.size(tmp);
            storage.put(key, tmp, "application/zip");
            jdbc.update("""
                    insert into db_backups (storage_key, created_at, size_bytes, table_count, row_count)
                    values (?, ?, ?, ?, ?)
                    """, key, Timestamp.from(now), size, tables.size(), rows.get());
            log.info("DB 백업을 올렸습니다: {} ({}개 표, {}줄, {}바이트)", key, tables.size(), rows.get(), size);
            purgeOld(now);
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException("DB 백업을 만들지 못했어요", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 임시 파일은 서버가 다시 시작하면 사라진다
                }
            }
        }
    }

    public BackupList list() {
        List<BackupView> items = jdbc.query("""
                select id, storage_key, created_at, size_bytes, table_count, row_count from db_backups
                order by created_at desc, id desc
                """, (rs, i) -> {
            String key = rs.getString("storage_key");
            return new BackupView(rs.getLong("id"), key, rs.getTimestamp("created_at").toInstant(),
                    rs.getLong("size_bytes"), rs.getInt("table_count"), rs.getLong("row_count"), storage.viewUrl(key));
        });
        return new BackupList(items, storage.durable(), items.isEmpty() ? null : items.getFirst().createdAt());
    }

    Instant lastAt() {
        List<Timestamp> last = jdbc.queryForList("select max(created_at) from db_backups", Timestamp.class);
        return last.isEmpty() || last.getFirst() == null ? null : last.getFirst().toInstant();
    }

    private void purgeOld(Instant now) {
        List<String> old = jdbc.queryForList("select storage_key from db_backups where created_at < ?", String.class,
                Timestamp.from(now.minus(KEEP)));
        for (String key : old) {
            try {
                storage.delete(key);
                jdbc.update("delete from db_backups where storage_key = ?", key);
            } catch (RuntimeException e) {
                log.warn("지난 백업 {} 을 지우지 못했습니다: {}", key, e.getMessage());
            }
        }
    }

    /** 이 DB 의 표 (PostgreSQL · H2 모두 information_schema) */
    private List<String> tables() {
        List<String> found = jdbc.queryForList("""
                select table_name from information_schema.tables
                where lower(table_schema) = 'public' and table_type in ('BASE TABLE', 'TABLE')
                order by table_name
                """, String.class);
        List<String> out = new ArrayList<>();
        for (String t : found) {
            String name = t.toLowerCase(Locale.ROOT);
            if (TABLE.matcher(name).matches()) {
                out.add(name);
            }
        }
        return out;
    }

    private String flywayVersion() {
        try {
            List<String> v = jdbc.queryForList(
                    "select version from flyway_schema_history where success = true order by installed_rank desc",
                    String.class);
            return v.isEmpty() ? "?" : v.getFirst();
        } catch (RuntimeException e) {
            return "?";
        }
    }

    /** 표 하나를 CSV 로 (첫 줄은 열 이름). 줄 수 */
    private long writeTable(String table, BufferedWriter out) {
        AtomicLong n = new AtomicLong();
        jdbc.query(con -> {
            var ps = con.prepareStatement("select * from " + table);
            ps.setFetchSize(500);
            return ps;
        }, rs -> {
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();
            try {
                if (n.get() == 0) {
                    for (int i = 1; i <= cols; i++) {
                        if (i > 1) {
                            out.write(',');
                        }
                        out.write(meta.getColumnLabel(i).toLowerCase(Locale.ROOT));
                    }
                    out.write('\n');
                }
                for (int i = 1; i <= cols; i++) {
                    if (i > 1) {
                        out.write(',');
                    }
                    out.write(csv(rs.getString(i)));
                }
                out.write('\n');
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            n.incrementAndGet();
        });
        if (n.get() == 0) {
            // 빈 표도 열 이름은 남긴다
            List<String> columns = jdbc.queryForList("""
                    select column_name from information_schema.columns
                    where lower(table_schema) = 'public' and lower(table_name) = ? order by ordinal_position
                    """, String.class, table);
            try {
                out.write(String.join(",", columns.stream().map(c -> c.toLowerCase(Locale.ROOT)).toList()));
                out.write('\n');
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return n.get();
    }

    /** NULL 은 빈 칸, 나머지는 따옴표로 (안의 따옴표는 두 번) */
    static String csv(String value) {
        if (value == null) {
            return "";
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
