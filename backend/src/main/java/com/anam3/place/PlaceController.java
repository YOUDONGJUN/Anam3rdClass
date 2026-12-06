package com.anam3.place;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.common.GeoPoint;
import com.anam3.common.RateLimiter;
import com.anam3.common.RateLimits;
import com.anam3.chat.LinkPreviews;
import com.anam3.meetup.PlaceLinks;
import com.anam3.place.PlaceDtos.PlaceLinkInfo;
import com.anam3.place.PlaceDtos.PlaceSearchResult;
import com.anam3.place.PlaceSearch.PlaceSearchUnavailable;
import com.anam3.school.SchoolRepository;

/**
 * 장소 검색: 3교시 열기 화면에서 장소를 찾아 고르면 위치(좌표)와 지역이 같이 저장된다 → 목록의 가까운 순 · 지역 거르기.
 * 학교 캠퍼스 근처부터 찾는다.
 */
@RestController
@RequestMapping("/api/places")
public class PlaceController {

    static final int QUERY_MAX = 40;

    private final PlaceSearch search;
    private final SchoolRepository schools;
    private final Clock clock;
    /** 한 사람이 1분에 30번까지 (카카오 하루 호출 한도를 한 사람이 다 쓰지 않게) */
    private final RateLimiter limit;
    private final LinkPreviews previews;
    /** 지도 링크 읽기: 한 사람이 1분에 10번까지 (서버가 밖의 페이지를 대신 읽는다) */
    private final RateLimiter linkLimit;

    public PlaceController(PlaceSearch search, SchoolRepository schools, Clock clock, RateLimits limits,
            LinkPreviews previews) {
        this.search = search;
        this.schools = schools;
        this.clock = clock;
        this.limit = limits.create(30, Duration.ofMinutes(1));
        this.previews = previews;
        this.linkLimit = limits.create(10, Duration.ofMinutes(1));
    }

    /**
     * 장소 칸에 붙인 지도 링크: 카카오맵이면 가게 이름을 읽어 온다 (장소 칸을 채우고, 그 이름으로 장소 검색).
     * 네이버지도는 이름을 알려 주지 않아 name 이 null — 화면이 가게 이름을 적어 달라고 한다
     */
    @GetMapping("/link")
    public PlaceLinkInfo link(@AuthenticationPrincipal LoginMember me, @RequestParam(defaultValue = "") String url) {
        String link = url.strip();
        PlaceLinks.Site site = PlaceLinks.siteOf(link);
        if (site == null) {
            throw ApiException.badRequest("INVALID_PLACE_URL", "지도 링크는 카카오맵 · 네이버지도 링크만 붙일 수 있어요");
        }
        if (site == PlaceLinks.Site.NAVER) {
            return new PlaceLinkInfo(link, site, null);
        }
        if (!linkLimit.tryAcquire(me.id().toString(), clock.instant())) {
            return new PlaceLinkInfo(link, site, null); // 이름만 못 채운다 (링크는 그대로 붙는다)
        }
        return new PlaceLinkInfo(link, site, previews.placeName(link));
    }

    @GetMapping("/search")
    @Transactional(readOnly = true)
    public PlaceSearchResult search(@AuthenticationPrincipal LoginMember me, @RequestParam(defaultValue = "") String q) {
        String query = q.strip();
        if (query.isEmpty()) {
            throw ApiException.badRequest("EMPTY_QUERY", "찾을 장소 이름을 적어 주세요");
        }
        if (query.length() > QUERY_MAX) {
            query = query.substring(0, QUERY_MAX);
        }
        if (!search.available()) {
            return PlaceSearchResult.unavailable();
        }
        Instant now = clock.instant();
        if (!limit.tryAcquire(me.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "너무 빨리 찾고 있어요. 잠시 후 다시 찾아 주세요");
        }
        GeoPoint campus = schools.findById(me.schoolId()).map(s -> s.getCampus()).orElse(null);
        try {
            return new PlaceSearchResult(true, search.search(query, campus));
        } catch (PlaceSearchUnavailable e) {
            return PlaceSearchResult.unavailable();
        }
    }
}
