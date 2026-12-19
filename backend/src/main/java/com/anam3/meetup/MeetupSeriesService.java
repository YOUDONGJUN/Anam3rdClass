package com.anam3.meetup;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.member.Member;
import com.anam3.member.MemberRepository;
import com.anam3.member.MemberStatus;
import com.anam3.push.PushMessage;
import com.anam3.push.PushNotifier;
import com.anam3.push.PushService;
import com.anam3.push.PushType;

/**
 * 정기 3교시: 매주 같은 요일·시간에 저절로 다시 연다.
 * <ul>
 *   <li>지난 회차가 모이고 OPEN_AFTER 뒤 다음 주 회차를 연다 (ReminderJob 이 1분마다 부른다)</li>
 *   <li>내용(제목·장소·인원·옵션)은 가장 최근 회차를 그대로 — 고치면 다음 주에도 이어진다. 모집 마감도 모임 시간과 같은 간격</li>
 *   <li>그 시간에 연 사람의 다른 3교시가 겹치거나, 열어 둔 3교시가 너무 많으면 그 주는 건너뛰고 연 사람에게 알린다</li>
 *   <li>연 사람이 탈퇴·정지되면 멈춘다. 연 사람·대학원장이 언제든 멈출 수 있다 (이미 열린 회차는 그대로)</li>
 *   <li>두 회차 연속 모이지 않았으면(무산 · 취소 · 혼자) 멈추고 연 사람에게 알린다 — 아무도 안 오는 3교시가 매주 학교 전체에
 *       알림을 보내지 않게. 연 사람이 다시 켤 수 있다</li>
 *   <li>정기를 연 원우가 계속 연 사람이다: 한 회차를 다른 원우에게 넘겨도 다음 회차는 정기를 연 원우로 열린다
 *       (넘겨받은 원우에게 매주 여는 일까지 맡기지 않는다). 멈추기·다시 켜기도 정기를 연 원우 · 대학원장이 한다</li>
 * </ul>
 */
@Service
@Transactional
public class MeetupSeriesService {

    private static final Logger log = LoggerFactory.getLogger(MeetupSeriesService.class);
    static final Duration WEEK = Duration.ofDays(7);
    /** 지난 회차 모임 시간에서 이만큼 지나면 다음 회차를 연다 */
    static final Duration OPEN_AFTER = Duration.ofHours(3);
    /** 다음 회차는 지금부터 적어도 이만큼 뒤 (서버가 오래 잠들었으면 그다음 주로) */
    private static final Duration MIN_LEAD = Duration.ofHours(2);

    /** 정기 정보: 켜져 있는지 · 다음 회차 · 멈출 수 있는지 · (멈췄으면) 다시 켤 수 있는지 */
    public record SeriesInfo(boolean active, Instant nextAt, boolean canStop, boolean canResume) {
    }

    /** 이 회차 수만큼 연속으로 모이지 않으면 멈춘다 */
    static final int IDLE_ROUNDS = 2;

    private final JdbcTemplate jdbc;
    private final MeetupRepository meetups;
    private final ParticipationRepository participations;
    private final MemberRepository members;
    private final PushNotifier notifier;
    private final PushService push;
    private final Clock clock;
    private final boolean overlapCheck;

    public MeetupSeriesService(JdbcTemplate jdbc, MeetupRepository meetups, ParticipationRepository participations,
            MemberRepository members, PushNotifier notifier, PushService push, Clock clock,
            @Value("${app.meetup.overlap-check:true}") boolean overlapCheck) {
        this.jdbc = jdbc;
        this.meetups = meetups;
        this.participations = participations;
        this.members = members;
        this.notifier = notifier;
        this.push = push;
        this.clock = clock;
        this.overlapCheck = overlapCheck;
    }

    /** 새 3교시를 정기로 연다 (MeetupService.create) */
    public void start(Meetup first) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            var ps = con.prepareStatement(
                    "insert into meetup_series (host_id, next_at, active, created_at) values (?, ?, true, ?)",
                    new String[] { "id" });
            ps.setLong(1, first.getHost().getId());
            ps.setTimestamp(2, Timestamp.from(first.getMeetAt().plus(WEEK)));
            ps.setTimestamp(3, Timestamp.from(clock.instant()));
            return ps;
        }, key);
        first.joinSeries(key.getKey().longValue());
    }

    /** 이 3교시의 정기 정보 (정기가 아니면 null) */
    @Transactional(readOnly = true)
    public SeriesInfo info(Meetup m, LoginMember viewer) {
        if (m.getSeriesId() == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select active, next_at, host_id from meetup_series where id = ?", m.getSeriesId());
        if (rows.isEmpty()) {
            return null;
        }
        boolean active = Boolean.TRUE.equals(rows.getFirst().get("active"));
        Instant next = instant(rows.getFirst().get("next_at"));
        boolean manages = viewer.isOwner() || viewer.id().equals(((Number) rows.getFirst().get("host_id")).longValue());
        return new SeriesInfo(active, active ? next : null, active && manages, !active && manages);
    }

    /** 정기 그만 열기: 정기를 연 원우 · 대학원장 (이미 열린 회차는 그대로) */
    public SeriesInfo stop(LoginMember viewer, Long meetupId) {
        Meetup m = managed(viewer, meetupId, "연 사람만 멈출 수 있어요");
        jdbc.update("update meetup_series set active = false, stopped_at = ? where id = ? and active = true",
                Timestamp.from(clock.instant()), m.getSeriesId());
        return info(m, viewer);
    }

    /**
     * 정기 다시 켜기: 정기를 연 원우 · 대학원장. 다음 회차는 가장 최근 회차의 요일·시간으로, 지금부터 MIN_LEAD 뒤인 주부터.
     * 정기를 연 원우가 탈퇴·정지 중이면 켤 수 없다
     */
    public SeriesInfo resume(LoginMember viewer, Long meetupId) {
        Meetup m = managed(viewer, meetupId, "연 사람만 다시 켤 수 있어요");
        Instant now = clock.instant();
        long hostId = jdbc.queryForObject("select host_id from meetup_series where id = ?", Long.class,
                m.getSeriesId());
        Member host = members.findById(hostId).orElse(null);
        if (host == null || host.getStatus() != MemberStatus.ACTIVE || host.isSuspendedAt(now)) {
            throw ApiException.badRequest("HOST_UNAVAILABLE", "지금은 이 정기 3교시를 다시 켤 수 없어요");
        }
        List<Meetup> latest = meetups.findLatestInSeries(m.getSeriesId(), PageRequest.of(0, 1));
        Instant next = (latest.isEmpty() ? m : latest.getFirst()).getMeetAt().plus(WEEK);
        while (next.isBefore(now.plus(MIN_LEAD))) {
            next = next.plus(WEEK);
        }
        jdbc.update("update meetup_series set active = true, stopped_at = null, next_at = ?, resumed_at = ? where id = ?",
                Timestamp.from(next), Timestamp.from(now), m.getSeriesId());
        return info(m, viewer);
    }

    /** 정기 3교시의 회차를, 정기를 연 원우나 대학원장이 다룰 때 */
    private Meetup managed(LoginMember viewer, Long meetupId, String forbidden) {
        Meetup m = meetups.findById(meetupId).orElseThrow(() -> ApiException.notFound("3교시를 찾을 수 없어요"));
        if (m.getSeriesId() == null) {
            throw ApiException.badRequest("NOT_SERIES", "매주 여는 3교시가 아니에요");
        }
        Long hostId = jdbc.queryForObject("select host_id from meetup_series where id = ?", Long.class,
                m.getSeriesId());
        if (!viewer.isOwner() && !viewer.id().equals(hostId)) {
            throw ApiException.forbidden(forbidden);
        }
        return m;
    }

    /** 연 사람이 탈퇴·정지됨: 그 사람의 정기 3교시를 모두 멈춘다 */
    public void stopAllOf(Long hostId) {
        jdbc.update("update meetup_series set active = false, stopped_at = ? where host_id = ? and active = true",
                Timestamp.from(clock.instant()), hostId);
    }

    /** 때가 된 정기 3교시의 다음 회차를 연다. 연 회차 수 */
    public int rollOver() {
        Instant now = clock.instant();
        List<Map<String, Object>> due = jdbc.queryForList(
                "select id, host_id, next_at, resumed_at from meetup_series where active = true and next_at <= ? "
                        + "order by next_at",
                Timestamp.from(now.plus(WEEK).minus(OPEN_AFTER)));
        int opened = 0;
        for (Map<String, Object> row : due) {
            long seriesId = ((Number) row.get("id")).longValue();
            Instant nextAt = instant(row.get("next_at"));
            try {
                Instant resumedAt = row.get("resumed_at") == null ? null : instant(row.get("resumed_at"));
                if (openNext(seriesId, ((Number) row.get("host_id")).longValue(), nextAt, resumedAt, now)) {
                    opened++;
                }
            } catch (RuntimeException e) {
                log.warn("정기 3교시 {} 다음 회차를 열지 못했습니다", seriesId, e);
                advance(seriesId, nextAt, now);
            }
        }
        return opened;
    }

    /** 알림 작업이 다음에 DB 를 볼 때: now 뒤로 처음 다음 회차를 열 때 (모임 시간 3시간 뒤). 정기 3교시가 없으면 null */
    @Transactional(readOnly = true)
    public Instant nextRollOverAt(Instant now) {
        Duration lead = WEEK.minus(OPEN_AFTER);
        Object first = jdbc.queryForObject("select min(next_at) from meetup_series where active = true and next_at > ?",
                Object.class, Timestamp.from(now.plus(lead)));
        return first == null ? null : instant(first).minus(lead);
    }

    /** resumedAt: 다시 켠 때 (그 전 회차는 '연속으로 모이지 않음'에 세지 않는다). 켠 적 없으면 null */
    private boolean openNext(long seriesId, long hostId, Instant nextAt, Instant resumedAt, Instant now) {
        Member host = members.findWithSchool(hostId).orElse(null);
        if (host == null || host.getStatus() != MemberStatus.ACTIVE || host.isSuspendedAt(now)) {
            stopAllOf(hostId);
            return false;
        }
        List<Meetup> latest = meetups.findLatestInSeries(seriesId, PageRequest.of(0, IDLE_ROUNDS));
        if (latest.isEmpty()) {
            jdbc.update("update meetup_series set active = false, stopped_at = ? where id = ?", Timestamp.from(now),
                    seriesId);
            return false;
        }
        Meetup template = latest.getFirst();
        // 연속으로 모이지 않았다 (무산 · 취소 · 혼자): 멈추고 연 사람에게 다시 켤지 묻는다 (다시 켠 뒤의 회차만 센다)
        List<Meetup> counted = latest.stream()
                .filter(m -> resumedAt == null || m.getCreatedAt().isAfter(resumedAt)).toList();
        if (counted.size() == IDLE_ROUNDS && counted.stream().noneMatch(m -> m.isGatheredAt(now))) {
            jdbc.update("update meetup_series set active = false, stopped_at = ? where id = ?", Timestamp.from(now),
                    seriesId);
            push.send(List.of(hostId), new PushMessage(PushType.SERIES, template.getTitle(),
                    IDLE_ROUNDS + "주 연속 모이지 않아 정기 3교시를 멈췄어요 · 다시 열려면 상세에서 '다시 매주 열기'를 눌러 주세요",
                    "/meetups/" + template.getId(), "series-" + seriesId));
            return false;
        }
        // 서버가 오래 잠들었으면 아직 오지 않은 주로
        Instant meetAt = nextAt;
        while (meetAt.isBefore(now.plus(MIN_LEAD))) {
            meetAt = meetAt.plus(WEEK);
        }
        Duration recruit = Duration.between(template.getDeadlineAt(), template.getMeetAt());
        Instant deadlineAt = meetAt.minus(recruit);
        if (!deadlineAt.isAfter(now)) {
            deadlineAt = meetAt.minus(Duration.ofMinutes(30));
        }
        advanceTo(seriesId, meetAt.plus(WEEK));

        String skip = skipReason(hostId, meetAt, now);
        if (skip != null) {
            push.send(List.of(hostId), new PushMessage(PushType.SERIES, template.getTitle(),
                    "이번 주 정기 3교시는 열지 않았어요 · " + skip, "/meetups/" + template.getId(), "series-" + seriesId));
            return false;
        }
        Meetup next = meetups.save(new Meetup(host, template.audience(), template.getTitle(),
                template.getDescription(), template.getPlace(), template.getCategories(), template.getPurposes(),
                meetAt, deadlineAt, template.getMinPeople(), template.getMaxPeople(), template.getOpenChatUrl(), now));
        next.applyOptions(template.isLateJoin(), template.getFee(), template.isFeePrepaid());
        next.changeLocation(template.getLocation(), template.getRegion());
        next.changePlaceUrl(template.getPlaceUrl());
        next.joinSeries(seriesId);
        participations.save(new Participation(next, host, now));
        notifier.opened(next);
        push.send(List.of(hostId), new PushMessage(PushType.SERIES, next.getTitle(),
                "이번 주 정기 3교시를 열었어요 · 내용을 바꾸려면 수정해 주세요", "/meetups/" + next.getId(), "series-" + seriesId));
        return true;
    }

    /** 그 시간에 열 수 없는 까닭 (열 수 있으면 null) */
    private String skipReason(long hostId, Instant meetAt, Instant now) {
        if (meetups.findOpenHostedIds(hostId, now).size() >= MeetupService.MAX_OPEN_HOSTED) {
            return "모이기 전인 3교시가 너무 많아요";
        }
        if (overlapCheck && participations.findNearby(hostId, meetAt.minus(MeetupService.OVERLAP),
                meetAt.plus(MeetupService.OVERLAP), 0L).stream().anyMatch(m -> m.statusAt(now) != MeetupStatus.FAILED)) {
            return "같은 시간대에 다른 3교시가 있어요";
        }
        return null;
    }

    private void advance(long seriesId, Instant nextAt, Instant now) {
        Instant next = nextAt.plus(WEEK);
        while (next.isBefore(now)) {
            next = next.plus(WEEK);
        }
        advanceTo(seriesId, next);
    }

    private void advanceTo(long seriesId, Instant next) {
        jdbc.update("update meetup_series set next_at = ? where id = ?", Timestamp.from(next), seriesId);
    }

    /** DB 마다 시각을 다른 형식으로 준다 (PostgreSQL: Timestamp, H2: OffsetDateTime) */
    private static Instant instant(Object value) {
        return switch (value) {
            case Timestamp t -> t.toInstant();
            case java.time.OffsetDateTime o -> o.toInstant();
            case Instant i -> i;
            default -> throw new IllegalStateException("시각 형식이 아니에요: " + value);
        };
    }
}
