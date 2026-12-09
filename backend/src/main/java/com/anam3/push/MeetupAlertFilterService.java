package com.anam3.push;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.meetup.Meetup;

/** 원하는 3교시만 알림: 새 3교시 알림을 요일 · 시간대 · 지역으로 거른다 */
@Service
public class MeetupAlertFilterService {

    /** 지역은 이만큼까지 고른다 */
    static final int MAX_REGIONS = 10;
    /** 지역 한 칸 길이 (서울 성북구) */
    static final int REGION_MAX_LENGTH = 40;
    /** 지역 고르기 칸: 이 기간에 3교시가 열렸던 지역을 이만큼까지 */
    static final Duration REGION_WINDOW = Duration.ofDays(365);
    static final int REGION_OPTIONS = 20;

    private final MeetupAlertFilterRepository filters;
    private final Clock clock;

    public MeetupAlertFilterService(MeetupAlertFilterRepository filters, Clock clock) {
        this.filters = filters;
        this.clock = clock;
    }

    /** 고른 것 (빈 칸은 모두 받음) · 지역 고르기 칸 */
    public record Response(List<DayOfWeek> days, List<TimeBand> times, List<String> regions,
            List<AlertRegionCount> regionOptions) {
    }

    @Transactional(readOnly = true)
    public Response get(LoginMember viewer) {
        return response(viewer, filters.findById(viewer.id()).orElse(null));
    }

    /** 통째로 바꾼다. 모두 비우면 거르기를 지운다 (모두 받음) */
    @Transactional
    public Response change(LoginMember viewer, List<DayOfWeek> days, List<TimeBand> times, List<String> regions) {
        List<String> picked = regions.stream().map(String::strip).filter(r -> !r.isEmpty()).distinct().toList();
        if (picked.size() > MAX_REGIONS) {
            throw ApiException.badRequest("TOO_MANY_REGIONS", "지역은 " + MAX_REGIONS + "곳까지 고를 수 있어요");
        }
        if (picked.stream().anyMatch(r -> r.length() > REGION_MAX_LENGTH || r.contains("\n"))) {
            throw ApiException.badRequest("INVALID_REGION", "지역 이름이 올바르지 않아요");
        }
        if (days.isEmpty() && times.isEmpty() && picked.isEmpty()) {
            filters.deleteById(viewer.id());
            return response(viewer, null);
        }
        MeetupAlertFilter filter = filters.findById(viewer.id()).orElseGet(() -> new MeetupAlertFilter(viewer.id()));
        filter.change(days, times, picked, clock.instant());
        return response(viewer, filters.save(filter));
    }

    /** 새 3교시 알림에서 뺄 원우: 거르기에 맞지 않는 사람 (연합 3교시면 다섯 학교 모두에서) */
    public Set<Long> rejecting(Meetup meetup) {
        List<MeetupAlertFilter> all = meetup.isFederated() ? filters.findAll()
                : filters.findOfSchool(meetup.getSchool().getId());
        Set<Long> out = new HashSet<>();
        for (MeetupAlertFilter f : all) {
            if (!f.accepts(meetup.getMeetAt(), meetup.getRegion())) {
                out.add(f.getMemberId());
            }
        }
        return out;
    }

    private Response response(LoginMember viewer, MeetupAlertFilter filter) {
        Instant since = clock.instant().minus(REGION_WINDOW);
        List<AlertRegionCount> options = filters.countRegions(viewer.schoolId(), since, PageRequest.of(0, REGION_OPTIONS));
        if (filter == null) {
            return new Response(List.of(), List.of(), List.of(), options);
        }
        return new Response(List.copyOf(filter.getDays()), List.copyOf(filter.getTimes()), filter.getRegions(),
                options);
    }
}
