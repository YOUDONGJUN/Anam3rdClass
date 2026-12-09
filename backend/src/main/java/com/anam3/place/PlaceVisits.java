package com.anam3.place;

import java.time.Instant;

/** 가게 모음: 한 장소(장소 칸에 적힌 그대로)에서 모인 횟수와 마지막으로 모인 때 */
public record PlaceVisits(String place, long count, Instant lastMetAt) {
}
