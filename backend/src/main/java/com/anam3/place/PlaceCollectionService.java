package com.anam3.place;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.common.GeoPoint;
import com.anam3.feedback.MeetupFeedback;
import com.anam3.meetup.Meetup;
import com.anam3.meetup.PlaceLinks;

/**
 * 가게 모음: 우리 학교 원우들이 실제로 모였던 곳(횟수 · 마지막으로 모인 때 · 후기 만족도)과 내 단골.
 * 가게는 장소 칸의 이름으로 묶는다 (앞뒤 공백 · 띄어쓰기 · 대소문자만 다르면 같은 가게).
 */
@Service
public class PlaceCollectionService {

    /** 이 기간에 모였던 곳 */
    static final Duration WINDOW = Duration.ofDays(365);
    /** 자주 간 곳은 이만큼까지 */
    static final int PLACE_LIMIT = 30;
    /** 묶기 전에 읽는 장소 수 (한 학교 1년치 장소는 이보다 적다) */
    private static final int READ_LIMIT = 500;
    static final int MAX_FAVORITES = 30;
    /** 만족도는 후기가 이만큼 모여야 보여 준다 (누가 어떻게 답했는지 짐작하지 못하게) */
    static final int MIN_RATINGS = 5;

    private final PlaceFavoriteRepository repo;
    private final Clock clock;

    public PlaceCollectionService(PlaceFavoriteRepository repo, Clock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    /**
     * 가게 하나. meetups: 우리 학교에서 실제로 모인 횟수(1년), goodPercent: 후기 중 "좋았어요" 비율 (후기가 적으면 null).
     * location · region · placeUrl 은 단골로 넣을 때 남긴 것, 없으면 그 이름으로 연 최근 3교시에서
     */
    public record PlaceItem(String name, GeoPoint location, String region, String placeUrl, long meetups,
            Instant lastMetAt, Integer goodPercent, boolean favorite) {
    }

    /** places: 자주 간 곳 (많은 순), favorites: 내 단골 (최근에 넣은 것부터) */
    public record Collection(List<PlaceItem> places, List<PlaceItem> favorites) {
    }

    /** 한 가게의 모임 기록 (이름이 조금씩 다른 줄을 묶은 것) */
    private static final class Stats {
        String name;
        long top;
        long meetups;
        Instant lastMetAt;
        GeoPoint location;
        String region;
        String placeUrl;
        long good;
        long rated;

        Integer goodPercent() {
            return rated >= MIN_RATINGS ? (int) Math.round(good * 100.0 / rated) : null;
        }
    }

    @Transactional(readOnly = true)
    public Collection collection(LoginMember viewer) {
        Instant now = clock.instant();
        Long schoolId = viewer.schoolId();
        Map<String, Stats> byKey = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        for (PlaceVisits v : repo.countVisits(schoolId, viewer.cohort(), viewer.graduateSchool(), now,
                now.minus(WINDOW), PageRequest.of(0, READ_LIMIT))) {
            // 장소 칸에 지도 링크만 써 넣은 예전 3교시는 가게 이름이 아니라서 뺀다
            if (v.place() == null || v.place().isBlank() || PlaceLinks.isMapUrl(v.place())) {
                continue;
            }
            names.add(v.place());
            Stats s = byKey.computeIfAbsent(PlaceFavorite.keyOf(v.place()), k -> new Stats());
            if (v.count() > s.top) {
                s.top = v.count();
                s.name = v.place().strip().replaceAll("\s+", " ");
            }
            s.meetups += v.count();
            s.lastMetAt = s.lastMetAt == null || v.lastMetAt().isAfter(s.lastMetAt) ? v.lastMetAt() : s.lastMetAt;
        }
        if (!names.isEmpty()) {
            for (Meetup m : repo.findLocated(schoolId, names)) { // 최근 것부터
                Stats s = byKey.get(PlaceFavorite.keyOf(m.getPlace()));
                if (s == null) {
                    continue;
                }
                if (s.location == null && m.getLocation() != null) {
                    s.location = m.getLocation();
                    s.region = m.getRegion();
                }
                if (s.placeUrl == null && m.getPlaceUrl() != null) {
                    s.placeUrl = m.getPlaceUrl();
                }
            }
            for (PlaceRatingCount r : repo.countRatings(schoolId, names)) {
                Stats s = byKey.get(PlaceFavorite.keyOf(r.place()));
                if (s == null) {
                    continue;
                }
                s.rated += r.count();
                if (r.rating() == MeetupFeedback.Rating.GOOD) {
                    s.good += r.count();
                }
            }
        }
        List<PlaceFavorite> mine = repo.findByMemberIdOrderByCreatedAtDescIdDesc(viewer.id());
        Set<String> favoriteKeys = mine.stream().map(PlaceFavorite::getNameKey).collect(Collectors.toSet());
        List<PlaceItem> places = byKey.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<String, Stats> e) -> e.getValue().meetups).reversed()
                        .thenComparing(e -> e.getValue().lastMetAt, Comparator.reverseOrder()))
                .limit(PLACE_LIMIT)
                .map(e -> {
                    Stats s = e.getValue();
                    return new PlaceItem(s.name, s.location, s.region, s.placeUrl, s.meetups, s.lastMetAt,
                            s.goodPercent(), favoriteKeys.contains(e.getKey()));
                })
                .toList();
        List<PlaceItem> favorites = new ArrayList<>();
        for (PlaceFavorite f : mine) {
            Stats s = byKey.get(f.getNameKey());
            GeoPoint location = f.getLocation() != null ? f.getLocation() : s == null ? null : s.location;
            String region = f.getLocation() != null ? f.getRegion() : s == null ? f.getRegion() : s.region;
            String url = f.getPlaceUrl() != null ? f.getPlaceUrl() : s == null ? null : s.placeUrl;
            favorites.add(new PlaceItem(f.getName(), location, region, url, s == null ? 0 : s.meetups,
                    s == null ? null : s.lastMetAt, s == null ? null : s.goodPercent(), true));
        }
        return new Collection(places, favorites);
    }

    /** 단골로 넣기 (이미 있으면 그대로) */
    @Transactional
    public Collection addFavorite(LoginMember viewer, String name, GeoPoint location, String region,
            String placeUrl) {
        String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (clean.isEmpty() || PlaceLinks.isMapUrl(clean)) {
            throw ApiException.badRequest("INVALID_PLACE", "가게 이름을 적어 주세요");
        }
        String url = placeUrl == null || placeUrl.isBlank() ? null : placeUrl.strip();
        if (url != null && !PlaceLinks.isMapUrl(url)) {
            throw ApiException.badRequest("INVALID_PLACE_URL", "지도 링크는 카카오맵 · 네이버지도 링크만 붙일 수 있어요");
        }
        if (repo.findByMemberIdAndNameKey(viewer.id(), PlaceFavorite.keyOf(clean)).isEmpty()) {
            if (repo.countByMemberId(viewer.id()) >= MAX_FAVORITES) {
                throw ApiException.badRequest("TOO_MANY_FAVORITES",
                        "단골은 " + MAX_FAVORITES + "곳까지 넣을 수 있어요. 안 가는 곳을 빼 주세요");
            }
            String area = region == null || region.isBlank() ? null : region.strip();
            repo.save(new PlaceFavorite(viewer.id(), clean, location, location == null ? null : area, url,
                    clock.instant()));
        }
        return collection(viewer);
    }

    /** 단골에서 빼기 (없으면 그대로) */
    @Transactional
    public Collection removeFavorite(LoginMember viewer, String name) {
        if (name != null && !name.isBlank()) {
            repo.findByMemberIdAndNameKey(viewer.id(), PlaceFavorite.keyOf(name)).ifPresent(repo::delete);
        }
        return collection(viewer);
    }

    /** 탈퇴: 단골도 지운다 */
    @Transactional
    public void forget(Long memberId) {
        repo.deleteAll(repo.findByMemberIdOrderByCreatedAtDescIdDesc(memberId));
    }
}
