package com.anam3.push;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.member.Member;
import com.anam3.member.MemberRepository;
import com.anam3.member.MemberResponse;
import com.anam3.member.MemberStatus;
import com.anam3.push.web.WebPushSender;
import com.anam3.push.web.WebSubscription;

/**
 * 앱 푸시: 기기 등록, 받을 알림 종류, 보내기.
 * 보내기는 지금 트랜잭션이 커밋된 뒤에 요청 스레드 밖(PushDispatcher)에서 한다 — 롤백된 일은 알리지 않고, 화면은 기다리지 않는다.
 */
@Service
public class PushService {

    /** 한 사람이 알림 받는 기기 수 (넘으면 오래 안 연 기기부터 뺀다) */
    static final int MAX_DEVICES_PER_MEMBER = 5;

    private final PushDeviceRepository devices;
    private final MemberRepository members;
    private final PushSender sender;
    private final IosPushSender iosSender;
    private final WebPushSender webSender;
    private final PushDispatcher dispatcher;
    private final NotificationService notifications;
    private final MeetupAlertFilterRepository alertFilters;
    private final TransactionTemplate newTx;
    private final Clock clock;

    public PushService(PushDeviceRepository devices, MemberRepository members, PushSender sender,
            IosPushSender iosSender, WebPushSender webSender, PushDispatcher dispatcher, NotificationService notifications,
            MeetupAlertFilterRepository alertFilters, PlatformTransactionManager transactionManager, Clock clock) {
        this.devices = devices;
        this.members = members;
        this.sender = sender;
        this.iosSender = iosSender;
        this.webSender = webSender;
        this.dispatcher = dispatcher;
        this.notifications = notifications;
        this.alertFilters = alertFilters;
        this.newTx = new TransactionTemplate(transactionManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /** 앱을 열 때마다 이 기기 토큰을 알려 준다. 다른 사람이 쓰던 폰이면 이제 내 것 */
    @Transactional
    public void register(LoginMember viewer, String token, String platform) {
        Instant now = clock.instant();
        Member member = members.getReferenceById(viewer.id());
        devices.findByToken(token).ifPresentOrElse(
                device -> device.seen(member, platform, now),
                () -> devices.save(new PushDevice(member, token, platform, now)));
        trim(viewer.id());
    }

    /** 브라우저가 웹 푸시를 구독함 (이 브라우저로 내 알림을 보내 주세요). 알려진 푸시 서비스 주소만 받는다 */
    @Transactional
    public void registerWeb(LoginMember viewer, String endpoint, String p256dh, String auth) {
        if (!WebSubscription.isValid(endpoint, p256dh, auth)) {
            throw ApiException.badRequest("WEB_PUSH_INVALID", "이 브라우저에서는 알림을 켤 수 없어요");
        }
        Instant now = clock.instant();
        Member member = members.getReferenceById(viewer.id());
        String url = endpoint.strip();
        devices.findByToken(url).ifPresentOrElse(
                device -> device.seenWeb(member, p256dh.strip(), auth.strip(), now),
                () -> devices.save(PushDevice.web(member, url, p256dh.strip(), auth.strip(), now)));
        trim(viewer.id());
    }

    /** 브라우저 구독에 쓰는 서버 공개 키 */
    public String webPublicKey() {
        return webSender.publicKey();
    }

    /** 다른 기기에서 모두 로그아웃: 이 기기(keepToken) 말고는 알림을 보내지 않는다 */
    @Transactional
    public void forgetOtherDevices(Long memberId, String keepToken) {
        if (keepToken == null || keepToken.isBlank()) {
            devices.deleteAllOfMember(memberId);
        } else {
            devices.deleteOthersOfMember(memberId, keepToken.strip());
        }
    }

    private void trim(Long memberId) {
        devices.flush();
        List<PushDevice> mine = devices.findAllOfMember(memberId);
        if (mine.size() > MAX_DEVICES_PER_MEMBER) {
            devices.deleteAll(mine.subList(MAX_DEVICES_PER_MEMBER, mine.size()));
        }
    }

    /** 로그아웃한 기기: 더는 보내지 않는다 (로그인이 이미 풀렸어도 토큰만으로 지울 수 있다) */
    @Transactional
    public void unregister(String token) {
        devices.deleteByToken(token);
    }

    /** 끌 알림 종류를 통째로 바꾼다 */
    @Transactional
    public MemberResponse changeSettings(LoginMember viewer, Collection<PushType> off) {
        Member member = members.findWithSchool(viewer.id())
                .orElseThrow(() -> ApiException.notFound("회원 정보를 찾을 수 없어요"));
        member.changePushOff(off);
        return MemberResponse.from(member);
    }

    /** 탈퇴: 이 사람의 기기와 알림함, 원하는 3교시만 알림 거르기를 모두 지운다 */
    @Transactional
    public void forget(Long memberId) {
        devices.deleteAllOfMember(memberId);
        notifications.forget(memberId);
        alertFilters.deleteById(memberId);
    }

    /**
     * 이 회원들에게 (활동 중이고 이 종류를 끄지 않은 사람만).
     * 알림함에도 담는다 — 기기가 없는 웹 사용자도, 이 종류의 푸시를 끈 사람도 알림함에서는 본다
     */
    public Set<Long> send(Collection<Long> memberIds, PushMessage message) {
        if (memberIds.isEmpty()) {
            return Set.of();
        }
        notifications.record(memberIds, message);
        return deliver(devices.findTargets(memberIds, MemberStatus.ACTIVE), message, Set.of());
    }

    /** 폰 알림만 (알림함에는 담지 않는다 — 톡 메시지처럼 자주 오는 것) */
    public void sendPushOnly(Collection<Long> memberIds, PushMessage message) {
        if (memberIds.isEmpty()) {
            return;
        }
        deliver(devices.findTargets(memberIds, MemberStatus.ACTIVE), message, Set.of());
    }

    /** 한 학교 원우 모두에게 (schoolId 가 null 이면 다섯 학교 모두). except 는 빼고 */
    public void broadcast(Long schoolId, PushMessage message, Set<Long> except) {
        List<PushTarget> targets = schoolId == null
                ? devices.findAllTargets(MemberStatus.ACTIVE)
                : devices.findSchoolTargets(schoolId, MemberStatus.ACTIVE);
        deliver(targets, message, except);
    }

    /** 한 학교 한 대학원 한 기수 원우 모두에게 (대학원이 null 이면 예전 3교시 — 그 학교 그 기수 모두). except 는 빼고 */
    public void broadcastCohort(Long schoolId, int cohort, String graduateSchool, PushMessage message,
            Set<Long> except) {
        deliver(devices.findCohortTargets(schoolId, cohort, graduateSchool, MemberStatus.ACTIVE), message, except);
    }

    /** 보낼 기기가 있어 이 알림을 받는 회원들을 돌려준다 */
    private Set<Long> deliver(List<PushTarget> targets, PushMessage message, Set<Long> except) {
        Set<String> seen = new HashSet<>();
        List<PushTarget> to = targets.stream()
                .filter(t -> !except.contains(t.memberId()))
                .filter(t -> !PushType.parseList(t.pushOff()).contains(message.type()))
                .filter(t -> seen.add(t.token()))
                .toList();
        if (to.isEmpty()) {
            return Set.of();
        }
        Runnable task = () -> sendAll(to, message);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatcher.dispatch(task);
                }
            });
        } else {
            dispatcher.dispatch(task);
        }
        Set<Long> receivers = new HashSet<>();
        to.forEach(t -> receivers.add(t.memberId()));
        return receivers;
    }

    private void sendAll(List<PushTarget> targets, PushMessage message) {
        List<String> invalid = new ArrayList<>();
        for (PushTarget target : targets) {
            PushSender.Result result;
            if (target.isWeb()) {
                result = webSender.send(target.webSubscription(), message);
            } else if (target.isIos()) {
                result = iosSender.send(target.token(), message); // APNs 기기 토큰
            } else {
                result = sender.send(target.token(), message); // Firebase 토큰
            }
            if (result == PushSender.Result.INVALID_TOKEN) {
                invalid.add(target.token());
            }
        }
        if (!invalid.isEmpty()) {
            newTx.executeWithoutResult(status -> invalid.forEach(devices::deleteByToken));
        }
    }
}
