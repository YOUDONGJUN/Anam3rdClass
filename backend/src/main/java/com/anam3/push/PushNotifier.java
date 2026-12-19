package com.anam3.push;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.common.RateLimiter;
import com.anam3.common.RateLimits;
import com.anam3.meetup.Meetup;
import com.anam3.meetup.MeetupInviteRepository;
import com.anam3.meetup.MeetupRepository;
import com.anam3.meetup.ParticipationRepository;
import com.anam3.member.Member;
import com.anam3.member.MemberRepository;
import com.anam3.member.MemberStatus;
import com.anam3.notice.Notice;
import com.anam3.notice.NoticeRepository;
import com.anam3.safety.MemberBlockRepository;
import com.anam3.settlement.Settlement;
import com.anam3.settlement.SettlementRepository;
import com.anam3.settlement.SettlementShareRepository;

/**
 * 무슨 일이 생겼을 때 누구에게 어떤 알림을 보낼지. 서비스(3교시·공지·탈퇴)가 일을 마친 뒤 부른다.
 * 일을 한 본인에게는 보내지 않는다. 실명은 알림에 넣지 않는다 (성사 전에는 이름이 가려지는 서비스라서).
 */
@Component
public class PushNotifier {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M/d(E) HH:mm", Locale.KOREAN)
            .withZone(SEOUL);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(SEOUL);
    /** 모집 마감 몇 분 전에 알리나 */
    static final Duration DEADLINE_NOTICE = Duration.ofMinutes(30);
    /** 열고 금방 마감하는 3교시(마감까지 1시간 이하)는 마감 알림을 보내지 않는다 */
    private static final Duration SHORT_RECRUIT = Duration.ofHours(1);
    /** 모임 몇 분 전에 알리나 */
    static final Duration MEET_NOTICE = Duration.ofHours(1);
    /** 이보다 적게 남았으면 이미 이동 중이라 1시간 전 알림을 보내지 않는다 (서버가 늦게 깼을 때) */
    static final Duration MEET_NOTICE_TOO_LATE = Duration.ofMinutes(10);
    /** 모이기 10분 전 알림 ("곧 출발") */
    static final Duration SOON_NOTICE = Duration.ofMinutes(10);
    /** 모임 시간 30분 안쪽에 연 3교시는 10분 전 알림을 건너뛴다 (방금 모였다) */
    private static final Duration SOON_TOO_SHORT = Duration.ofMinutes(30);
    /** 모임 2시간 안쪽에 연 3교시는 방금 모였으니 1시간 전 알림을 보내지 않는다 */
    private static final Duration SHORT_NOTICE = Duration.ofHours(2);
    /**
     * 한 사람이 연 3교시로 학교 전체(연합이면 다섯 학교)에 보내는 새 3교시 알림은 하루에 이만큼까지.
     * 열고 지우기를 되풀이해 모두에게 알림을 퍼붓지 못하게 한다 (넘으면 3교시는 열리고 알림만 안 간다)
     */
    static final int DAILY_ANNOUNCEMENTS_PER_HOST = 3;
    /** 함께했던 원우: 이 기간 안에 함께 모였던 사람 */
    static final Duration MET_WINDOW = Duration.ofDays(365);

    private final PushService push;
    private final ParticipationRepository participations;
    private final MeetupRepository meetups;
    private final NoticeRepository notices;
    private final SettlementRepository settlements;
    private final SettlementShareRepository settlementShares;
    private final MemberBlockRepository blocks;
    private final MemberRepository members;
    private final MeetupAlertFilterService alertFilters;
    private final MeetupInviteRepository invites;
    private final Clock clock;
    private final RateLimiter announcementsPerHost;

    public PushNotifier(PushService push, ParticipationRepository participations, MeetupRepository meetups,
            NoticeRepository notices, SettlementRepository settlements, SettlementShareRepository settlementShares,
            MemberBlockRepository blocks, MemberRepository members, MeetupAlertFilterService alertFilters,
            MeetupInviteRepository invites, Clock clock, RateLimits limits) {
        this.invites = invites;
        this.members = members;
        this.alertFilters = alertFilters;
        this.push = push;
        this.participations = participations;
        this.meetups = meetups;
        this.notices = notices;
        this.settlements = settlements;
        this.settlementShares = settlementShares;
        this.blocks = blocks;
        this.clock = clock;
        this.announcementsPerHost = limits.create(DAILY_ANNOUNCEMENTS_PER_HOST, Duration.ofDays(1));
    }

    /** 누가 참여: 연 사람에게. 그 참여로 성사됐으면 참여자 모두에게 성사 알림으로 대신한다 */
    public void joined(Meetup meetup, Long joinerId, boolean reachedNow) {
        if (reachedNow) {
            reached(meetup, joinerId);
            return;
        }
        push.send(List.of(meetup.getHost().getId()), new PushMessage(PushType.JOIN, meetup.getTitle(),
                "한 명이 참여했어요 · " + headcount(meetup), path(meetup), tag(meetup, "people")));
    }

    /** 누가 나감: 연 사람에게 */
    public void left(Meetup meetup) {
        push.send(List.of(meetup.getHost().getId()), new PushMessage(PushType.JOIN, meetup.getTitle(),
                "한 명이 나갔어요 · " + headcount(meetup), path(meetup), tag(meetup, "people")));
    }

    /** 내보내기: 내보낸 원우에게. byStaff: 교수·대학원장이 내보냈다 */
    public void kicked(Meetup meetup, Long memberId, boolean byStaff) {
        push.send(List.of(memberId), new PushMessage(PushType.CHANGED, meetup.getTitle(),
                (byStaff ? "운영진이" : "연 사람이") + " 참여를 취소했어요 · 이 3교시에는 다시 참여할 수 없어요", path(meetup),
                tag(meetup, "changed")));
    }

    /** 연 사람이 어떻게 바뀌었나: 연 사람이 넘김 · 교수·대학원장이 넘김 · 연 사람이 못 오게 됨(넘기고 빠짐, 탈퇴·정지돼 저절로 넘어감) */
    public enum HostChange {
        BY_HOST, BY_STAFF, HOST_GONE
    }

    /**
     * 연 사람 넘기기: 새 연 사람에게, 나머지 참여자에게는 "연 사람이 바뀌었어요" (넘긴 사람 빼고).
     * 운영진이 넘겼으면 원래 연 사람에게도 알린다. 왜 넘어갔는지(탈퇴·정지)는 밝히지 않는다
     */
    public void hostChanged(Meetup meetup, Long previousHostId, Long actorId, HostChange how) {
        Long next = meetup.getHost().getId();
        String toNext = switch (how) {
            case BY_HOST -> "이 3교시의 연 사람이 됐어요 · 단톡방 링크와 시간을 챙겨 주세요";
            case BY_STAFF -> "운영진이 이 3교시의 연 사람을 넘겨줬어요 · 단톡방 링크와 시간을 챙겨 주세요";
            case HOST_GONE -> "연 사람이 못 오게 돼서 이 3교시를 넘겨받았어요 · 단톡방 링크와 시간을 챙겨 주세요";
        };
        push.send(List.of(next), new PushMessage(PushType.CHANGED, meetup.getTitle(), toNext, path(meetup),
                tag(meetup, "changed")));
        List<Long> others = participations.findMemberIds(meetup.getId()).stream()
                .filter(id -> !id.equals(next) && !id.equals(previousHostId) && !id.equals(actorId)).toList();
        push.send(others, new PushMessage(PushType.CHANGED, meetup.getTitle(), "연 사람이 바뀌었어요", path(meetup),
                tag(meetup, "changed")));
        if (how == HostChange.BY_STAFF) {
            push.send(List.of(previousHostId), new PushMessage(PushType.CHANGED, meetup.getTitle(),
                    "운영진이 연 사람을 다른 원우에게 넘겼어요", path(meetup), tag(meetup, "changed")));
        }
    }

    /** 성사: 참여자 모두에게 (성사시킨 사람 빼고) */
    public void reached(Meetup meetup, Long actorId) {
        push.send(others(meetup, actorId), new PushMessage(PushType.REACHED, meetup.getTitle(),
                "성사됐어요! 참여자 실명과 단톡방이 공개됐어요", path(meetup), tag(meetup, "reached")));
    }

    /** 연 사람이 지금 인원으로 확정(무산에서 되살림 포함): 참여자 모두에게 (확정한 사람 빼고) */
    public void confirmedByHost(Meetup meetup, Long actorId, boolean revived) {
        String body = revived
                ? "다시 진행해요! " + meetup.getParticipantCount() + "명으로 확정했어요 · 실명이 공개됐어요. 못 가면 모임 전에 나가 주세요"
                : "성사됐어요! " + meetup.getParticipantCount() + "명으로 확정했어요 · 참여자 실명과 단톡방이 공개됐어요";
        push.send(others(meetup, actorId), new PushMessage(PushType.REACHED, meetup.getTitle(), body, path(meetup),
                tag(meetup, "reached")));
    }

    /**
     * 고친 것: 시간 · 장소 · 참여비 · 단톡방 링크(올라옴) · 모집 마감, 그리고 교수·대학원장이 고쳤는지(byStaff)
     */
    public record Changes(boolean time, boolean place, boolean fee, boolean chatAdded, boolean deadline,
            boolean byStaff) {

        /** 장소만 바꿔 확정 (톡방에서) */
        public static final Changes PLACE = new Changes(false, true, false, false, false, false);
    }

    /**
     * 시간·장소·참여비·모집 마감이 바뀌거나 단톡방 링크가 올라옴: 참여자에게 (고친 사람 빼고).
     * 한 번에 여럿이 바뀌면 시간·장소 → 참여비 → 모집 마감 → 단톡방 순으로 하나만 알린다 (자세한 건 상세에서).
     * 마감 뒤 시간이 바뀌어 다시 나갈 수 있게 됐으면 그것도 알린다.
     * 교수·대학원장이 고쳤으면 연 사람에게는 "운영진이 수정했어요"로 (바뀐 것이 제목·설명뿐이어도)
     */
    public void changed(Meetup meetup, Long actorId, Changes c) {
        String what;
        if (c.time() || c.place()) {
            what = c.time() && c.place() ? "시간·장소가 바뀌었어요 · " + WHEN.format(meetup.getMeetAt()) + " · "
                    + meetup.getPlace()
                    : c.time() ? "시간이 바뀌었어요 · " + WHEN.format(meetup.getMeetAt())
                    : "장소가 바뀌었어요 · " + meetup.getPlace();
            if (c.time() && meetup.isLeaveReopened() && !meetup.isRecruitingAt(clock.instant())) {
                what += " · 못 가면 모임 전에 나가 주세요";
            }
        } else if (c.fee()) {
            what = meetup.getFee() == null ? "참여비가 없어졌어요"
                    : "참여비가 바뀌었어요 · " + String.format(java.util.Locale.ROOT, "%,d원", meetup.getFee())
                            + (meetup.isFeePrepaid() ? " · 선입금" : "");
        } else if (c.deadline()) {
            // 마감 전까지는 나갈 수 있으니, 마감이 당겨지면 나갈 수 있는 시간이 줄어든다
            what = "모집 마감이 바뀌었어요 · " + WHEN.format(meetup.getDeadlineAt()) + "까지";
        } else if (c.chatAdded() && meetup.isReached()) {
            what = "단톡방 링크가 올라왔어요";
        } else {
            what = null;
        }
        Long hostId = meetup.getHost().getId();
        if (c.byStaff() && !hostId.equals(actorId)) {
            push.send(List.of(hostId), new PushMessage(PushType.CHANGED, meetup.getTitle(),
                    "운영진이 3교시를 수정했어요" + (what == null ? "" : " · " + what), path(meetup), tag(meetup, "changed")));
        }
        if (what == null) {
            return;
        }
        List<Long> to = others(meetup, actorId).stream().filter(id -> !c.byStaff() || !id.equals(hostId)).toList();
        push.send(to, new PushMessage(PushType.CHANGED, meetup.getTitle(), what, path(meetup), tag(meetup, "changed")));
    }

    /**
     * 취소·삭제: 참여자 · 빈자리 대기자에게 (취소한 사람 빼고). 지운 3교시는 기록이 사라지므로 지우기 전에 읽어 둔 사람을 넘긴다.
     * byStaff: 교수·대학원장이 남의 3교시를 취소했다 — 연 사람에게는 "운영진이 취소했어요"로 (참여자에게는 까닭을 밝히지 않는다)
     */
    public void canceled(Meetup meetup, List<Long> participantIds, Long actorId, boolean deleted, boolean byStaff) {
        Long hostId = meetup.getHost().getId();
        String when = WHEN.format(meetup.getMeetAt()) + " 3교시";
        String to = deleted ? "/" : path(meetup);
        List<Long> people = participantIds.stream().distinct()
                .filter(id -> !id.equals(actorId) && !(byStaff && id.equals(hostId))).toList();
        push.send(people, new PushMessage(PushType.CHANGED, meetup.getTitle(), "취소됐어요 · " + when, to,
                tag(meetup, "changed")));
        if (byStaff && !hostId.equals(actorId)) {
            push.send(List.of(hostId), new PushMessage(PushType.CHANGED, meetup.getTitle(),
                    "운영진이 3교시를 " + (deleted ? "삭제했어요" : "취소했어요") + " · " + when, to, tag(meetup, "changed")));
        }
    }

    /**
     * 새 3교시: 연합이면 다섯 학교 모두, 아니면 우리 학교(우리 기수만이면 그 기수) 원우에게.
     * 밤(0~8시)에는 보내지 않고 아침 8시로 미룬다 (3교시를 여는 트랜잭션 안에서 불러야 미룬 것이 저장된다).
     * 한 사람이 하루에 보내는 새 3교시 알림은 DAILY_ANNOUNCEMENTS_PER_HOST 번까지 (미룬 것도 센다)
     */
    public void opened(Meetup meetup) {
        if (!announcementsPerHost.tryAcquire(String.valueOf(meetup.getHost().getId()), clock.instant())) {
            // 하루 알림 수를 넘겨도 다시 모이기로 직접 부른 원우에게는 보낸다 (밤이면 보내지 않는다)
            if (!QuietHours.contains(clock.instant())) {
                invited(meetup, hostAndBlocked(meetup));
            }
            return;
        }
        if (QuietHours.contains(clock.instant())) {
            meetup.holdAnnouncement();
            return;
        }
        announce(meetup);
    }

    private void announce(Meetup meetup) {
        Set<Long> except = hostAndBlocked(meetup);
        // 다시 모이기로 부른 원우에게는 "다시 모여요"를 먼저 (받은 사람은 아래 알림에서 뺀다)
        except.addAll(invited(meetup, except));
        // 함께했던 원우에게는 "함께했던 원우의 새 3교시"로 먼저 (받은 사람은 학교 전체 알림에서 뺀다 — 두 번 울리지 않게)
        except.addAll(metOpened(meetup, except));
        if (meetup.isFederated()) {
            federationOpened(meetup, except);
        } else {
            schoolOpened(meetup, except);
        }
    }

    /** 다시 모이기: 연 사람이 지난 3교시에서 골라 부른 원우에게. 이름은 넣지 않는다. 알림을 받는 사람들을 돌려준다 */
    private Set<Long> invited(Meetup meetup, Set<Long> except) {
        List<Long> to = invites.findMemberIds(meetup.getId()).stream().filter(id -> !except.contains(id)).toList();
        if (to.isEmpty()) {
            return Set.of();
        }
        return push.send(to, new PushMessage(PushType.MET, "다시 모여요",
                "지난번 원우들과 다시 · " + meetup.getTitle() + " · " + WHEN.format(meetup.getMeetAt()) + " · "
                        + meetup.getPlace(),
                path(meetup), "meetup-" + meetup.getId()));
    }

    /** 한 해 동안 연 사람과 실제로 모였던 원우 중 이 3교시를 볼 수 있는 사람에게. 알림을 받는 사람들을 돌려준다 */
    private Set<Long> metOpened(Meetup meetup, Set<Long> except) {
        Instant now = clock.instant();
        List<Long> met = participations.findMetMemberIds(meetup.getHost().getId(), now, now.minus(MET_WINDOW))
                .stream().filter(id -> !except.contains(id)).toList();
        if (met.isEmpty()) {
            return Set.of();
        }
        List<Long> to = members.findAllById(met).stream()
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .filter(m -> meetup.isOpenTo(m.getSchool().getId(), m.getCohort(), m.graduateSchoolName()))
                .map(Member::getId).toList();
        return push.send(to, new PushMessage(PushType.MET, "함께했던 원우의 새 3교시",
                meetup.getTitle() + " · " + WHEN.format(meetup.getMeetAt()) + " · " + meetup.getPlace(), path(meetup),
                "meetup-" + meetup.getId()));
    }

    /** 새 연합 3교시: 다섯 학교 원우 모두에게 (연 사람, 연 사람과 차단 관계인 사람 빼고) */
    public void federationOpened(Meetup meetup) {
        federationOpened(meetup, hostAndBlocked(meetup));
    }

    private void federationOpened(Meetup meetup, Set<Long> except) {
        push.broadcast(null, new PushMessage(PushType.FEDERATION, "새 연합 3교시",
                meetup.getSchool().getShortName() + " · " + meetup.getTitle() + " · " + WHEN.format(meetup.getMeetAt()),
                path(meetup), "meetup-" + meetup.getId()), filtered(meetup, except));
    }

    /** 원하는 3교시만 알림: 요일 · 시간대 · 지역이 맞지 않는 원우도 뺀다 (함께했던 원우 알림은 거르지 않는다) */
    private Set<Long> filtered(Meetup meetup, Set<Long> except) {
        Set<Long> out = new HashSet<>(except);
        out.addAll(alertFilters.rejecting(meetup));
        return out;
    }

    /**
     * 새 우리 학교 3교시: 그 학교 원우에게, 우리 기수만 3교시는 그 기수에게만 (연 사람, 연 사람과 차단 관계인 사람 빼고).
     * 이름은 넣지 않는다
     */
    public void schoolOpened(Meetup meetup) {
        schoolOpened(meetup, hostAndBlocked(meetup));
    }

    private void schoolOpened(Meetup meetup, Set<Long> except) {
        Integer cohort = meetup.getOnlyCohort();
        PushMessage message = new PushMessage(PushType.SCHOOL, cohort == null ? "새 3교시" : "새 " + cohort + "기 3교시",
                meetup.getTitle() + " · " + WHEN.format(meetup.getMeetAt()) + " · " + meetup.getPlace(), path(meetup),
                "meetup-" + meetup.getId());
        Long schoolId = meetup.getSchool().getId();
        Set<Long> skip = filtered(meetup, except);
        if (cohort == null) {
            push.broadcast(schoolId, message, skip);
        } else {
            push.broadcastCohort(schoolId, cohort, meetup.getOnlyGraduateSchool(), message, skip);
        }
    }

    /** 자리가 났어요: 자리 나면 알림을 신청한 사람에게. 먼저 참여한 사람이 탄다 */
    public void spotOpened(Meetup meetup, List<Long> waiterIds) {
        push.send(waiterIds, new PushMessage(PushType.SPOT, meetup.getTitle(),
                "자리가 났어요! 먼저 참여하는 원우가 타요 · " + headcount(meetup), path(meetup), tag(meetup, "spot")));
    }

    /**
     * 정산 요청 (고쳤으면 "정산을 고쳤어요"): 나눌 원우에게. 급하지 않은 알림이라 밤(0~8시)이면 아침 8시로 미룬다
     * (정산을 저장하는 트랜잭션 안에서 불러야 미룬 것이 저장된다)
     */
    public void settlementRequested(Settlement settlement, List<Long> to, boolean edited) {
        if (QuietHours.contains(clock.instant())) {
            settlement.holdRequest();
            return;
        }
        push.send(to, settleMessage(settlement, (edited ? "정산을 수정했어요" : "정산 요청") + " · 1인 "
                + won(settlement.getPerPerson())));
    }

    /** 정산 취소: 보낼 원우 모두에게 (이미 보낸 원우는 다시 만들면 새로 요청받는다) */
    public void settlementCanceled(Settlement settlement, List<Long> to) {
        push.send(to, settleMessage(settlement, "정산이 취소됐어요. 다시 요청이 오면 그때 보내 주세요"));
    }

    /** 다시 알리기: 아직 안 보낸 원우에게. 밤이면 아침 8시로 미룬다 */
    public void settlementReminded(Settlement settlement, List<Long> unsent) {
        if (QuietHours.contains(clock.instant())) {
            settlement.holdRequest();
            return;
        }
        push.send(unsent, settleMessage(settlement, "아직 안 보낸 정산이 있어요 · 1인 " + won(settlement.getPerPerson())));
    }

    /**
     * 탈퇴로 정산이 닫힘: payerLeft 면 계산한 원우가 탈퇴해 아직 안 보낸 원우에게, 아니면 보낼 원우가 모두 탈퇴해 계산한 원우에게.
     * 닫힌 정산은 미룰 곳이 없어 밤에도 보낸다 (급하지 않아 소리 없이 알림함에도 남는다)
     */
    public void settlementClosed(Settlement settlement, List<Long> to, boolean payerLeft) {
        push.send(to, settleMessage(settlement, payerLeft
                ? "계산한 원우가 탈퇴해서 정산이 닫혔어요 · 보낼 돈은 톡방에서 이야기해 주세요"
                : "보낼 원우가 탈퇴해서 정산이 닫혔어요"));
    }

    /** 모두 보냈어요: 계산한 사람에게 (계산한 사람이 마지막을 표시했으면 보내지 않는다). 밤이면 아침 8시로 미룬다 */
    public void settlementDone(Settlement settlement, Long actorId) {
        if (settlement.isPaidBy(actorId)) {
            return;
        }
        if (QuietHours.contains(clock.instant())) {
            settlement.holdDone();
            return;
        }
        push.send(List.of(settlement.getPayer().getId()), settleMessage(settlement, "정산 끝! 모두 보냈어요"));
    }

    /**
     * 새 신고: 처리할 수 있는 교수·대학원장에게 (ReportService 가 신고한 사람·신고당한 사람을 뺀 명단을 넘긴다).
     * 무엇을 신고했는지는 관리 화면에서 본다. 같은 알림은 하나로 바뀐다 (신고가 몰려도 폰에 쌓이지 않게)
     */
    public void reportFiled(List<Long> staffIds, String reasonLabel) {
        push.send(staffIds, new PushMessage(PushType.REPORT, "새 신고", "새 신고가 들어왔어요 · " + reasonLabel,
                "/admin?tab=reports", "report-new"));
    }

    /** 같은 원우를 서로 다른 원우 여럿이 신고함 (자동 제재는 하지 않는다 — 먼저 확인해 달라고) */
    public void reportFlagged(List<Long> staffIds, int reporters) {
        push.send(staffIds, new PushMessage(PushType.REPORT, "주의 신고",
                "원우 " + reporters + "명이 같은 원우를 신고했어요. 먼저 확인해 주세요", "/admin?tab=reports", "report-flag"));
    }

    /**
     * 경고·정지: 받은 원우에게. 정지면 앱이 바로 로그아웃되고, 기간이 끝난 뒤 열면 경고 창이 다시 보인다.
     * until: 기간 정지가 끝나는 때 (경고·영구 정지는 null)
     */
    public void sanctioned(Long memberId, String kindLabel, String reasonLabel, Instant until) {
        String body = until != null
                ? "경고가 쌓여 " + kindLabel + "됐어요 · " + WHEN.format(until.atZone(SEOUL)) + "까지"
                : "영구 정지".equals(kindLabel)
                        ? "경고가 쌓여 이용이 영구 정지됐어요"
                        : "운영 규칙 위반으로 경고를 받았어요 · " + reasonLabel;
        push.send(List.of(memberId), new PushMessage(PushType.REPORT, "운영진 경고", body, "/", "sanction"));
    }

    /** 신고를 처리함: 신고한 사람에게. 어떻게 처리했는지는 알리지 않는다 */
    public void reportResolved(Long reporterId, Long reportId) {
        push.send(List.of(reporterId), new PushMessage(PushType.REPORT, "내가 한 신고",
                "신고를 처리했어요. 알려 줘서 고마워요", "/notifications", "report-" + reportId + "-done"));
    }

    private static PushMessage settleMessage(Settlement settlement, String body) {
        Meetup m = settlement.getMeetup();
        // 상세의 정산 칸으로 바로 내려간다 (#settlement)
        return new PushMessage(PushType.SETTLE, m.getTitle(), body, path(m) + "#settlement", tag(m, "settle"));
    }

    private static String won(int amount) {
        return String.format("%,d원", amount);
    }

    private Set<Long> hostAndBlocked(Meetup meetup) {
        Long hostId = meetup.getHost().getId();
        Set<Long> except = new HashSet<>(blocks.findBlockedIds(hostId));
        except.addAll(blocks.findBlockerIds(hostId));
        except.add(hostId);
        return except;
    }

    /**
     * 새 공지: 그 학교 원우에게 (연합 공지는 다섯 학교 모두, 쓴 사람 빼고).
     * 공지는 원우 누구나 쓸 수 있어서, 알림은 교수·대학원장이 쓴 공지만 보낸다 (학교 전체에 가는 알림이라 남용 방지)
     */
    public void noticePosted(Notice notice) {
        if (!notice.getAuthor().isStaff()) {
            return;
        }
        if (QuietHours.contains(clock.instant())) {
            notice.holdAnnouncement(); // 아침 8시에 announceHeld 가 보낸다
            return;
        }
        announce(notice);
    }

    private void announce(Notice notice) {
        push.broadcast(notice.isFederated() ? null : notice.getSchool().getId(),
                new PushMessage(PushType.NOTICE, notice.isFederated() ? "새 연합 공지" : "새 공지", notice.getTitle(),
                        "/notices/" + notice.getId(), "notice-" + notice.getId()),
                Set.of(notice.getAuthor().getId()));
    }

    /**
     * 모집 마감 30분 전인데 아직 최소 인원이 안 모인 3교시: 참여자 모두에게 한 번 (ReminderJob 이 1분마다 부른다).
     * 연 사람에게는 지금 인원으로 진행할지 묻는 문구로 보낸다.
     * 보낸 3교시 수를 돌려준다
     */
    @Transactional
    public int remindDeadlines() {
        Instant now = clock.instant();
        int sent = 0;
        for (Meetup m : meetups.findDueForDeadlineReminder(now, now.plus(DEADLINE_NOTICE))) {
            if (Duration.between(m.getCreatedAt(), m.getDeadlineAt()).compareTo(SHORT_RECRUIT) <= 0) {
                continue;
            }
            if (meetups.markDeadlineReminded(m.getId(), now) == 0) {
                continue; // 다른 서버가 먼저 보냈다
            }
            long minutes = Math.max(1, (Duration.between(now, m.getDeadlineAt()).toSeconds() + 59) / 60);
            int left = m.getMinPeople() - m.getParticipantCount();
            String waiting = "모집 마감 " + minutes + "분 전이에요 · " + left + "명 더 모이면 성사돼요";
            Long hostId = m.getHost().getId();
            List<Long> others = participations.findMemberIds(m.getId()).stream().filter(id -> !id.equals(hostId)).toList();
            push.send(others, new PushMessage(PushType.DEADLINE, m.getTitle(), waiting, path(m), tag(m, "deadline")));
            // 연 사람에게는 "이 인원으로 진행할까요?" — 눌러서 상세에서 지금 인원으로 확정한다 (혼자면 기다리는 안내만)
            String toHost = m.getParticipantCount() >= 2
                    ? "모집 마감 " + minutes + "분 전 · " + m.getParticipantCount() + "명 모였어요. 이 인원으로 진행할까요?"
                    : waiting;
            push.send(List.of(hostId), new PushMessage(PushType.DEADLINE, m.getTitle(), toHost, path(m), tag(m, "deadline")));
            sent++;
        }
        return sent;
    }

    /**
     * 성사된 3교시가 1시간 뒤 모인다: 참여자 모두에게 한 번 (연 사람 포함, ReminderJob 이 1분마다 부른다).
     * 모임 2시간 안쪽에 연 3교시와, 서버가 늦게 깨서 10분 이하 남은 3교시는 보내지 않는다.
     * 보낸 3교시 수를 돌려준다
     */
    /**
     * 성사된 3교시 모이기 10분 전: 참여자에게 "10분 뒤 3교시예요" + 체크인 안내 (1시간 전 알림과 같은 설정으로 켜고 끈다).
     * 연 사람에게는 QR을 띄우라고, 원우에게는 체크인하라고 보낸다
     */
    @Transactional
    public int remindSoon() {
        Instant now = clock.instant();
        int sent = 0;
        for (Meetup m : meetups.findDueForSoonReminder(now, now.plus(SOON_NOTICE))) {
            if (meetups.markSoonReminded(m.getId(), now) == 0) {
                continue; // 다른 서버가 먼저 보냈다
            }
            if (Duration.between(m.getCreatedAt(), m.getMeetAt()).compareTo(SOON_TOO_SHORT) < 0) {
                continue; // 방금 모였다 (보낸 것으로 적어 두고 다시 찾지 않는다)
            }
            long minutes = Math.max(1, (Duration.between(now, m.getMeetAt()).toSeconds() + 59) / 60);
            String soon = minutes + "분 뒤 3교시예요 · " + TIME.format(m.getMeetAt()) + " · " + m.getPlace();
            // 체크인은 모이기 30분 전부터 열려 있다: 눌러서 상세로 가면 바로 체크인할 수 있다
            Long hostId = m.getHost().getId();
            List<Long> members = participations.findMemberIds(m.getId());
            List<Long> others = members.stream().filter(id -> !id.equals(hostId)).toList();
            push.send(others, new PushMessage(PushType.REMINDER, m.getTitle(), soon + " · 도착하면 체크인해 주세요",
                    path(m), tag(m, "soon")));
            if (members.contains(hostId)) {
                push.send(List.of(hostId), new PushMessage(PushType.REMINDER, m.getTitle(),
                        soon + " · 도착하면 체크인 QR을 띄워 주세요", path(m), tag(m, "soon")));
            }
            sent++;
        }
        return sent;
    }

    @Transactional
    public int remindMeetups() {
        Instant now = clock.instant();
        int sent = 0;
        for (Meetup m : meetups.findDueForMeetReminder(now.plus(MEET_NOTICE_TOO_LATE), now.plus(MEET_NOTICE))) {
            if (meetups.markMeetReminded(m.getId(), now) == 0) {
                continue; // 다른 서버가 먼저 보냈다
            }
            if (Duration.between(m.getCreatedAt(), m.getMeetAt()).compareTo(SHORT_NOTICE) < 0) {
                continue; // 방금 모였다 (보낸 것으로 적어 두고 다시 찾지 않는다)
            }
            long minutes = (Duration.between(now, m.getMeetAt()).toSeconds() + 59) / 60;
            String when = minutes >= 55 ? "1시간 뒤" : minutes + "분 뒤";
            push.send(participations.findMemberIds(m.getId()), new PushMessage(PushType.REMINDER, m.getTitle(),
                    when + " 3교시예요 · " + TIME.format(m.getMeetAt()) + " · " + m.getPlace(), path(m),
                    tag(m, "reminder")));
            sent++;
        }
        return sent;
    }

    /**
     * 밤사이 미룬 새 3교시 · 새 공지 · 정산 알림을 보낸다 (아침 8시부터, ReminderJob 이 1분마다 부른다).
     * 그사이 마감·취소됐거나 꽉 찬 3교시는 건너뛴다. 지운 공지·취소한 정산은 이미 없다.
     * 정산 요청은 그사이 모두 보냈으면, 정산 끝은 그사이 누가 보냄을 취소했으면 건너뛴다.
     * 보낸 수를 돌려준다
     */
    @Transactional
    public int announceHeld() {
        Instant now = clock.instant();
        if (QuietHours.contains(now)) {
            return 0;
        }
        int sent = 0;
        for (Meetup m : meetups.findHeldAnnouncements()) {
            if (meetups.releaseHeldAnnouncement(m.getId()) == 0 || !m.isJoinableAt(now)) {
                continue;
            }
            announce(m);
            sent++;
        }
        for (Notice n : notices.findHeldAnnouncements()) {
            if (notices.releaseHeldAnnouncement(n.getId()) == 0) {
                continue;
            }
            announce(n);
            sent++;
        }
        for (Settlement s : settlements.findHeld()) {
            boolean request = s.isRequestPending();
            boolean done = s.isDonePending();
            if (settlements.releaseHeld(s.getId()) == 0) {
                continue;
            }
            if (request && !s.isDone()) {
                push.send(settlementShares.findUnsentMemberIds(s.getId()),
                        settleMessage(s, "정산 요청 · 1인 " + won(s.getPerPerson())));
                sent++;
            }
            if (done && s.isDone()) {
                push.send(List.of(s.getPayer().getId()), settleMessage(s, "정산 끝! 모두 보냈어요"));
                sent++;
            }
        }
        return sent;
    }

    /**
     * 알림 작업이 다음에 DB 를 볼 때: now 뒤로 처음 모집 마감 30분 전 · 모임 1시간 전 · 10분 전이 되는 3교시,
     * 밤인데 아침으로 미룬 알림이 있으면 아침 8시. 기다리는 알림이 없으면 null.
     * now 까지 때가 된 알림은 방금 보냈다고 본다 (그 뒤에 원우가 무언가 바꾸면 ReminderWake 가 알림 작업을 깨운다)
     */
    @Transactional(readOnly = true)
    public Instant nextReminderAt(Instant now) {
        List<Instant> due = new ArrayList<>();
        Instant deadline = meetups.firstDeadlineToRemind(now.plus(DEADLINE_NOTICE));
        if (deadline != null) {
            due.add(deadline.minus(DEADLINE_NOTICE));
        }
        Instant meet = meetups.firstMeetToRemind(now.plus(MEET_NOTICE));
        if (meet != null) {
            due.add(meet.minus(MEET_NOTICE));
        }
        Instant soon = meetups.firstMeetToRemindSoon(now.plus(SOON_NOTICE));
        if (soon != null) {
            due.add(soon.minus(SOON_NOTICE));
        }
        if (QuietHours.contains(now) && (meetups.existsByAnnouncePendingTrue() || notices.existsByAnnouncePendingTrue()
                || settlements.existsByRequestPendingTrueOrDonePendingTrue())) {
            due.add(QuietHours.deferred(now));
        }
        return due.stream().min(Comparator.naturalOrder()).orElse(null);
    }

    private List<Long> others(Meetup meetup, Long actorId) {
        return participations.findMemberIds(meetup.getId()).stream().filter(id -> !id.equals(actorId)).toList();
    }

    /** "성사까지 2명" 또는 "지금 3/6명" */
    private static String headcount(Meetup m) {
        int n = m.getParticipantCount();
        if (m.getMinPeople() != null && n < m.getMinPeople()) {
            return "성사까지 " + (m.getMinPeople() - n) + "명";
        }
        return "지금 " + n + (m.getMaxPeople() == null ? "명" : "/" + m.getMaxPeople() + "명");
    }

    private static String path(Meetup meetup) {
        return "/meetups/" + meetup.getId();
    }

    private static String tag(Meetup meetup, String kind) {
        return "meetup-" + meetup.getId() + "-" + kind;
    }
}
