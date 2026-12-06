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

    public record SeriesInfo(boolean active, Instant nextAt, boolean canStop) {
    }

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
        List<Map<String, Object>> rows = jdbc.queryForList("select active, next_at from meetup_series where id = ?",
                m.getSeriesId());
        if (rows.isEmpty()) {
            return null;
        }
        boolean active = Boolean.TRUE.equals(rows.getFirst().get("active"));
        Instant next = instant(rows.getFirst().get("next_at"));
        boolean manages = m.isHostedBy(viewer.id()) || viewer.isOwner();
        return new SeriesInfo(active, active ? next : null, active && manages);
    }

    /** 정기 그만 열기: 연 사람 · 대학원장 (이미 열린 회차는 그대로) */
    public SeriesInfo stop(LoginMember viewer, Long meetupId) {
        Meetup m = meetups.findById(meetupId).orElseThrow(() -> ApiException.notFound("3교시를 찾을 수 없어요"));
        if (m.getSeriesId() == null) {
            throw ApiException.badRequest("NOT_SERIES", "매주 여는 3교시가 아니에요");
        }
        if (!m.isHostedBy(viewer.id()) && !viewer.isOwner()) {
            throw ApiException.forbidden("연 사람만 멈출 수 있어요");
        }
        jdbc.update("update meetup_series set active = false, stopped_at = ? where id = ? and active = true",
                Timestamp.from(clock.instant()), m.getSeriesId());
        return info(m, viewer);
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
                "select id, host_id, next_at from meetup_series where active = true and next_at <= ? order by next_at",
                Timestamp.from(now.plus(WEEK).minus(OPEN_AFTER)));
        int opened = 0;
        for (Map<String, Object> row : due) {
            long seriesId = ((Number) row.get("id")).longValue();
            Instant nextAt = instant(row.get("next_at"));
            try {
                if (openNext(seriesId, ((Number) row.get("host_id")).longValue(), nextAt, now)) {
                    opened++;
                }
            } catch (RuntimeException e) {
                log.warn("정기 3교시 {} 다음 회차를 열지 못했습니다", seriesId, e);
                advance(seriesId, nextAt, now);
            }
        }
        return opened;
    }

    private boolean openNext(long seriesId, long hostId, Instant nextAt, Instant now) {
        Member host = members.findWithSchool(hostId).orElse(null);
        if (host == null || host.getStatus() != MemberStatus.ACTIVE || host.isSuspendedAt(now)) {
            stopAllOf(hostId);
            return false;
        }
        List<Meetup> latest = meetups.findLatestInSeries(seriesId, PageRequest.of(0, 1));
        if (latest.isEmpty()) {
            jdbc.update("update meetup_series set active = false, stopped_at = ? where id = ?", Timestamp.from(now),
                    seriesId);
            return false;
        }
        Meetup template = latest.getFirst();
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
                "이번 주 정기 3교시를 열었어요 · 내용을 바꾸려면 고쳐 주세요", "/meetups/" + next.getId(), "series-" + seriesId));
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
