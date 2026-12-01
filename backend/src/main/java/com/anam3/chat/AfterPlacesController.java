package com.anam3.chat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.common.GeoPoint;
import com.anam3.common.RateLimiter;
import com.anam3.common.RateLimits;
import com.anam3.place.PlaceDtos.PlaceSearchResult;
import com.anam3.place.PlaceSearch;
import com.anam3.place.PlaceSearch.PlaceSearchUnavailable;

/**
 * 2차 장소 찾기: 3교시 장소 근처에서 (술집 · 포차 · 노래방 …). 그 3교시에 함께하는 원우만.
 * 고른 장소는 "2차 갈 사람?" 카드(ChatService.startAfter)의 후보가 된다
 */
@RestController
public class AfterPlacesController {

    static final int QUERY_MAX = 40;

    private final ChatService chat;
    private final PlaceSearch search;
    private final Clock clock;
    /** 한 사람이 1분에 30번까지 (장소 검색과 같은 기준) */
    private final RateLimiter limit;

    public AfterPlacesController(ChatService chat, PlaceSearch search, Clock clock, RateLimits limits) {
        this.chat = chat;
        this.search = search;
        this.clock = clock;
        this.limit = limits.create(30, Duration.ofMinutes(1));
    }

    @GetMapping("/api/meetups/{id}/chat/after/places")
    public PlaceSearchResult places(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @RequestParam(defaultValue = "") String q) {
        String query = q.strip();
        if (query.isEmpty()) {
            throw ApiException.badRequest("EMPTY_QUERY", "찾을 장소를 적어 주세요");
        }
        if (query.length() > QUERY_MAX) {
            query = query.substring(0, QUERY_MAX);
        }
        GeoPoint center = chat.afterCenter(me, id); // 함께하는 원우가 아니면 여기서 막힌다
        if (!search.available()) {
            return PlaceSearchResult.unavailable();
        }
        Instant now = clock.instant();
        if (!limit.tryAcquire(me.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "너무 빨리 찾고 있어요. 잠시 후 다시 찾아 주세요");
        }
        try {
            return new PlaceSearchResult(true, search.search(query, center));
        } catch (PlaceSearchUnavailable e) {
            return PlaceSearchResult.unavailable();
        }
    }
}
