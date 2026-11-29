package com.anam3.ops;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영 지표 (대학원장): 최근 8주, 한 주(월~일, 한국 시간)마다 몇 개 열리고 · 모이고 · 무산됐는지,
 * 참여 · 톡 · 새 가입 · 활동한 원우 수. 학교별로는 최근 4주를 합쳐서.
 * 개인을 알아볼 수 있는 값은 내지 않는다 (모두 수).
 */
@Service
@Transactional(readOnly = true)
public class MetricsService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final int WEEKS = 8;
    static final int SCHOOL_WEEKS = 4;

    /** 한 주. weekStart: 그 주 월요일 (한국 날짜) */
    public record Week(LocalDate weekStart, int opened, int gathered, int failed, int joins, int chats,
            int signups, int activeMembers) {
    }

    public record SchoolRow(Long schoolId, String name, int members, int opened, int gathered, int activeMembers) {
    }

    /** gatherRate: 최근 4주 성사율 (모였음 ÷ (모였음 + 무산)), 끝난 3교시가 없으면 null */
    public record Metrics(List<Week> weeks, List<SchoolRow> schools, Double gatherRate, int totalMembers) {
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public MetricsService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public Metrics metrics() {
        Instant now = clock.instant();
        LocalDate thisMonday = now.atZone(SEOUL).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Week> weeks = new ArrayList<>();
        for (int i = WEEKS - 1; i >= 0; i--) {
            LocalDate monday = thisMonday.minusWeeks(i);
            Timestamp from = ts(monday);
            Timestamp to = ts(monday.plusWeeks(1));
            Timestamp end = to.toInstant().isAfter(now) ? Timestamp.from(now) : to;
            weeks.add(new Week(monday,
                    count("select count(*) from meetups where created_at >= ? and created_at < ?", from, to),
                    count("""
                            select count(*) from meetups where canceled = false and meet_at >= ? and meet_at < ?
                              and participant_count >= coalesce(min_people, 2)
                            """, from, end),
                    count("""
                            select count(*) from meetups where canceled = false and deadline_at >= ? and deadline_at < ?
                              and min_people is not null and participant_count < min_people
                            """, from, end),
                    count("select count(*) from participations p join meetups m on m.id = p.meetup_id "
                            + "where p.created_at >= ? and p.created_at < ? and p.member_id <> m.host_id", from, to),
                    count("select count(*) from chat_messages where kind = 'TEXT' and created_at >= ? and created_at < ?",
                            from, to),
                    count("select count(*) from members where created_at >= ? and created_at < ?", from, to),
                    active(from, to, null)));
        }

        Timestamp since = ts(thisMonday.minusWeeks(SCHOOL_WEEKS - 1));
        Timestamp until = Timestamp.from(now);
        List<SchoolRow> schools = jdbc.query("select id, short_name from schools order by id", (rs, n) -> {
            long id = rs.getLong("id");
            return new SchoolRow(id, rs.getString("short_name"),
                    count("select count(*) from members where school_id = ? and status = 'ACTIVE'", id),
                    count("select count(*) from meetups where school_id = ? and created_at >= ? and created_at < ?", id,
                            since, until),
                    count("""
                            select count(*) from meetups where school_id = ? and canceled = false
                              and meet_at >= ? and meet_at < ? and participant_count >= coalesce(min_people, 2)
                            """, id, since, until),
                    active(since, until, id));
        });

        int gathered = 0;
        int failed = 0;
        for (Week w : weeks.subList(WEEKS - SCHOOL_WEEKS, WEEKS)) {
            gathered += w.gathered();
            failed += w.failed();
        }
        Double rate = gathered + failed == 0 ? null : (double) gathered / (gathered + failed);
        return new Metrics(weeks, schools, rate, count("select count(*) from members where status = 'ACTIVE'"));
    }

    /** 그 기간에 3교시를 열거나 · 참여하거나 · 톡을 보낸 원우 수 (schoolId 가 있으면 그 학교만) */
    private int active(Timestamp from, Timestamp to, Long schoolId) {
        String sql = """
                select count(distinct x.member_id) from (
                    select host_id as member_id from meetups where created_at >= ? and created_at < ?
                    union select member_id from participations where created_at >= ? and created_at < ?
                    union select member_id from chat_messages where kind = 'TEXT' and created_at >= ? and created_at < ?
                ) x
                """;
        if (schoolId == null) {
            return count(sql, from, to, from, to, from, to);
        }
        return count(sql.replace(") x", ") x join members mm on mm.id = x.member_id where mm.school_id = ?"), from, to,
                from, to, from, to, schoolId);
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private static Timestamp ts(LocalDate day) {
        return Timestamp.from(day.atStartOfDay(SEOUL).toInstant());
    }
}
