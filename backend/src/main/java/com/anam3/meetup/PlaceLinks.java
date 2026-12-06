package com.anam3.meetup;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

import com.anam3.common.ApiException;

/**
 * 장소의 지도 링크: 카카오맵 · 네이버지도 주소만 받는다 (https). 상세의 [지도 보기]가 이 링크를 바로 연다.
 * 아무 주소나 받으면 피싱 링크가 될 수 있어서 지도 주소만 (톡방 지도 카드와 같은 목록)
 */
public final class PlaceLinks {

    public enum Site { KAKAO, NAVER }

    static final int MAX_LENGTH = 300;

    private static final Set<String> KAKAO_HOSTS = Set.of("place.map.kakao.com", "kko.to", "map.kakao.com",
            "m.map.kakao.com");
    private static final Set<String> NAVER_HOSTS = Set.of("naver.me", "map.naver.com", "m.map.naver.com",
            "m.place.naver.com", "pcmap.place.naver.com");

    private PlaceLinks() {
    }

    /** 지도 링크면 어느 지도인지, 아니면 null */
    public static Site siteOf(String url) {
        if (url == null) {
            return null;
        }
        String s = url.strip();
        if (!s.startsWith("https://") || s.length() > MAX_LENGTH || s.chars().anyMatch(Character::isWhitespace)) {
            return null;
        }
        String host;
        try {
            host = URI.create(s).getHost();
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (host == null) {
            return null;
        }
        host = host.toLowerCase(Locale.ROOT);
        if (KAKAO_HOSTS.contains(host)) {
            return Site.KAKAO;
        }
        return NAVER_HOSTS.contains(host) ? Site.NAVER : null;
    }

    public static boolean isMapUrl(String text) {
        return siteOf(text) != null;
    }

    /** 요청의 지도 링크: 비었으면 null, 지도 링크가 아니면 막는다 */
    static String clean(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        if (!isMapUrl(url)) {
            throw ApiException.badRequest("INVALID_PLACE_URL", "지도 링크는 카카오맵 · 네이버지도 링크만 붙일 수 있어요");
        }
        return url.strip();
    }

    /** 장소 칸에 지도 링크만 써 넣었으면 그 링크 (예전 화면). 아니면 null */
    static String fromPlace(String place) {
        return isMapUrl(place) ? place.strip() : null;
    }
}
