package com.anam3.push;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/**
 * 원하는 3교시만 알림: 새 3교시 알림(우리 학교 · 연합)을 요일 · 시간대 · 지역으로 거른다.
 * 비어 있는 칸은 모두 받는다. 지역을 모르는 3교시(장소를 검색해서 고르지 않음)는 지역을 골랐어도 받는다 — 놓치지 않게.
 * 새벽(0~6시)에 모이는 3교시는 전날 밤으로 친다 (금요일 밤을 고르면 토요일 새벽 1시 3교시도 온다)
 */
@Entity
@Table(name = "meetup_alert_filters")
public class MeetupAlertFilter implements Persistable<Long> {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String REGION_SEPARATOR = "\n";

    @Id
    @Column(name = "member_id")
    private Long memberId;

    @Column(length = 80)
    private String days;

    @Column(length = 30)
    private String times;

    @Column(length = 500)
    private String regions;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** 회원 번호가 곧 키라서, 처음 저장할 때 merge 가 아니라 persist 하게 */
    @Transient
    private boolean fresh;

    protected MeetupAlertFilter() {
    }

    public MeetupAlertFilter(Long memberId) {
        this.memberId = memberId;
        this.fresh = true;
    }

    @Override
    public Long getId() {
        return memberId;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    @PostPersist
    @PostLoad
    void stored() {
        fresh = false;
    }

    public void change(Collection<DayOfWeek> days, Collection<TimeBand> times, List<String> regions, Instant now) {
        this.days = days.isEmpty() ? null : EnumSet.copyOf(days).stream().map(Enum::name).collect(Collectors.joining(","));
        this.times = times.isEmpty() ? null
                : EnumSet.copyOf(times).stream().map(Enum::name).collect(Collectors.joining(","));
        this.regions = regions.isEmpty() ? null : String.join(REGION_SEPARATOR, regions);
        this.updatedAt = now;
    }

    public Long getMemberId() {
        return memberId;
    }

    public Set<DayOfWeek> getDays() {
        return days == null ? EnumSet.noneOf(DayOfWeek.class)
                : Arrays.stream(days.split(",")).map(DayOfWeek::valueOf)
                        .collect(Collectors.toCollection(() -> EnumSet.noneOf(DayOfWeek.class)));
    }

    public Set<TimeBand> getTimes() {
        return times == null ? EnumSet.noneOf(TimeBand.class)
                : Arrays.stream(times.split(",")).map(TimeBand::valueOf)
                        .collect(Collectors.toCollection(() -> EnumSet.noneOf(TimeBand.class)));
    }

    public List<String> getRegions() {
        return regions == null ? List.of() : List.of(regions.split(REGION_SEPARATOR));
    }

    /** 이 시각 · 지역에 모이는 3교시를 알려 줄까 */
    public boolean accepts(Instant meetAt, String region) {
        ZonedDateTime at = meetAt.atZone(SEOUL);
        LocalDate day = at.getHour() < 6 ? at.toLocalDate().minusDays(1) : at.toLocalDate();
        Set<DayOfWeek> d = getDays();
        Set<TimeBand> t = getTimes();
        List<String> r = getRegions();
        return (d.isEmpty() || d.contains(day.getDayOfWeek()))
                && (t.isEmpty() || t.contains(TimeBand.of(at.getHour())))
                && (r.isEmpty() || region == null || r.contains(region));
    }
}
