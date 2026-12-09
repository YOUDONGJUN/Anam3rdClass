package com.anam3.recap;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.meetup.Meetup;
import com.anam3.meetup.MeetupCategory;
import com.anam3.meetup.Participation;
import com.anam3.meetup.PlaceLinks;
import com.anam3.member.Member;
import com.anam3.place.PlaceFavorite;
import com.anam3.safety.MemberBlockRepository;

/**
 * 내 3교시 돌아보기: 지금까지 · 학기별로 실제로 함께한 3교시 (성사 · 모임 시간이 지남 · 내가 노쇼가 아님).
 * 함께한 원우 이름은 성사된 3교시에서 이미 서로 공개된 사이라 보여 준다 (차단 관계 · 탈퇴한 원우는 뺀다).
 * 학기: 1학기 3~8월, 2학기 9월~다음 해 2월 (서울 날짜). 새벽 0~6시 3교시는 전날 밤으로 친다
 */
@Service
public class RecapService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    public static final String ALL = "all";
    /** 자주 함께한 원우 · 자주 간 가게는 이만큼까지 */
    static final int TOP = 3;

    private final RecapRepository repo;
    private final MemberBlockRepository blocks;
    private final Clock clock;

    public RecapService(RecapRepository repo, MemberBlockRepository blocks, Clock clock) {
        this.repo = repo;
        this.blocks = blocks;
        this.clock = clock;
    }

    public record Period(String key, String label) {
    }

    public record Count(String name, long count) {
    }

    /**
     * meetups: 함께한 3교시 · hosted: 그중 내가 연 것 · people: 함께한 원우 수 · places: 가 본 가게 수.
     * topCategory · topWeekday: 가장 많았던 마실 것 · 요일 (없으면 null)
     */
    public record Recap(String period, List<Period> periods, int meetups, int hosted, int people,
            List<Count> topPeople, int places, List<Count> topPlaces, MeetupCategory topCategory,
            DayOfWeek topWeekday, Instant firstMetAt) {
    }

    @Transactional(readOnly = true)
    public Recap recap(LoginMember viewer, String periodKey) {
        String key = periodKey == null || periodKey.isBlank() ? ALL : periodKey.strip();
        List<Meetup> all = repo.findMet(viewer.id(), clock.instant());
        // 기록이 있는 학기 (최근 것부터)
        List<Period> periods = new ArrayList<>();
        periods.add(new Period(ALL, "지금까지"));
        all.stream().map(m -> semesterOf(m.getMeetAt())).distinct()
                .sorted(Comparator.reverseOrder())
                .forEach(k -> periods.add(new Period(k, label(k))));
        if (periods.stream().noneMatch(p -> p.key().equals(key)) && !isSemesterKey(key)) {
            throw ApiException.badRequest("INVALID_PERIOD", "볼 기간을 다시 골라 주세요");
        }
        List<Meetup> met = key.equals(ALL) ? all
                : all.stream().filter(m -> semesterOf(m.getMeetAt()).equals(key)).toList();

        int hosted = (int) met.stream().filter(m -> m.getHost().getId().equals(viewer.id())).count();

        // 함께한 원우: 함께한 횟수 많은 순, 같으면 최근에 함께한 순
        Map<Long, Instant> meetAtById = new HashMap<>();
        met.forEach(m -> meetAtById.put(m.getId(), m.getMeetAt()));
        Map<Long, Long> together = new HashMap<>();
        Map<Long, Instant> lastTogether = new HashMap<>();
        Map<Long, Member> who = new HashMap<>();
        if (!met.isEmpty()) {
            for (Participation p : repo.findCompanions(viewer.id(), meetAtById.keySet())) {
                Long id = p.getMember().getId();
                together.merge(id, 1L, Long::sum);
                Instant at = meetAtById.get(p.getMeetup().getId());
                lastTogether.merge(id, at, (a, b) -> a.isAfter(b) ? a : b);
                who.put(id, p.getMember());
            }
        }
        Set<Long> hidden = new HashSet<>(blocks.findBlockedIds(viewer.id()));
        hidden.addAll(blocks.findBlockerIds(viewer.id()));
        List<Count> topPeople = together.entrySet().stream()
                .filter(e -> !hidden.contains(e.getKey()) && !who.get(e.getKey()).isWithdrawn())
                .sorted(Comparator.comparing((Map.Entry<Long, Long> e) -> e.getValue()).reversed()
                        .thenComparing(e -> lastTogether.get(e.getKey()), Comparator.reverseOrder()))
                .limit(TOP)
                .map(e -> new Count(who.get(e.getKey()).getName(), e.getValue()))
                .toList();

        // 가 본 가게: 이름으로 묶는다 (가게 모음과 같다). 지도 링크만 적힌 예전 3교시는 뺀다
        Map<String, String> placeName = new LinkedHashMap<>();
        Map<String, Long> placeCount = new HashMap<>();
        for (Meetup m : met) {
            String place = m.getPlace();
            if (place == null || place.isBlank() || PlaceLinks.isMapUrl(place)) {
                continue;
            }
            String k = PlaceFavorite.keyOf(place);
            placeName.putIfAbsent(k, place.strip().replaceAll("\\s+", " "));
            placeCount.merge(k, 1L, Long::sum);
        }
        List<Count> topPlaces = placeCount.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(TOP)
                .map(e -> new Count(placeName.get(e.getKey()), e.getValue()))
                .toList();

        Map<MeetupCategory, Long> categories = new EnumMap<>(MeetupCategory.class);
        Map<DayOfWeek, Long> weekdays = new EnumMap<>(DayOfWeek.class);
        for (Meetup m : met) {
            m.getCategories().forEach(c -> categories.merge(c, 1L, Long::sum));
            weekdays.merge(nightDay(m.getMeetAt()).getDayOfWeek(), 1L, Long::sum);
        }
        return new Recap(key, periods, met.size(), hosted, together.size(), topPeople, placeCount.size(), topPlaces,
                top(categories), top(weekdays), met.isEmpty() ? null : met.getFirst().getMeetAt());
    }

    /** 가장 많은 것 (같으면 앞 순서) */
    private static <E extends Enum<E>> E top(Map<E, Long> counts) {
        return counts.entrySet().stream()
                .max(Comparator.comparing((Map.Entry<E, Long> e) -> e.getValue())
                        .thenComparing(e -> e.getKey().ordinal(), Comparator.reverseOrder()))
                .map(Map.Entry::getKey).orElse(null);
    }

    /** 새벽 0~6시는 전날 밤으로 */
    static LocalDate nightDay(Instant at) {
        ZonedDateTime t = at.atZone(SEOUL);
        return t.getHour() < 6 ? t.toLocalDate().minusDays(1) : t.toLocalDate();
    }

    /** "2026-1": 2026년 1학기(3~8월), "2026-2": 2026년 2학기(9월~2027년 2월) */
    static String semesterOf(Instant at) {
        LocalDate d = nightDay(at);
        int m = d.getMonthValue();
        if (m >= 3 && m <= 8) {
            return d.getYear() + "-1";
        }
        return (m >= 9 ? d.getYear() : d.getYear() - 1) + "-2";
    }

    private static boolean isSemesterKey(String key) {
        return key.matches("\\d{4}-[12]");
    }

    private static String label(String key) {
        return key.substring(0, 4) + "년 " + key.substring(5) + "학기";
    }
}
