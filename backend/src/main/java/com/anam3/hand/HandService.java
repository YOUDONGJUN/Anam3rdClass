package com.anam3.hand;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.common.RateLimiter;
import com.anam3.common.RateLimits;
import com.anam3.meetup.Meetup;
import com.anam3.push.PushMessage;
import com.anam3.push.PushService;
import com.anam3.push.PushType;

/**
 * "오늘 한잔?" 손들기. 3교시를 먼저 여는 것도 민망하니, 익명으로 손만 든다.
 * <ul>
 *   <li>누가 손들었는지는 아무에게도 보이지 않는다 (대학원장도). 우리 학교에서 몇 명이 손들었는지만 보인다</li>
 *   <li>같은 학교에서 GATHER 명이 손들면 손든 원우 모두에게 한 번 알린다 → 아무나 버튼 하나로 3교시를 연다</li>
 *   <li>손든 원우가 3교시를 열면 나머지 손든 원우에게 알린다. 3교시를 열거나 참여하면 손은 내려간다</li>
 *   <li>손은 그날 밤 새벽 3시까지 (한국 시간)</li>
 * </ul>
 * 지금은 우리 학교 안에서만 모은다 (연합은 나중에 같은 표에 넣을 수 있게 학교를 함께 적어 둔다).
 */
@Service
@Transactional
public class HandService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 이만큼 손들면 다 같이 알린다 */
    public static final int GATHER = 3;
    /** 손은 이 시각(새벽)까지. 그 전에 들면 그날 새벽까지, 지나서 들면 다음 날 새벽까지 */
    static final LocalTime ENDS_AT = LocalTime.of(3, 0);

    public record HandStatus(boolean raised, int count, int gather, Instant expiresAt) {
    }

    private final JdbcTemplate jdbc;
    private final PushService push;
    private final Clock clock;
    private final RateLimiter toggles;

    public HandService(JdbcTemplate jdbc, PushService push, Clock clock, RateLimits limits) {
        this.jdbc = jdbc;
        this.push = push;
        this.clock = clock;
        // 손을 들었다 내렸다 도배하지 못하게 (10분에 10번)
        this.toggles = limits.create(10, Duration.ofMinutes(10));
    }

    @Transactional(readOnly = true)
    public HandStatus status(LoginMember viewer) {
        Instant now = clock.instant();
        List<Timestamp> mine = jdbc.queryForList(
                "select expires_at from raised_hands where member_id = ? and expires_at > ?", Timestamp.class,
                viewer.id(), Timestamp.from(now));
        return new HandStatus(!mine.isEmpty(), count(viewer.schoolId(), now), GATHER,
                mine.isEmpty() ? null : mine.getFirst().toInstant());
    }

    /** 손들기. 이번에 GATHER 명이 됐으면 손든 원우 모두에게 알린다 (학교마다 하루 한 번) */
    public HandStatus raise(LoginMember viewer) {
        Instant now = clock.instant();
        if (!toggles.tryAcquire(viewer.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "잠시 후 다시 눌러 주세요");
        }
        Instant expires = expiresAfter(now);
        jdbc.update("delete from raised_hands where member_id = ?", viewer.id());
        jdbc.update("insert into raised_hands (member_id, school_id, raised_at, expires_at) values (?, ?, ?, ?)",
                viewer.id(), viewer.schoolId(), Timestamp.from(now), Timestamp.from(expires));
        int count = count(viewer.schoolId(), now);
        if (count >= GATHER) {
            List<Long> raisers = raisers(viewer.schoolId(), now);
            if (firstRoundToday(viewer.schoolId(), now)) {
                push.send(raisers, new PushMessage(PushType.HAND, "오늘 한잔? " + count + "명 모였어요",
                        "손든 원우가 " + count + "명이에요. 먼저 여는 원우가 3교시를 열어 주세요", "/?hand=1", "hand-gathered"));
            } else {
                // 이미 다 같이 알렸다 → 새로 손든 나에게만
                push.send(List.of(viewer.id()), new PushMessage(PushType.HAND, "오늘 한잔? " + count + "명 모였어요",
                        "손든 원우가 " + count + "명이에요. 3교시를 열거나 열린 3교시를 둘러보세요", "/?hand=1", "hand-gathered"));
            }
        }
        return status(viewer);
    }

    public HandStatus lower(LoginMember viewer) {
        jdbc.update("delete from raised_hands where member_id = ?", viewer.id());
        return status(viewer);
    }

    /** 3교시를 열거나 참여함: 손을 내린다 (MeetupService) */
    public void lowerFor(Long memberId) {
        jdbc.update("delete from raised_hands where member_id = ?", memberId);
    }

    /**
     * 손든 원우가 3교시를 엶: 그 학교에서 아직 손든 다른 원우에게 알리고 연 사람의 손은 내린다.
     * 이 3교시를 볼 수 있는 원우에게만 (우리 기수만 3교시면 그 기수)
     */
    public void openedFromHand(Meetup meetup, Long hostId) {
        Instant now = clock.instant();
        lowerFor(hostId);
        String sql = """
                select h.member_id from raised_hands h join members m on m.id = h.member_id
                where h.school_id = ? and h.expires_at > ? and h.member_id <> ? and m.status = 'ACTIVE'
                """;
        // 우리 기수만 3교시는 같은 대학원(학과의 대학원, 없으면 학교의 대학원) 같은 기수에게만
        String sameGraduateSchool = """
                 and coalesce((select d.graduate_school from departments d where d.id = m.department_id),
                              (select s.graduate_school from schools s where s.id = m.school_id)) = ?
                """;
        List<Long> others;
        if (meetup.getOnlyCohort() == null) {
            others = jdbc.queryForList(sql, Long.class, meetup.getSchool().getId(), Timestamp.from(now), hostId);
        } else if (meetup.getOnlyGraduateSchool() == null) {
            others = jdbc.queryForList(sql + " and m.cohort = ?", Long.class, meetup.getSchool().getId(),
                    Timestamp.from(now), hostId, meetup.getOnlyCohort());
        } else {
            others = jdbc.queryForList(sql + " and m.cohort = ?" + sameGraduateSchool, Long.class,
                    meetup.getSchool().getId(), Timestamp.from(now), hostId, meetup.getOnlyCohort(),
                    meetup.getOnlyGraduateSchool());
        }
        if (others.isEmpty()) {
            return;
        }
        push.send(others, new PushMessage(PushType.HAND, "손든 원우가 3교시를 열었어요",
                meetup.getTitle() + " · " + meetup.getPlace(), "/meetups/" + meetup.getId(), "hand-opened"));
    }

    /** 지난 손을 지운다 (하루 한 번) */
    public int purge() {
        Instant now = clock.instant();
        jdbc.update("delete from hand_rounds where round_day < ?", roundDay(now).minusDays(7));
        return jdbc.update("delete from raised_hands where expires_at <= ?", Timestamp.from(now));
    }

    private int count(Long schoolId, Instant now) {
        Integer n = jdbc.queryForObject("""
                select count(*) from raised_hands h join members m on m.id = h.member_id
                where h.school_id = ? and h.expires_at > ? and m.status = 'ACTIVE'
                """, Integer.class, schoolId, Timestamp.from(now));
        return n == null ? 0 : n;
    }

    private List<Long> raisers(Long schoolId, Instant now) {
        return jdbc.queryForList("select member_id from raised_hands where school_id = ? and expires_at > ?",
                Long.class, schoolId, Timestamp.from(now));
    }

    /** 이 학교의 오늘 첫 "다 모였어요"인지 (그렇다면 표시해 둔다) */
    private boolean firstRoundToday(Long schoolId, Instant now) {
        try {
            jdbc.update("insert into hand_rounds (school_id, round_day, notified_at) values (?, ?, ?)", schoolId,
                    roundDay(now), Timestamp.from(now));
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }

    /** 손든 날 (새벽 3시 전이면 전날 밤에 이어서) */
    static LocalDate roundDay(Instant now) {
        ZonedDateTime t = now.atZone(SEOUL);
        return t.toLocalTime().isBefore(ENDS_AT) ? t.toLocalDate().minusDays(1) : t.toLocalDate();
    }

    static Instant expiresAfter(Instant now) {
        return roundDay(now).plusDays(1).atTime(ENDS_AT).atZone(SEOUL).toInstant();
    }
}
