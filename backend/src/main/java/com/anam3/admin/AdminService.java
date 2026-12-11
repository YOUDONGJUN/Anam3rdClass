package com.anam3.admin;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.admin.AdminDtos.AdminActionView;
import com.anam3.admin.AdminDtos.AdminMemberView;
import com.anam3.admin.AdminDtos.StatsView;
import com.anam3.auth.AuthDtos.ProfileRequest;
import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.common.Emails;
import com.anam3.meetup.MeetupRepository;
import com.anam3.member.AccountService;
import com.anam3.member.Member;
import com.anam3.member.MemberRepository;
import com.anam3.member.MemberRole;
import com.anam3.member.MemberStatus;
import com.anam3.notice.NoticeRepository;
import com.anam3.safety.Report;
import com.anam3.safety.ReportService;
import com.anam3.sanction.MemberSanction;
import com.anam3.sanction.SanctionDtos.SanctionView;
import com.anam3.sanction.SanctionDtos.WarnRequest;
import com.anam3.sanction.SanctionDtos.WarnResult;
import com.anam3.sanction.SanctionService;
import com.anam3.school.Department;
import com.anam3.school.School;
import com.anam3.school.SchoolService;

/**
 * 원우 관리.
 * <ul>
 *   <li>교수: 자기 학교 원우(일반 회원)만 보고 차단·해제·프로필 수정</li>
 *   <li>대학원장: 모든 학교 누구나 + 교수 임명·해임, 예전 회원 이메일 지정</li>
 *   <li>대학원장은 아무도 차단하거나 직책을 바꿀 수 없다. 탈퇴한 원우는 관리할 것이 없다</li>
 * </ul>
 */
@Service
@Transactional
public class AdminService {

    private final MemberRepository members;
    private final MeetupRepository meetups;
    private final NoticeRepository notices;
    private final SchoolService schoolService;
    private final ReportService reportService;
    private final AccountService accountService;
    private final AdminActionLog actionLog;
    private final SanctionService sanctionService;
    private final com.anam3.meetup.ParticipationRepository participations;
    private final com.anam3.meetup.MeetupKickRepository kicks;
    private final com.anam3.meetup.MeetupLeaveRepository leaves;
    private final com.anam3.feedback.NoShowMarkRepository noShowMarks;
    private final Clock clock;

    /** 원우 활동을 세는 기간 */
    static final int ACTIVITY_DAYS = 90;
    /** 성사 뒤 나간 기록은 30일만 둔다 (MeetupService.LEAVE_WINDOW) */
    static final int LEAVE_DAYS = 30;

    public AdminService(MemberRepository members, MeetupRepository meetups, NoticeRepository notices,
            SchoolService schoolService, ReportService reportService, AccountService accountService,
            AdminActionLog actionLog, SanctionService sanctionService,
            com.anam3.meetup.ParticipationRepository participations, com.anam3.meetup.MeetupKickRepository kicks,
            com.anam3.meetup.MeetupLeaveRepository leaves, com.anam3.feedback.NoShowMarkRepository noShowMarks,
            Clock clock) {
        this.participations = participations;
        this.kicks = kicks;
        this.leaves = leaves;
        this.noShowMarks = noShowMarks;
        this.members = members;
        this.meetups = meetups;
        this.notices = notices;
        this.schoolService = schoolService;
        this.reportService = reportService;
        this.accountService = accountService;
        this.actionLog = actionLog;
        this.sanctionService = sanctionService;
        this.clock = clock;
    }

    /** 관리 화면 '기록' (대학원장 전용) */
    @Transactional(readOnly = true)
    public List<AdminActionView> actions() {
        return actionLog.recent();
    }

    /** 원우 그리드 전체 (교수는 자기 학교만). 수백 명 규모라 거르기·정렬·통계는 화면에서 한다 */
    @Transactional(readOnly = true)
    public List<AdminMemberView> members(LoginMember viewer) {
        List<Member> found = viewer.isOwner() ? members.findAllForAdmin() : members.findAllForAdmin(viewer.schoolId());
        var strikes = sanctionService.strikes(found.stream().map(Member::getId).toList());
        var now = clock.instant();
        return found.stream()
                .map(m -> AdminMemberView.from(m, viewer.isOwner(), strikes.getOrDefault(m.getId(), 0), now))
                .toList();
    }

    public AdminMemberView ban(LoginMember viewer, Long memberId) {
        Member member = load(memberId);
        if (member.isOwner()) {
            throw ApiException.badRequest("CANNOT_BAN_OWNER", "대학원장은 차단할 수 없어요");
        }
        requireManageable(viewer, member);
        if (member.getStatus() == MemberStatus.BANNED) {
            return view(viewer, member);
        }
        boolean wasManager = member.getRole() == MemberRole.MANAGER;
        member.ban();
        // 이용이 막히면 로그인할 수 없으니, 그 사람이 연 3교시는 취소하고 모집 중인 3교시에서는 뺀다
        accountService.releaseOpenMeetups(member, clock.instant());
        sanctionService.recordBan(members.getReferenceById(viewer.id()), member);
        actionLog.record(viewer, AdminAction.Type.BAN, member, null, wasManager ? "교수 직책도 풀림" : null);
        return view(viewer, member);
    }

    /**
     * 경고 주기: 쌓인 수에 따라 1번째 경고 · 2번째 7일 정지 · 3번째 30일 정지 · 4번째 영구 정지.
     * 신고를 보고 줬으면 그 신고도 처리 완료로 바꾼다 (신고한 원우에게 "처리했어요")
     */
    public WarnResult warn(LoginMember viewer, Long memberId, WarnRequest req) {
        Member member = load(memberId);
        if (member.isOwner()) {
            throw ApiException.badRequest("CANNOT_BAN_OWNER", "대학원장에게는 경고할 수 없어요");
        }
        requireManageable(viewer, member);
        Report report = req.reportId() == null ? null : reportService.manageable(viewer, req.reportId());
        if (report != null && (report.getMember() == null || !report.getMember().getId().equals(memberId))) {
            throw ApiException.badRequest("REPORT_MISMATCH", "이 신고의 대상이 아니에요");
        }
        MemberSanction sanction = sanctionService.warn(members.getReferenceById(viewer.id()), member, req.reason(),
                req.note(), report);
        int strike = sanctionService.strikes(memberId);
        actionLog.record(viewer, AdminAction.Type.WARN, member, report == null ? null : idOfMeetup(report),
                strike + "번째 · " + sanction.getKind().label() + " · " + req.reason().label());
        if (report != null && report.getStatus() == Report.Status.OPEN) {
            reportService.resolve(viewer, report.getId(), true);
        }
        return new WarnResult(sanction.getKind(), sanction.getKind().label(), strike, sanction.getEndsAt());
    }

    /** 한 원우의 제재 기록 (교수는 자기 학교 원우만) */
    @Transactional(readOnly = true)
    public List<SanctionView> sanctions(LoginMember viewer, Long memberId) {
        Member member = load(memberId);
        if (!viewer.isOwner() && !member.isSameSchool(viewer.schoolId())) {
            throw ApiException.forbidden("우리 학교 원우만 볼 수 있어요");
        }
        return sanctionService.history(memberId);
    }

    /** 한 원우의 최근 활동 (신고를 판단할 근거). 볼 수 있는 사람은 제재 기록과 같다 */
    @Transactional(readOnly = true)
    public AdminDtos.MemberActivityView activity(LoginMember viewer, Long memberId) {
        Member member = load(memberId);
        if (!viewer.isOwner() && !member.isSameSchool(viewer.schoolId())) {
            throw ApiException.forbidden("우리 학교 원우만 볼 수 있어요");
        }
        Instant now = clock.instant();
        Instant since = now.minus(java.time.Duration.ofDays(ACTIVITY_DAYS));
        return new AdminDtos.MemberActivityView(ACTIVITY_DAYS, meetups.countHostedSince(memberId, since, false),
                meetups.countHostedSince(memberId, since, true), participations.countJoinedSince(memberId, since),
                kicks.countSince(memberId, since), participations.countNoShowsSince(memberId, since),
                noShowMarks.countMarkedMeetups(memberId, since), LEAVE_DAYS,
                leaves.countSince(memberId, now.minus(java.time.Duration.ofDays(LEAVE_DAYS))));
    }

    /** 잘못 준 경고 취소: 단계에서 빠지고, 이 경고로 걸린 정지는 풀린다 */
    public List<SanctionView> revokeSanction(LoginMember viewer, Long sanctionId) {
        MemberSanction sanction = sanctionService.find(sanctionId)
                .orElseThrow(() -> ApiException.notFound("경고를 찾을 수 없어요"));
        Member member = load(sanction.getMember().getId());
        requireManageable(viewer, member);
        if (!sanction.isRevoked()) {
            sanctionService.revoke(members.getReferenceById(viewer.id()), sanction);
            actionLog.record(viewer, AdminAction.Type.REVOKE_SANCTION, member, null,
                    sanction.getKind().label() + " · " + sanction.getReason().label());
        }
        return sanctionService.history(member.getId());
    }

    private static Long idOfMeetup(Report report) {
        return report.getMeetup() == null ? null : report.getMeetup().getId();
    }

    public AdminMemberView unban(LoginMember viewer, Long memberId) {
        Member member = load(memberId);
        requireManageable(viewer, member);
        // 영구 정지·기간 정지를 지금 푼다 (경고 기록은 남는다 — 단계에서 빼려면 그 경고를 취소한다)
        boolean suspended = member.isSuspendedAt(clock.instant());
        if (member.getStatus() == MemberStatus.BANNED || suspended) {
            member.unban();
            member.changeSuspension(null);
            actionLog.record(viewer, AdminAction.Type.UNBAN, member, null, suspended ? "기간 정지" : null);
        }
        return view(viewer, member);
    }

    /** 이름·기수·학과 고치기 (원우는 본인이 못 바꾸고 요청한다). 학과는 그 원우 학교의 학과만 */
    public AdminMemberView updateProfile(LoginMember viewer, Long memberId, ProfileRequest req) {
        Member member = load(memberId);
        requireManageable(viewer, member);
        School school = member.getSchool();
        Department department = schoolService.requireDepartment(school, req.departmentId(), member.getDepartment());
        schoolService.checkCohort(department, req.cohort());
        String changes = profileChanges(member, req.name().strip(), req.cohort(), department);
        member.updateProfile(req.name().strip(), req.cohort(), department);
        if (changes != null) {
            actionLog.record(viewer, AdminAction.Type.EDIT_PROFILE, member, null, changes);
        }
        return view(viewer, member);
    }

    /** 기록에 남길 바뀐 것 (이름은 바뀌었다는 것만 — 이름 자체는 적지 않는다). 바뀐 게 없으면 null */
    static String profileChanges(Member member, String name, int cohort, Department department) {
        List<String> changes = new ArrayList<>();
        if (!member.getName().equals(name)) {
            changes.add("이름");
        }
        if (member.getCohort() != cohort) {
            changes.add("기수 " + member.cohortLabel() + " → " + cohort + "기");
        }
        if (!member.sameDepartment(department)) {
            changes.add("학과 " + shortLabel(member.getDepartment()) + " → " + shortLabel(department));
        }
        return changes.isEmpty() ? null : String.join(" · ", changes);
    }

    private static String shortLabel(Department department) {
        return department == null ? "없음" : department.getShortName();
    }

    /**
     * 대학원장 전용: 원우를 탈퇴시킨다 (본인 탈퇴와 같다 — 이름·이메일·카카오 연결을 지우고 "탈퇴한 원우"로 남는다.
     * 연 3교시는 취소, 모집 중인 3교시에서는 빠진다). 같은 학교 이메일로 다시 가입할 수 있다.
     */
    public AdminMemberView withdraw(LoginMember viewer, Long memberId) {
        Member member = load(memberId);
        accountService.withdraw(member);
        actionLog.record(viewer, AdminAction.Type.WITHDRAW, member, null, null);
        return view(viewer, member);
    }

    /** 대학원장 전용: 교수 임명(MANAGER)·해임(USER). 교수는 자기 학교 원우만 관리한다 */
    public AdminMemberView changeRole(LoginMember viewer, Long memberId, MemberRole role) {
        Member member = load(memberId);
        if (role == MemberRole.OWNER) {
            throw ApiException.badRequest("INVALID_ROLE", "대학원장은 넘길 수 없어요. 교수 임명·해임만 할 수 있어요");
        }
        if (member.isOwner()) {
            throw ApiException.badRequest("CANNOT_CHANGE_OWNER", "대학원장의 직책은 바꿀 수 없어요");
        }
        requireNotWithdrawn(member);
        if (role == MemberRole.MANAGER && !member.isActive()) {
            throw ApiException.badRequest("BANNED_MEMBER", "차단된 원우는 교수로 임명할 수 없어요");
        }
        if (member.getRole() != role) {
            member.changeRole(role);
            actionLog.record(viewer, role == MemberRole.MANAGER ? AdminAction.Type.APPOINT : AdminAction.Type.DISMISS,
                    member, null, null);
        }
        return view(viewer, member);
    }

    /**
     * 대학원장 전용: 아직 카카오로 로그인하지 않은 예전 회원에게 학교 이메일을 넣어 둔다.
     * 본인이 카카오로 로그인해 그 이메일을 인증하면 이 계정으로 이어진다.
     */
    public AdminMemberView assignEmail(LoginMember viewer, Long memberId, String rawEmail) {
        Member member = load(memberId);
        requireNotWithdrawn(member);
        if (member.getKakaoId() != null || member.hasEmailPassword()) {
            throw ApiException.badRequest("ALREADY_LINKED", "이미 로그인하는 원우예요. 이메일은 본인 인증으로만 바뀌어요");
        }
        String email = Emails.normalize(rawEmail);
        School school = schoolService.requireForEmail(email);
        members.findByEmail(email)
                .filter(other -> !other.getId().equals(member.getId()))
                .ifPresent(other -> {
                    throw ApiException.conflict("DUPLICATE_EMAIL", "이미 다른 원우가 쓰는 학교 이메일이에요");
                });
        member.assignEmail(email, school);
        // 이메일 주소는 남기지 않는다 (어느 학교 도메인인지만)
        actionLog.record(viewer, AdminAction.Type.ASSIGN_EMAIL, member, null, email.substring(email.indexOf('@')));
        return view(viewer, member);
    }

    /** 현황: 대학원장은 모든 학교, 교수는 자기 학교 */
    @Transactional(readOnly = true)
    public StatsView stats(LoginMember viewer) {
        long openReports = reportService.openCount(viewer);
        if (viewer.isOwner()) {
            return new StatsView(members.countByStatusNot(MemberStatus.WITHDRAWN), meetups.count(),
                    meetups.countConfirmed(), notices.count(), openReports);
        }
        Long schoolId = viewer.schoolId();
        return new StatsView(members.countBySchoolIdAndStatusNot(schoolId, MemberStatus.WITHDRAWN),
                meetups.countBySchoolId(schoolId), meetups.countConfirmed(schoolId), notices.countBySchoolId(schoolId),
                openReports);
    }

    /** 교수는 자기 학교 원우만 관리한다. 교수·대학원장 계정은 대학원장만 */
    private static void requireManageable(LoginMember viewer, Member target) {
        requireNotWithdrawn(target);
        if (viewer.isOwner()) {
            return;
        }
        if (!target.isSameSchool(viewer.schoolId())) {
            throw ApiException.forbidden("우리 학교 원우만 관리할 수 있어요");
        }
        if (target.isStaff()) {
            throw ApiException.forbidden("교수·대학원장 계정은 대학원장만 관리할 수 있어요");
        }
    }

    private static void requireNotWithdrawn(Member member) {
        if (member.isWithdrawn()) {
            throw ApiException.badRequest("WITHDRAWN", "탈퇴한 원우예요");
        }
    }

    private AdminMemberView view(LoginMember viewer, Member member) {
        return AdminMemberView.from(member, viewer.isOwner(), sanctionService.strikes(member.getId()), clock.instant());
    }

    private Member load(Long memberId) {
        return members.findWithSchool(memberId).orElseThrow(() -> ApiException.notFound("원우를 찾을 수 없어요"));
    }
}
