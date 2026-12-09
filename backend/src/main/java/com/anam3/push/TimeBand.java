package com.anam3.push;

/** 원하는 3교시만 알림의 시간대 (모이는 시각, 서울 시간) */
public enum TimeBand {
    /** 낮: 6시 ~ 17시 전 */
    DAY,
    /** 저녁: 17시 ~ 21시 전 */
    EVENING,
    /** 밤: 21시 ~ 다음 날 6시 전 */
    NIGHT;

    static TimeBand of(int hour) {
        if (hour >= 6 && hour < 17) {
            return DAY;
        }
        return hour >= 17 && hour < 21 ? EVENING : NIGHT;
    }
}
