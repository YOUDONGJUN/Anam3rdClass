package com.anam3.member;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.anam3.auth.JwtService;
import com.anam3.auth.LoginMember;
import com.anam3.auth.apple.AppleClient;
import com.anam3.chat.ChatService;
import com.anam3.common.ApiException;
import com.anam3.memory.MemoryService;
import com.anam3.meetup.Meetup;
import com.anam3.meetup.MeetupRepository;
import com.anam3.meetup.MeetupWaitRepository;
import com.anam3.meetup.ParticipationRepository;
import com.anam3.member.MeDtos.ContactView;
import com.anam3.member.MeDtos.MyProfileRequest;
import com.anam3.push.PushNotifier;
import com.anam3.push.PushService;
import com.anam3.safety.MemberBlockRepository;
import com.anam3.school.Department;
import com.anam3.school.SchoolService;

/** 내 계정: 약관 동의, 내 정보 고치기, 요청할 곳, 랭킹 설정, 탈퇴 */
@Service
@Transactional
public class AccountService {

    private final MemberRepository members;
    private final MeetupRepository meetups;
    private final ParticipationRepository participations;
    private final MemberBlockRepository blocks;
    private final PushService push;
    private final PushNotifier notifier;
    private final MeetupWaitRepository waits;
    private final SchoolService schoolService;
    private final MemoryService memories;
    private final com.anam3.settlement.SettlementService settlements;
    private final com.anam3.place.PlaceCollectionService places;
    private final ChatService chat;
    private final JwtService jwt;
    private final AppleClient apple;
    private final Clock clock;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
            .withZone(ZoneId.of("Asia/Seoul"));

    public AccountService(MemberRepository members, MeetupRepository meetups, ParticipationRepository participations,
            MemberBlockRepository blocks, PushService push, PushNotifier notifier, MeetupWaitRepository waits,
            SchoolService schoolService, MemoryService memories, com.anam3.settlement.SettlementService settlements,
            ChatService chat, JwtService jwt, AppleClient apple, com.anam3.place.PlaceCollectionService places,
            Clock clock) {
        this.settlements = settlements;
        this.places = places;
        this.chat = chat;
        this.apple = apple;
        this.jwt = jwt;
        this.members = members;
        this.memories = memories;
        this.meetups = meetups;
        this.participations = participations;
        this.blocks = blocks;
        this.push = push;
        this.notifier = notifier;
        this.waits = waits;
        this.schoolService = schoolService;
        this.clock = clock;
    }

    /**
     * 다른 기기에서 모두 로그아웃: 지금까지 받은 로그인 토큰을 모두 끊고, 이 기기만 새 토큰으로 이어서 쓴다.
     * 다른 기기로는 알림도 보내지 않는다 (keepToken: 이 기기의 앱 푸시 토큰 또는 브라우저 푸시 주소)
     */
    @Transactional
    public String logoutOthers(LoginMember viewer, String keepToken) {
        Member member = members.findWithSchool(viewer.id())
                .orElseThrow(() -> ApiException.notFound("회원 정보를 찾을 수 없어요"));
        member.revokeLogins();
        push.forgetOtherDevices(member.getId(), keepToken);
        return jwt.issue(member);
    }

    /** 예전 회원이나 약관이 바뀐 뒤 들어온 회원이 지금 약관에 동의한다 (새로 가입하는 사람은 가입할 때 동의한다) */
    public MemberResponse agreeTerms(LoginMember viewer) {
        Member member = load(viewer);
        if (!member.hasAgreedTerms()) {
            member.agreeTerms(clock.instant());
        }
        return MemberResponse.from(member);
    }

    /**
     * 내 정보 고치기.
     * <ul>
     *   <li>이름: 대학원장만 바꾼다. 교수는 대학원장에게, 원우는 교수·대학원장에게 요청한다 (학교 이메일로 본인 인증을 하고 들어와서)</li>
     *   <li>학과·기수: 교수·대학원장은 언제나</li>
     *   <li>원우: 가입한 날(하루 안)에는 학과·기수를 몇 번이든 고친다 (잘못 고른 걸 바로잡는 때라 30일 제한을 걸지 않는다).
     *       그 뒤로 학과는 30일에 한 번, 기수는 교수·대학원장에게 요청한다
     *       (기수를 바꿔 가며 다른 기수 전용 3교시에 들어가 실명을 보지 못하게)</li>
     *   <li>학과는 내 학교의 학과만, 기수는 1기 ~ 내 학교 최신 기수</li>
     * </ul>
     */
    public MemberResponse updateProfile(LoginMember viewer, MyProfileRequest req) {
        Member member = load(viewer);
        String name = member.getName();
        if (req.name() != null && !req.name().strip().equals(member.getName())) {
            if (!member.isOwner()) {
                throw ApiException.forbidden(member.isStaff() ? "이름은 대학원장에게 바꿔 달라고 요청해 주세요"
                        : "이름은 바꿀 수 없어요. 교수·대학원장에게 요청해 주세요");
            }
            name = req.name().strip();
        }
        Department department = member.getDepartment();
        boolean affiliationChanged = member.getCohort() != req.cohort()
                || department == null || !department.getId().equals(req.departmentId());
        if (affiliationChanged) {
            Instant now = clock.instant();
            Instant cohortUntil = MemberResponse.cohortEditableUntil(member);
            boolean signupDay = cohortUntil != null && now.isBefore(cohortUntil);
            if (member.getCohort() != req.cohort() && cohortUntil != null && !signupDay) {
                throw ApiException.forbidden("기수는 가입한 날에만 직접 고칠 수 있어요. 교수·대학원장에게 요청해 주세요");
            }
            Instant editableAt = MemberResponse.profileEditableAt(member);
            if (!signupDay && editableAt != null && now.isBefore(editableAt)) {
                throw ApiException.badRequest("PROFILE_CHANGE_LIMIT",
                        "학과는 30일에 한 번 바꿀 수 있어요. " + DAY.format(editableAt) + "부터 다시 바꿀 수 있어요");
            }
            schoolService.checkCohort(member.getSchool(), req.cohort());
            department = schoolService.requireDepartment(member.getSchool(), req.departmentId(), member.getDepartment());
            // 가입한 날 고친 것은 30일 제한을 시작하지 않는다
            member.changeOwnProfile(name, req.cohort(), department, now, !signupDay);
        } else if (!name.equals(member.getName())) {
            member.changeOwnProfile(name, member.getCohort(), department, clock.instant(), false);
        }
        return MemberResponse.from(member);
    }

    /**
     * 이름·기수를 바꿔 달라고 요청할 곳: 우리 학교 교수(이름순)와 대학원장 (나는 빼고, 이메일은 주지 않는다).
     * 누구에게 요청할지 알도록 이름은 가리지 않는다
     */
    @Transactional(readOnly = true)
    public List<ContactView> contacts(LoginMember viewer) {
        return members.findStaffFor(viewer.schoolId(), MemberRole.OWNER, MemberRole.MANAGER, MemberStatus.ACTIVE)
                .stream()
                .filter(m -> !m.getId().equals(viewer.id()))
                .sorted(Comparator.comparing((Member m) -> m.isOwner()).thenComparing(Member::getName))
                .map(ContactView::from)
                .toList();
    }

    /** 랭킹에 안 나오기 켜고 끄기 */
    public MemberResponse changeRankingHidden(LoginMember viewer, boolean hidden) {
        Member member = load(viewer);
        member.changeRankingHidden(hidden);
        return MemberResponse.from(member);
    }

    /** 송금 링크 (토스 아이디 · 카카오페이 송금 링크). 비우면 지운다 */
    public MemberResponse changePayLinks(LoginMember viewer, String tossId, String kakaoPayUrl) {
        Member member = load(viewer);
        member.changePayLinks(PayLinks.tossId(tossId), PayLinks.kakaoPayUrl(kakaoPayUrl));
        return MemberResponse.from(member);
    }

    /**
     * 탈퇴. 바로 처리하고 되돌릴 수 없다.
     * <ul>
     *   <li>내가 연, 아직 모이기 전인 3교시는 먼저 참여한 원우에게 넘기거나(혼자면) 취소한다</li>
     *   <li>아직 모이기 전인 3교시에서는 빠진다 (인원도 줄어든다). 이미 지난 3교시에는 "탈퇴한 원우"로 남는다</li>
     *   <li>내가 계산한, 안 끝난 정산은 닫고 내가 안 보낸 몫은 뺀다 (SettlementService.releaseFor)</li>
     *   <li>차단 기록을 지우고, 이름·이메일·카카오 연결·학과·송금 링크를 지운다. 같은 카카오·학교 이메일로 다시 가입할 수 있다</li>
     *   <li>정산 기록에는 "탈퇴한 원우"로 남는다</li>
     *   <li>Apple 로 로그인했으면 커밋 뒤 이 앱과 Apple 계정의 연결을 푼다 (App Store 심사 지침)</li>
     * </ul>
     * 대학원장(OWNER_EMAIL)은 탈퇴할 수 없다 — 먼저 서버 설정에서 대학원장을 바꿔야 한다.
     */
    public void withdraw(LoginMember viewer) {
        withdraw(load(viewer));
    }

    /** 본인 탈퇴와 대학원장이 시키는 탈퇴가 같이 쓴다 */
    public void withdraw(Member member) {
        if (member.isOwner()) {
            throw ApiException.badRequest("OWNER_CANNOT_WITHDRAW", "대학원장은 탈퇴할 수 없어요. 대학원장을 먼저 넘겨 주세요");
        }
        if (member.isWithdrawn()) {
            throw ApiException.badRequest("ALREADY_WITHDRAWN", "이미 탈퇴한 원우예요");
        }
        Instant now = clock.instant();
        releaseOpenMeetups(member, now);
        settlements.releaseFor(member.getId()); // 내가 계산한 안 끝난 정산은 닫고, 내가 안 보낸 몫은 뺀다
        blocks.deleteAllOf(member.getId());
        memories.forgetMember(member.getId()); // 올린 추억 사진도 지운다 (얼굴이 나온 사진이라)
        push.forget(member.getId()); // 이 사람 폰으로 더는 알림을 보내지 않는다
        places.forget(member.getId()); // 단골 가게
        String appleRefreshToken = member.getAppleRefreshToken();
        member.withdraw(now);
        if (appleRefreshToken != null) {
            afterCommit(() -> apple.revoke(appleRefreshToken));
        }
    }

    private static void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /**
     * 탈퇴·이용 제한 때: 내가 연, 아직 모이기 전인 3교시는 함께하는 다른 원우가 있으면 가장 먼저 참여한 원우에게 연 사람을
     * 넘기고 나는 빠진다 (남은 원우의 3교시가 통째로 사라지지 않게). 넘길 원우가 없거나 무산된 3교시는 취소한다.
     * 아직 모이기 전인 남의 3교시에서는 빠진다.
     * 참여 인원은 3교시를 잠근 뒤 새로 읽은 값에서 줄인다 (그 사이 다른 사람이 참여해도 숫자가 어긋나지 않게).
     * 빠져서 정원이 찬 3교시에 자리가 나면 기다리던 사람에게 알린다. 이 사람의 빈자리 대기는 지운다.
     */
    public void releaseOpenMeetups(Member member, Instant now) {
        waits.deleteAllOfMember(member.getId());
        for (Long meetupId : meetups.findOpenHostedIds(member.getId(), now)) {
            // 참여·수정과 겹치지 않게 잠그고 새로 읽는다 (그 사이 연 사람이 직접 취소했으면 건너뛴다)
            Meetup locked = meetups.findByIdForUpdate(meetupId).orElseThrow();
            if (locked.isCanceled()) {
                continue;
            }
            Member next = locked.isOpenAt(now) ? successor(locked, member.getId(), now) : null;
            if (next == null) {
                locked.cancel(now);
                // 빈자리를 기다리던 원우도 취소를 알아야 한다 (MeetupService.cancel 과 같다)
                List<Long> people = new java.util.ArrayList<>(participations.findMemberIds(meetupId));
                people.addAll(waits.findMemberIds(meetupId));
                waits.deleteByMeetupId(meetupId);
                notifier.canceled(locked, people, member.getId(), false, false);
                continue;
            }
            locked.changeHost(next, now);
            chat.hostChanged(locked, next.getId());
            leave(locked, member.getId(), now, false);
            notifier.hostChanged(locked, member.getId(), member.getId(), PushNotifier.HostChange.HOST_GONE);
        }
        for (Long meetupId : participations.findOpenJoinedMeetupIds(member.getId(), now)) {
            Meetup locked = meetups.findByIdForUpdate(meetupId).orElseThrow();
            if (locked.isCanceled() || !now.isBefore(locked.getMeetAt())) {
                continue; // 이미 모였거나 취소된 3교시의 기록은 그대로 둔다
            }
            // 모이기 전이면 성사·마감 뒤라도 자리를 비운다 (못 올 사람이 정원을 차지하지 않게). 성사 뒤 빠졌으면 연 사람에게 알린다
            leave(locked, member.getId(), now, !locked.isRecruitingAt(now));
        }
    }

    /** 연 사람 자리를 넘겨받을 원우: 가장 먼저 참여한, 지금 쓸 수 있는(탈퇴·정지 아닌) 원우. 없으면 null */
    private Member successor(Meetup meetup, Long hostId, Instant now) {
        return participations.findWithMember(meetup.getId()).stream()
                .map(com.anam3.meetup.Participation::getMember)
                .filter(m -> !m.getId().equals(hostId) && m.isActive() && !m.isSuspendedAt(now))
                .findFirst()
                .orElse(null);
    }

    /** 이 원우를 3교시에서 뺀다 (잠근 3교시). 정원이 찼다가 자리가 나면 기다리던 원우에게 알린다 */
    private void leave(Meetup locked, Long memberId, Instant now, boolean tellHost) {
        participations.findByMeetupIdAndMemberId(locked.getId(), memberId).ifPresent(p -> {
            boolean wasFull = locked.isFull();
            participations.delete(p);
            locked.removeParticipant();
            chat.left(locked, memberId);
            if (tellHost) {
                notifier.left(locked);
            }
            if (wasFull && locked.isJoinableAt(now)) {
                notifier.spotOpened(locked, waits.findMemberIds(locked.getId()));
            }
        });
    }

    private Member load(LoginMember viewer) {
        return members.findWithSchool(viewer.id())
                .orElseThrow(() -> ApiException.notFound("회원 정보를 찾을 수 없어요"));
    }
}
