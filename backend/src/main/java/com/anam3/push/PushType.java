package com.anam3.push;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** 앱 푸시 알림 종류. 내 정보에서 종류별로 끌 수 있다 (members.push_off) */
public enum PushType {
    /** 내가 연 3교시에 누가 참여하거나 나감 */
    JOIN,
    /** 참여한 3교시가 성사됨 (실명·단톡방 공개) */
    REACHED,
    /** 참여한 3교시 모집 마감 30분 전인데 아직 인원이 모자람 */
    DEADLINE,
    /** 참여한 3교시의 시간·장소가 바뀌거나 취소됨 */
    CHANGED,
    /** 새 공지 */
    NOTICE,
    /** 새 연합 3교시 */
    FEDERATION,
    /** 새 우리 학교 3교시 (우리 기수만 3교시는 그 기수에게만) */
    SCHOOL,
    /** 자리 나면 알림을 신청한 3교시에 자리가 남 */
    SPOT,
    /** 참여한 3교시가 성사됐고 모이기 1시간 전 · 10분 전 */
    REMINDER,
    /** 정산 요청 · 다시 알리기 · 정산 끝 */
    SETTLE,
    /** 교수·대학원장: 새 신고. 신고한 사람: 내가 한 신고를 처리함 */
    REPORT,
    /** 내 3교시 톡방의 새 메시지 (알림함에는 톡방마다 한 줄로 묶는다 · 종 숫자에는 세지 않는다) */
    CHAT,
    /** 함께한 3교시에 새 추억(사진)이 올라옴 */
    MEMORY,
    /** 한 번 모였던 원우가 새 3교시를 엶 (새 우리 학교·연합 3교시 알림을 꺼도 이것만 받을 수 있다) */
    MET,
    /** "오늘 한잔?" 손든 원우가 다 모였거나, 손든 원우가 3교시를 엶 */
    HAND,
    /** 연 사람에게: 정기 3교시(매주)의 이번 주 회차를 열었거나 건너뜀 */
    SERIES,
    /** 참여 전 질문: 연 사람에게 새 질문, 물은 사람에게 답 */
    QUESTION;

    /** 알림함 탭: 3교시 소식 · 톡 · 학교 소식 */
    public enum Category { MEETUP, CHAT, NEWS }

    public Category category() {
        return switch (this) {
            case CHAT -> Category.CHAT;
            case NOTICE, FEDERATION, SCHOOL, MET, HAND, REPORT -> Category.NEWS;
            default -> Category.MEETUP;
        };
    }

    /** "NOTICE,FEDERATION" → 종류 (모르는 이름은 건너뛴다) */
    public static Set<PushType> parseList(String csv) {
        Set<PushType> types = EnumSet.noneOf(PushType.class);
        if (csv == null || csv.isBlank()) {
            return types;
        }
        for (String name : csv.split(",")) {
            Arrays.stream(values()).filter(t -> t.name().equals(name.strip())).findFirst().ifPresent(types::add);
        }
        return types;
    }

    /** 종류 → "JOIN,NOTICE" (정해진 순서, 비어 있으면 null) */
    public static String joinList(Collection<PushType> types) {
        if (types == null || types.isEmpty()) {
            return null;
        }
        return EnumSet.copyOf(types).stream().map(Enum::name).collect(Collectors.joining(","));
    }
}
