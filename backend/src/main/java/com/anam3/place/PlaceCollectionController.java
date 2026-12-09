package com.anam3.place;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.auth.LoginMember;
import com.anam3.common.GeoPoint;

/** 가게 모음: 우리 학교에서 자주 모인 곳 · 내 단골 */
@RestController
public class PlaceCollectionController {

    private final PlaceCollectionService places;

    public PlaceCollectionController(PlaceCollectionService places) {
        this.places = places;
    }

    public record FavoriteRequest(
            @NotBlank(message = "가게 이름을 적어 주세요") @Size(max = 60, message = "가게 이름은 60자까지예요") String name,
            @Valid GeoPoint location,
            @Size(max = 30) String region,
            @Size(max = 300) String placeUrl) {
    }

    @GetMapping("/api/places/collection")
    public PlaceCollectionService.Collection collection(@AuthenticationPrincipal LoginMember me) {
        return places.collection(me);
    }

    /** 단골로 넣기 (이미 있으면 그대로) → 바뀐 가게 모음 */
    @PostMapping("/api/me/place-favorites")
    public PlaceCollectionService.Collection addFavorite(@AuthenticationPrincipal LoginMember me,
            @Valid @RequestBody FavoriteRequest req) {
        return places.addFavorite(me, req.name(), req.location(), req.region(), req.placeUrl());
    }

    /** 단골에서 빼기 → 바뀐 가게 모음 */
    @DeleteMapping("/api/me/place-favorites")
    public PlaceCollectionService.Collection removeFavorite(@AuthenticationPrincipal LoginMember me,
            @RequestParam(defaultValue = "") String name) {
        return places.removeFavorite(me, name);
    }
}
