package com.anam3.meetup;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.member.Member;
import com.anam3.member.MemberStatus;
import com.anam3.safety.MemberBlockRepository;

/**
 * 다시 모이기: 실제로 모인 지난 3교시를 다시 열면서 그때 함께한 원우를 골라 부른다.
 * 부른 원우에게는 새 3교시 알림 대신 "다시 모여요" 알림이 한 번 간다 (PushNotifier).
 * 안 온 원우 · 탈퇴 · 차단 관계 · 새 3교시를 볼 수 없는 원우는 조용히 빼고, 몇 명을 불렀는지는 돌려주지 않는다
 * (몇 명이 빠졌는지로 누가 안 온 원우로 찍혔는지 짐작할 수 있다).
 */
@Service
@Transactional
public class MeetupInviteService {

    /** 한 번에 부를 수 있는 원우 (3교시 최대 인원) */
    public static final int MAX_INVITES = 30;

    private final MeetupRepository meetups;
    private final ParticipationRepository participations;
    private final MeetupInviteRepository invites;
    private final MemberBlockRepository blocks;
    private final Clock clock;

    public MeetupInviteService(MeetupRepository meetups, ParticipationRepository participations,
            MeetupInviteRepository invites, MemberBlockRepository blocks, Clock clock) {
        this.meetups = meetups;
        this.participations = participations;
        this.invites = invites;
        this.blocks = blocks;
        this.clock = clock;
    }

    /** 다시 모일 지난 3교시: 실제로 모였고(성사 · 모임 시간 지남 · 취소 아님) 나도 안 빠지고 함께했어야 한다 */
    @Transactional(readOnly = true)
    public Meetup source(LoginMember viewer, Long fromId) {
        Instant now = clock.instant();
        Meetup source = meetups.findById(fromId).orElseThrow(MeetupInviteService::notAllowed);
        if (source.statusAt(now) != MeetupStatus.DONE) {
            throw notAllowed();
        }
        participations.findByMeetupIdAndMemberId(source.getId(), viewer.id())
                .filter(p -> !p.isNoShow())
                .orElseThrow(MeetupInviteService::notAllowed);
        return source;
    }

    /** 새 3교시에 부르기: 지난 3교시의 참여 번호(ref) 중 부를 수 있는 원우만 */
    public void invite(Meetup meetup, Member host, Meetup source, List<Long> refs) {
        if (refs == null || refs.isEmpty()) {
            return;
        }
        Set<Long> skip = new HashSet<>(blocks.findBlockedIds(host.getId()));
        skip.addAll(blocks.findBlockerIds(host.getId()));
        skip.add(host.getId());
        Set<Long> wanted = new HashSet<>(refs.stream().limit(MAX_INVITES).toList());
        Instant now = clock.instant();
        participations.findWithMember(source.getId()).stream()
                .filter(p -> wanted.contains(p.getId()))
                .filter(p -> !p.isNoShow())
                .map(Participation::getMember)
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE && !skip.contains(m.getId()))
                .filter(m -> meetup.isOpenTo(m.getSchool().getId(), m.getCohort(), m.graduateSchoolName()))
                .forEach(m -> invites.save(new MeetupInvite(meetup.getId(), m.getId(), now)));
    }

    private static ApiException notAllowed() {
        return ApiException.badRequest("REGROUP_NOT_ALLOWED", "함께 모였던 3교시에서만 다시 모일 수 있어요");
    }
}
