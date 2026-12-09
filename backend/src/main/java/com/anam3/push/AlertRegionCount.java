package com.anam3.push;

/** 원하는 3교시만 알림의 지역 고르기 칸: 지역(시·구)과 그곳에서 열린 3교시 수 */
public record AlertRegionCount(String region, long count) {
}
