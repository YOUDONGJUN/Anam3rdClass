package com.anam3.place;

import java.time.Instant;
import java.util.Locale;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.anam3.common.GeoPoint;

/** 내 단골 가게 하나: 이름 · 위치 · 지역 · 지도 링크를 남겨 두고 3교시를 열 때 바로 고른다 */
@Entity
@Table(name = "place_favorites")
public class PlaceFavorite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(name = "name_key", nullable = false, length = 60)
    private String nameKey;

    private Double lat;

    private Double lng;

    @Column(length = 30)
    private String region;

    @Column(name = "place_url", length = 300)
    private String placeUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PlaceFavorite() {
    }

    public PlaceFavorite(Long memberId, String name, GeoPoint location, String region, String placeUrl, Instant now) {
        this.memberId = memberId;
        this.name = name;
        this.nameKey = keyOf(name);
        this.lat = location == null ? null : location.lat();
        this.lng = location == null ? null : location.lng();
        this.region = region;
        this.placeUrl = placeUrl;
        this.createdAt = now;
    }

    /** 앞뒤 공백 · 띄어쓰기 · 대소문자만 다른 이름은 같은 가게 */
    public static String keyOf(String name) {
        return name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getNameKey() {
        return nameKey;
    }

    public GeoPoint getLocation() {
        return GeoPoint.of(lat, lng);
    }

    public String getRegion() {
        return region;
    }

    public String getPlaceUrl() {
        return placeUrl;
    }
}
