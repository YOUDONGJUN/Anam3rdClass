package com.anam3.meetup;

import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.anam3.common.GeoPoint;
import com.anam3.feedback.FeedbackDtos.FeedbackPrompt;
import com.anam3.ranking.RankingCategory;
import com.anam3.school.SchoolDtos.SchoolTag;
import com.anam3.settlement.SettlementDtos.SettlementView;

public final class MeetupDtos {

    /** 모임 목적은 3개까지, 하나에 12자까지 */
    public static final int MAX_PURPOSES = 3;

    /** 마실 종류는 3개까지 (많으면 목록에서 배지가 제목 칸을 밀어낸다) */
    public static final int MAX_CATEGORIES = 3;

    /**
     * 단톡방 링크는 카카오톡 오픈채팅 주소만 받는다 (비우면 없음).
     * 성사되면 참여자에게 실명과 함께 보여서, 아무 주소나 받으면 피싱 링크가 될 수 있다
     */
    static final String OPEN_CHAT_PATTERN = "^$|^https://open\\.kakao\\.com/\\S+$";
    static final String OPEN_CHAT_MESSAGE = "단톡방 링크는 카카오톡 오픈채팅 주소(https://open.kakao.com/…)만 넣을 수 있어요";

    private MeetupDtos() {
    }

    /**
     * 화면에 보이는 사람 정보. masked=true 면 name 은 "김*대" 처럼 가려진 이름이다.
     * owner=true 면 대학원장 — 이름이 가려지지 않고 "대학원장" 표시가 붙는다.
     * (교수는 3교시에서 일반 원우와 똑같이 보인다)
     * school 은 학교 배지 (연합 3교시에서 어느 학교 사람인지 보인다).
     * ref 는 상세 화면 참여자에게만 붙는 이 3교시 안의 참여 번호 — 신고·차단할 때 쓴다 (회원 번호는 내보내지 않는다).
     * crowns 는 이번 달 방장왕·출석왕 1등 배지 (RankingService.crowns). 없으면 빈 목록.
     */
    public record PersonView(String name, String cohortLabel, String departmentLabel, SchoolTag school, boolean me,
            boolean host, boolean owner, boolean masked, Long ref, List<RankingCategory> crowns, boolean withdrawn,
            /** 현장 체크인했는지 (성사된 3교시를 함께한 원우에게만, 아니면 false) */
            boolean checkedIn) {
    }

    /**
     * 현장 체크인 (성사된 3교시를 함께하기로 한 원우에게만, 아니면 null).
     * open: 지금 체크인할 수 있음 (모이기 30분 전 ~ 모인 뒤 3시간) · used: 연 사람 말고 누가 체크인했음 (안 온 원우를 미리 고를지)
     */
    public record CheckinInfo(boolean open, Instant opensAt, Instant closesAt, boolean checkedIn, int count,
            boolean used) {
    }

    public record MeetupSummary(
            Long id,
            String title,
            String place,
            List<MeetupCategory> categories,
            List<String> purposes,
            Instant meetAt,
            Instant deadlineAt,
            /** null 이면 최소 인원 없음 (몇 명이 오든 진행) */
            Integer minPeople,
            /** null 이면 인원 제한 없음 */
            Integer maxPeople,
            int participantCount,
            MeetupStatus status,
            boolean joinable,
            boolean joined,
            boolean hosting,
            PersonView host,
            /** 우리 기수만 모집하면 그 기수 (null 이면 누구나) */
            Integer onlyCohort,
            /** SCHOOL(우리 학교) · COHORT(우리 기수) · ALL(연합) */
            MeetupAudience audience,
            /** 연 사람의 학교 */
            SchoolTag school,
            /** 중간 합류 OK */
            boolean lateJoin,
            /** 참여비(원). null 이면 없음 */
            Integer fee,
            /** 참여비 선입금 */
            boolean feePrepaid,
            /** 장소 위치: 장소 검색에서 골랐을 때만 (없으면 null) */
            GeoPoint location,
            /** 장소의 지역 (예: 서울 성북구). 없으면 null */
            String region,
            /** 정기 3교시(매주)의 회차인지 */
            boolean weekly) {
    }

    public record MeetupDetail(
            Long id,
            String title,
            String description,
            String place,
            List<MeetupCategory> categories,
            List<String> purposes,
            Instant meetAt,
            Instant deadlineAt,
            /** null 이면 최소 인원 없음 (몇 명이 오든 진행) */
            Integer minPeople,
            /** null 이면 인원 제한 없음 */
            Integer maxPeople,
            int participantCount,
            MeetupStatus status,
            boolean joinable,
            boolean joined,
            boolean hosting,
            PersonView host,
            List<PersonView> participants,
            /** 실명이 공개된 상태인지 (성사 후 참여자 또는 관리자) */
            boolean revealed,
            /** 성사 후 참여자/개설자/관리자에게만 내려간다. 그 외엔 null */
            String openChatUrl,
            boolean hasOpenChat,
            boolean canEdit,
            boolean canCancel,
            boolean canJoin,
            boolean canLeave,
            /**
             * 마감 뒤인데 나갈 수 있는 까닭 (보통은 null): REOPENED(연 사람이 모임 시간을 옮겼거나 무산된 3교시를 되살렸다 —
             * 나가도 횟수에 세지 않는다) · AVOIDING(내가 차단·신고한 원우가 함께 있다)
             */
            String lateLeave,
            Instant createdAt,
            /** 우리 기수만 모집하면 그 기수 (null 이면 누구나) */
            Integer onlyCohort,
            /** SCHOOL(우리 학교) · COHORT(우리 기수) · ALL(연합) */
            MeetupAudience audience,
            /** 연 사람의 학교 */
            SchoolTag school,
            /** 중간 합류 OK */
            boolean lateJoin,
            /** 참여비(원). null 이면 없음 */
            Integer fee,
            /** 참여비 선입금 */
            boolean feePrepaid,
            /** 지우기: 연 사람 · 그 학교 교수 · 대학원장 */
            boolean canDelete,
            /** 지금 인원으로 확정 (무산된 3교시도 모임 전이면 되살리기): 연 사람 · 대학원장, 2명 이상일 때 */
            boolean canConfirm,
            /** 3교시 후기: 성사된 3교시 다음 날부터 7일 동안 함께한 사람에게만. 그 밖엔 null */
            FeedbackPrompt feedback,
            /** 내가 빈자리 대기 중 (자리 나면 알림) */
            boolean waiting,
            /** 빈자리 대기 신청: 정원이 찼고 아직 참여를 받는 3교시, 참여할 수 있는 사람만 */
            boolean canWait,
            /** 대기 중인 사람 수: 연 사람·대학원장에게만 (그 밖엔 null). 누구인지는 보이지 않는다 */
            Integer waitCount,
            /** 정원 늘리기: 연 사람·대학원장, 열려 있고 최대 인원이 30명 아래일 때 */
            boolean canAddSeats,
            /** 정산 만들기: 함께한 사람, 성사된 3교시가 모인 뒤 7일 안, 아직 정산이 없을 때 */
            boolean canSettle,
            /** 정산: 함께한 사람에게만 (없으면 null) */
            SettlementView settlement,
            /**
             * 성사된 뒤 나간 원우: 그때 함께 있던 원우(연 사람 포함)에게만, 신고·차단하라고 보여 준다.
             * ref 는 나간 기록 번호 (신고·차단 요청에 left=true 와 함께 보낸다)
             */
            List<PersonView> leftPeople,
            /** 장소 위치: 장소 검색에서 골랐을 때만 (없으면 null) */
            GeoPoint location,
            /** 장소의 지역 (예: 서울 성북구). 없으면 null */
            String region,
            /** 정기 3교시(매주)면 다음 회차 · 멈출 수 있는지 (아니면 null) */
            MeetupSeriesService.SeriesInfo series,
            /** 연 사람이 장소를 바꿔 확정한 때 (처음 장소 그대로면 null) */
            Instant placeConfirmedAt,
            /** 장소의 지도 링크 (카카오맵 · 네이버지도). 있으면 [지도 보기]가 바로 연다. 없으면 null */
            String placeUrl,
            /** 현장 체크인 (성사된 3교시를 함께하기로 한 원우에게만, 아니면 null) */
            CheckinInfo checkin) {
    }

    /** 1차 장소 바꿔 확정하기 (톡방에서): 위치·지역은 장소 검색에서 골랐을 때만 */
    public record PlaceChangeRequest(
            @NotBlank(message = "장소를 입력해 주세요")
            @Size(max = 60, message = "장소는 60자까지 쓸 수 있어요")
            String place,
            @jakarta.validation.Valid GeoPoint location,
            @Size(max = 40)
            String region,
            /** 지도 링크 (카카오맵 · 네이버지도). 비우면 없음 */
            @Size(max = PlaceLinks.MAX_LENGTH, message = "지도 링크가 너무 길어요")
            String placeUrl) {
    }

    /** 3교시 열기 화면의 장소 추천. 그 장소를 검색해서 고른 적이 있으면 위치·지역도 (없으면 null) */
    public record PlaceSuggestion(String name, GeoPoint location, String region) {
    }

    /** 정원 늘리기 (빈자리 대기자를 태우려고). 지금 최대 인원보다 커야 한다 */
    public record SeatsRequest(
            @NotNull(message = "최대 인원을 정해 주세요")
            @Min(value = 2, message = "최대 인원은 2명 이상이에요")
            @Max(value = 30, message = "최대 인원은 30명까지예요. 더 많으면 3교시 수정에서 '최대 인원 없음'으로 바꿔 주세요")
            Integer maxPeople) {
    }

    /** 연 사람 넘기기. ref: 넘겨받을 원우의 참여 번호. leave: 못 가게 된 연 사람이 넘기면서 빠진다 (연 사람만) */
    public record HostRequest(@NotNull(message = "넘길 원우를 골라 주세요") Long ref, Boolean leave) {
    }

    public record MeetupCreateRequest(
            @NotBlank(message = "제목을 입력해 주세요")
            @Size(min = 2, max = 40, message = "제목은 2~40자로 입력해 주세요")
            String title,

            @Size(max = 500, message = "설명은 500자까지 쓸 수 있어요")
            String description,

            @NotBlank(message = "장소를 입력해 주세요")
            @Size(max = 60, message = "장소는 60자까지 쓸 수 있어요")
            String place,

            /**
             * 장소 위치: 장소 검색에서 골랐을 때 (직접 쓴 장소는 비운다).
             * 수정에서 비우면, 장소 이름이 그대로면 위치도 그대로 · 바뀌었으면 지운다
             */
            @Valid
            GeoPoint location,

            /** 장소의 지역 (예: 서울 성북구). 위치가 있을 때만 */
            @Size(max = 30, message = "지역 이름이 너무 길어요")
            String region,

            /**
             * 장소의 지도 링크 (카카오맵 · 네이버지도). 열 때는 비우면 없음.
             * 수정에서 null 이면 장소 이름이 그대로일 때만 예전 링크를 두고, 빈 글자("")면 지운다
             */
            @Size(max = PlaceLinks.MAX_LENGTH, message = "지도 링크가 너무 길어요")
            String placeUrl,

            @NotEmpty(message = "무엇을 마실지 하나 이상 골라 주세요")
            @Size(max = MAX_CATEGORIES, message = "무엇을 마실지는 3개까지 고를 수 있어요")
            List<@NotNull(message = "종류를 다시 골라 주세요") MeetupCategory> categories,

            @Size(max = MAX_PURPOSES, message = "모임 목적은 3개까지 고를 수 있어요")
            List<@NotBlank(message = "빈 목적은 넣을 수 없어요")
                 @Size(max = 12, message = "모임 목적은 하나에 12자까지 쓸 수 있어요")
                 @Pattern(regexp = "^[^,]*$", message = "모임 목적에는 쉼표(,)를 쓸 수 없어요") String> purposes,

            @NotNull(message = "모임 시간을 정해 주세요")
            Instant meetAt,

            @NotNull(message = "모집 마감 시간을 정해 주세요")
            Instant deadlineAt,

            /** 비우면(null) 최소 인원 없음 — 몇 명이 오든 진행 */
            @Min(value = 2, message = "최소 인원은 2명 이상이에요")
            @Max(value = 20, message = "최소 인원은 20명까지예요")
            Integer minPeople,

            /** 비우면(null) 인원 제한 없음 */
            @Min(value = 2, message = "최대 인원은 2명 이상이에요")
            @Max(value = 30, message = "최대 인원은 30명까지예요. 더 많으면 '제한 없음'으로 열어 주세요")
            Integer maxPeople,

            @Size(max = 300, message = "링크가 너무 길어요")
            @Pattern(regexp = OPEN_CHAT_PATTERN, message = OPEN_CHAT_MESSAGE)
            String openChatUrl,

            /** 누구에게 여는지: 우리 학교(기본, 비워도 됨) · 우리 기수 · 연합. 수정에서 바꿀 수 있다 (이미 참여한 원우가 빠지게 좁힐 수는 없다) */
            MeetupAudience audience,

            /** 중간 합류 OK (비우면 아니오) */
            Boolean lateJoin,

            /** 참여비(원). 비우면 참여비 없음 */
            @Min(value = 1000, message = "참여비는 1,000원 이상으로 적어 주세요")
            @Max(value = 1000000, message = "참여비는 100만 원까지 적을 수 있어요")
            Integer fee,

            /** 참여비 선입금 (참여비가 있을 때만) */
            Boolean feePrepaid,

            /** "오늘 한잔?" 손든 원우들 알림에서 열었는지 — 손든 다른 원우에게 알린다 */
            Boolean fromHand,

            /** 매주 같은 요일·시간에 다시 열기 (정기 3교시) */
            Boolean repeatWeekly,

            /** 다시 모이기: 실제로 모인 지난 3교시 번호 (그때 함께한 원우를 부를 때) */
            Long regroupFrom,

            /** 다시 모이기: 부를 원우의 지난 3교시 참여 번호(ref) */
            @Size(max = MeetupInviteService.MAX_INVITES, message = "한 번에 30명까지 부를 수 있어요")
            List<@NotNull Long> regroupRefs) {
    }

    public record MeetupUpdateRequest(
            @NotBlank(message = "제목을 입력해 주세요")
            @Size(min = 2, max = 40, message = "제목은 2~40자로 입력해 주세요")
            String title,

            @Size(max = 500, message = "설명은 500자까지 쓸 수 있어요")
            String description,

            @NotBlank(message = "장소를 입력해 주세요")
            @Size(max = 60, message = "장소는 60자까지 쓸 수 있어요")
            String place,

            /**
             * 장소 위치: 장소 검색에서 골랐을 때 (직접 쓴 장소는 비운다).
             * 수정에서 비우면, 장소 이름이 그대로면 위치도 그대로 · 바뀌었으면 지운다
             */
            @Valid
            GeoPoint location,

            /** 장소의 지역 (예: 서울 성북구). 위치가 있을 때만 */
            @Size(max = 30, message = "지역 이름이 너무 길어요")
            String region,

            /**
             * 장소의 지도 링크 (카카오맵 · 네이버지도). 열 때는 비우면 없음.
             * 수정에서 null 이면 장소 이름이 그대로일 때만 예전 링크를 두고, 빈 글자("")면 지운다
             */
            @Size(max = PlaceLinks.MAX_LENGTH, message = "지도 링크가 너무 길어요")
            String placeUrl,

            @NotEmpty(message = "무엇을 마실지 하나 이상 골라 주세요")
            @Size(max = MAX_CATEGORIES, message = "무엇을 마실지는 3개까지 고를 수 있어요")
            List<@NotNull(message = "종류를 다시 골라 주세요") MeetupCategory> categories,

            @Size(max = MAX_PURPOSES, message = "모임 목적은 3개까지 고를 수 있어요")
            List<@NotBlank(message = "빈 목적은 넣을 수 없어요")
                 @Size(max = 12, message = "모임 목적은 하나에 12자까지 쓸 수 있어요")
                 @Pattern(regexp = "^[^,]*$", message = "모임 목적에는 쉼표(,)를 쓸 수 없어요") String> purposes,

            @Size(max = 300, message = "링크가 너무 길어요")
            @Pattern(regexp = OPEN_CHAT_PATTERN, message = OPEN_CHAT_MESSAGE)
            String openChatUrl,

            // 아래는 비우면(null) 그대로 둔다 (이 칸들이 없던 예전 화면의 요청도 그대로 받는다)

            /** 인원 바꾸기 */
            @Valid
            PeopleChange people,

            /** 시간 바꾸기 */
            @Valid
            ScheduleChange schedule,

            /** 대상 바꾸기. 이미 참여한 원우가 빠지게 좁힐 수는 없다 */
            MeetupAudience audience,

            /** 참여 방식(중간 합류 · 참여비) 바꾸기 */
            @Valid
            OptionsChange options) {
    }

    /** 수정할 때 바꾸는 시간. 열 때와 같은 규칙으로 검사한다 (바뀌지 않았으면 검사하지 않는다) */
    public record ScheduleChange(
            @NotNull(message = "모임 시간을 정해 주세요")
            Instant meetAt,

            @NotNull(message = "모집 마감 시간을 정해 주세요")
            Instant deadlineAt) {
    }

    /** 수정할 때 바꾸는 참여 방식 */
    public record OptionsChange(
            Boolean lateJoin,

            @Min(value = 1000, message = "참여비는 1,000원 이상으로 적어 주세요")
            @Max(value = 1000000, message = "참여비는 100만 원까지 적을 수 있어요")
            Integer fee,

            Boolean feePrepaid) {
    }

    /** 수정할 때 바꾸는 인원. 각각 비우면(null) 최소 인원 없음 · 최대 인원 없음 */
    public record PeopleChange(
            @Min(value = 2, message = "최소 인원은 2명 이상이에요")
            @Max(value = 20, message = "최소 인원은 20명까지예요")
            Integer minPeople,

            @Min(value = 2, message = "최대 인원은 2명 이상이에요")
            @Max(value = 30, message = "최대 인원은 30명까지예요. 더 많으면 '제한 없음'으로 바꿔 주세요")
            Integer maxPeople) {
    }
}
