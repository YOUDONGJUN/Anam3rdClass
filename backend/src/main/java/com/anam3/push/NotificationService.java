package com.anam3.push;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.member.MemberRepository;
import com.anam3.member.MemberStatus;

/**
 * 알림함: 앱 푸시와 같은 알림을 한 사람 몫씩 남겨 웹에서도 본다.
 * 푸시를 보내는 트랜잭션 안에서 담으므로, 롤백된 일은 알림함에도 남지 않는다.
 */
@Service
public class NotificationService {

    /** 알림함에 보여 줄 최근 알림 수 */
    static final int LIST_SIZE = 50;
    /** 이보다 오래된 알림은 지운다 */
    static final Duration KEEP = Duration.ofDays(30);

    private final NotificationRepository notifications;
    private final MemberRepository members;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, MemberRepository members, Clock clock) {
        this.notifications = notifications;
        this.members = members;
        this.clock = clock;
    }

    public record NotificationView(Long id, PushType type, String title, String body, String path, Instant createdAt,
            boolean read) {
    }

    /** unreadCount: 종 숫자(톡 빼고) · unreadByCategory: 알림함 탭 숫자 (MEETUP · CHAT · NEWS) */
    public record NotificationList(List<NotificationView> items, long unreadCount,
            Map<PushType.Category, Long> unreadByCategory) {
    }

    public record UnreadCount(long count) {
    }

    /**
     * 이 회원들의 알림함에 담는다 (활동 중인 회원만). 같은 묶음(tag: 3교시 하나의 같은 종류 알림)이 이미 있으면
     * 새로 쌓지 않고 그 줄을 최신 내용으로 바꿔 안 읽음으로 맨 위에 올린다 — "성사까지 2명" 같은 지난 숫자가
     * 여러 줄 남지 않게. 예전에 쌓인 같은 묶음 줄이 더 있으면 지운다
     */
    @Transactional
    public void record(Collection<Long> memberIds, PushMessage message) {
        if (memberIds.isEmpty()) {
            return;
        }
        List<Long> active = notifications.findActiveMemberIds(Set.copyOf(memberIds), MemberStatus.ACTIVE);
        if (active.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        Set<Long> refreshed = new HashSet<>();
        if (message.tag() != null) {
            List<Notification> older = new ArrayList<>();
            for (Notification n : notifications.findByTag(active, message.tag())) {
                if (refreshed.add(n.getMemberId())) {
                    n.refresh(message, now);
                } else {
                    older.add(n);
                }
            }
            notifications.deleteAll(older);
        }
        notifications.saveAll(active.stream()
                .filter(id -> !refreshed.contains(id))
                .map(id -> new Notification(members.getReferenceById(id), message, now))
                .toList());
    }

    /** 내 알림함: 최근 50개와 안 읽은 수 */
    @Transactional(readOnly = true)
    public NotificationList list(LoginMember viewer) {
        List<NotificationView> items = notifications.findRecent(viewer.id(), PageRequest.of(0, LIST_SIZE)).stream()
                .map(n -> new NotificationView(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getPath(),
                        n.getCreatedAt(), n.isRead()))
                .toList();
        Map<PushType.Category, Long> byCategory = unreadByCategory(viewer.id());
        return new NotificationList(items, bellCount(byCategory), byCategory);
    }

    private Map<PushType.Category, Long> unreadByCategory(Long memberId) {
        Map<PushType.Category, Long> counts = new EnumMap<>(PushType.Category.class);
        for (PushType.Category c : PushType.Category.values()) {
            counts.put(c, 0L);
        }
        for (Object[] row : notifications.countUnreadByType(memberId)) {
            counts.merge(((PushType) row[0]).category(), (Long) row[1], Long::sum);
        }
        return counts;
    }

    /** 종 숫자: 톡은 세지 않는다 (대화마다 올라가면 성사 · 시간 변경 같은 알림이 묻힌다) */
    private static long bellCount(Map<PushType.Category, Long> byCategory) {
        return byCategory.get(PushType.Category.MEETUP) + byCategory.get(PushType.Category.NEWS);
    }

    /**
     * 톡방 새 메시지를 알림함에 (톡방마다 한 줄). 안 읽은 줄이 있으면 "새 메시지 N개"로 세어 맨 위에 올리고,
     * 읽은 줄이면 1부터 다시 센다
     */
    @Transactional
    public void recordChat(Collection<Long> memberIds, PushMessage message) {
        if (memberIds.isEmpty()) {
            return;
        }
        List<Long> active = notifications.findActiveMemberIds(Set.copyOf(memberIds), MemberStatus.ACTIVE);
        if (active.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        Set<Long> refreshed = new HashSet<>();
        List<Notification> older = new ArrayList<>();
        for (Notification n : notifications.findByTag(active, message.tag())) {
            if (refreshed.add(n.getMemberId())) {
                n.refreshChat(message, now);
            } else {
                older.add(n);
            }
        }
        notifications.deleteAll(older);
        notifications.saveAll(active.stream()
                .filter(id -> !refreshed.contains(id))
                .map(id -> new Notification(members.getReferenceById(id), message, now))
                .toList());
    }

    /** 톡방에 들어갔다: 그 톡방 줄 · 나를 부른 줄을 읽음으로 */
    @Transactional
    public void readChat(Long memberId, Long meetupId) {
        notifications.markReadByPath(memberId, "/meetups/" + meetupId + "/chat", clock.instant());
    }

    /** 메뉴의 종 아이콘 숫자 */
    @Transactional(readOnly = true)
    public UnreadCount unreadCount(LoginMember viewer) {
        return new UnreadCount(bellCount(unreadByCategory(viewer.id())));
    }

    /**
     * 알림함을 열어 봤다: 화면에 보인 알림까지 읽음 (upTo = 받은 목록의 가장 최근 시각).
     * 목록을 받은 뒤에 온 알림은 안 읽은 채로 둔다. upTo 가 없으면 모두 읽음
     */
    @Transactional
    public void readAll(LoginMember viewer, Instant upTo, String category) {
        Instant now = clock.instant();
        Instant until = upTo == null ? now : upTo;
        if ("ALL".equals(category)) {
            notifications.markReadUpTo(viewer.id(), until, now);
            return;
        }
        // 없으면 (알림함을 열었다): 톡은 빼고 — 톡은 톡방에 들어가거나 톡 탭에서 모두 읽음
        EnumSet<PushType> types = EnumSet.noneOf(PushType.class);
        for (PushType t : PushType.values()) {
            boolean match = category == null ? t.category() != PushType.Category.CHAT : t.category().name().equals(category);
            if (match) {
                types.add(t);
            }
        }
        if (!types.isEmpty()) {
            notifications.markReadUpTo(viewer.id(), until, now, types);
        }
    }

    /** 탈퇴: 이 사람의 알림을 모두 지운다 */
    @Transactional
    public void forget(Long memberId) {
        notifications.deleteAllOfMember(memberId);
    }

    /** 3교시를 지웠다: 그 3교시로 가는 알림을 지운다 (눌러도 열 화면이 없다) */
    @Transactional
    public void forgetMeetup(Long meetupId) {
        notifications.deleteByPath("/meetups/" + meetupId);
    }

    /** 30일 지난 알림을 지운다 (하루 한 번). 지운 수를 돌려준다 */
    @Transactional
    public int purgeOld() {
        return notifications.deleteOlderThan(clock.instant().minus(KEEP));
    }
}
