package com.anam3.place;

import com.anam3.feedback.MeetupFeedback;

/** 가게 모음: 한 장소에서 모인 3교시의 후기 만족도 하나의 개수 */
public record PlaceRatingCount(String place, MeetupFeedback.Rating rating, long count) {
}
