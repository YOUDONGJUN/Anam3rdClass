package com.anam3.chat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.anam3.auth.LoginMember;
import com.anam3.chat.ChatDtos.ChatPage;
import com.anam3.chat.ChatDtos.ChatUpdates;
import com.anam3.chat.ChatDtos.MessageView;
import com.anam3.chat.ChatDtos.PhotoView;
import com.anam3.chat.ChatDtos.PinResult;
import com.anam3.chat.ChatDtos.QuoteView;
import com.anam3.chat.ChatDtos.ReactionView;
import com.anam3.chat.ChatDtos.RoomList;
import com.anam3.chat.ChatDtos.RoomView;
import com.anam3.chat.ChatDtos.SendRequest;
import com.anam3.chat.ChatDtos.UploadTicket;
import com.anam3.common.ApiException;
import com.anam3.common.NameMasker;
import com.anam3.common.RateLimiter;
import com.anam3.common.RateLimits;
import com.anam3.live.LiveHub;
import com.anam3.meetup.Meetup;
import com.anam3.meetup.MeetupMapper;
import com.anam3.meetup.MeetupRepository;
import com.anam3.push.NotificationService;
import com.anam3.meetup.Participation;
import com.anam3.meetup.ParticipationRepository;
import com.anam3.member.Member;
import com.anam3.member.MemberRepository;
import com.anam3.push.PushMessage;
import com.anam3.push.PushService;
import com.anam3.push.PushType;
import com.anam3.push.QuietHours;
import com.anam3.safety.MemberBlockRepository;
import com.anam3.storage.PhotoKeys;
import com.anam3.storage.PhotoLimits;
import com.anam3.storage.PhotoStorage;
import com.anam3.storage.PhotoUploads;

/**
 * 3교시 톡방. 지금 함께하는 원우(연 사람 포함)만 들어온다 — 나가거나 내보내지면 더는 못 본다.
 * 이름은 3교시 공개 규칙을 따른다 (성사 전에는 서로 가려진 이름, 성사되면 실명).
 * 취소된 3교시 톡방, 모이지 못하고 모임 시간이 지난(무산) 톡방, 모인 지 7일이 지난 톡방은 읽기만 된다.
 * <p>
 * 새 메시지는 열린 화면에 실시간으로 알리고(LiveHub), 톡방을 보고 있지 않은 원우에게만 폰 알림을 보낸다.
 * 답장 · 공감 · 톡방 공지(연 사람이 메시지 하나를 위에 올린다)도 있다. 공감·공지가 바뀌면 "chat-change" 로 알린다.
 * 톡 알림은 알림함에 쌓지 않는다 (안 읽은 수는 톡방 목록에서 본다).
 */
@Service
@Transactional
public class ChatService {

    static final int PAGE = 50;
    private static final int UPDATES_MAX = 200;
    private static final int ROOMS_MAX = 50;
    /** 모임 즈음(3시간 전 ~ 6시간 뒤)에는 밤이어도 톡 알림을 보낸다 — 술자리는 밤에 열린다 */
    private static final Duration NIGHT_BEFORE = Duration.ofHours(3);
    private static final Duration NIGHT_AFTER = Duration.ofHours(6);
    private static final Duration KEEP = Duration.ofDays(PhotoLimits.CHAT_KEEP_DAYS);
    /** 모인 3교시 톡방은 모임 시간부터 이만큼 지나면 읽기만 된다 (정산·추억 이야기를 할 만큼) */
    static final Duration WRITE_AFTER = Duration.ofDays(7);
    /** 2차 카드: 성사돼서 모인 3교시가 모임 시간부터 8시간 동안 */
    static final Duration AFTER_WINDOW = Duration.ofHours(8);
    static final String AFTER_QUESTION = "2차 갈 사람?";

    private final ChatMessageRepository messages;
    private final ChatStateRepository states;
    private final ChatReactionRepository reactions;
    private final MeetupRepository meetups;
    private final ParticipationRepository participations;
    private final MemberRepository members;
    private final MemberBlockRepository blocks;
    private final MeetupMapper mapper;
    private final PhotoStorage storage;
    private final PhotoUploads photoUploads;
    private final ChatPolls polls;
    private final LiveHub live;
    private final PushService push;
    private final NotificationService notifications;
    private final LinkPreviews linkPreviews;
    private final Clock clock;
    private final RateLimiter sendLimit;
    private final RateLimiter pushLimit;
    private final RateLimiter reactLimit;
    private final RateLimiter mentionLimit;

    public ChatService(ChatMessageRepository messages, ChatStateRepository states, ChatReactionRepository reactions,
            MeetupRepository meetups, ParticipationRepository participations, MemberRepository members,
            MemberBlockRepository blocks, MeetupMapper mapper, PhotoStorage storage, PhotoUploads photoUploads,
            ChatPolls polls, LiveHub live, PushService push, NotificationService notifications,
            LinkPreviews linkPreviews, Clock clock, RateLimits limits) {
        this.notifications = notifications;
        this.linkPreviews = linkPreviews;
        this.photoUploads = photoUploads;
        this.polls = polls;
        this.messages = messages;
        this.states = states;
        this.reactions = reactions;
        this.meetups = meetups;
        this.participations = participations;
        this.members = members;
        this.blocks = blocks;
        this.mapper = mapper;
        this.storage = storage;
        this.live = live;
        this.push = push;
        this.clock = clock;
        // 1분에 30개까지 (붙여넣기 도배 방지)
        this.sendLimit = limits.create(30, Duration.ofMinutes(1));
        // 같은 톡방 알림은 한 사람에게 30초에 한 번 (몰아서 와도 폰이 계속 울리지 않게)
        this.pushLimit = limits.create(1, Duration.ofSeconds(30));
        // 공감은 1분에 60번까지 (눌렀다 뗐다 도배 방지)
        this.reactLimit = limits.create(60, Duration.ofMinutes(1));
        // 같은 원우가 같은 원우를 부르는 알림은 10분에 한 번
        this.mentionLimit = limits.create(1, Duration.ofMinutes(10));
    }

    /** 톡방에 들어갈 수 있는 3교시와 지금 함께하는 사람들 (now: 톡방을 연 때) */
    private record Room(Meetup meetup, List<Participation> people, Instant now) {

        Set<Long> memberIds() {
            return people.stream().map(p -> p.getMember().getId()).collect(Collectors.toSet());
        }

        Map<Long, Long> refs() {
            Map<Long, Long> refs = new HashMap<>();
            people.forEach(p -> refs.put(p.getMember().getId(), p.getId()));
            return refs;
        }

        /**
         * 글을 쓸 수 있는지: 취소되지 않았고, 모임 전이거나(무산돼도 모임 전이면 되살릴 수 있어 이야기한다)
         * 성사돼서 모인 지 7일 안. 그 밖에는 읽기만 된다 (끝난 톡방에서 알림이 계속 울리지 않게)
         */
        boolean canWrite() {
            if (meetup.isCanceled()) {
                return false;
            }
            if (now.isBefore(meetup.getMeetAt())) {
                return true;
            }
            return meetup.isReached() && now.isBefore(meetup.getMeetAt().plus(WRITE_AFTER));
        }
    }

    private Room room(LoginMember viewer, Long meetupId) {
        Meetup meetup = meetups.findWithHost(meetupId)
                .orElseThrow(() -> ApiException.notFound("3교시를 찾을 수 없어요"));
        List<Participation> people = participations.findWithMember(meetupId);
        if (people.stream().noneMatch(p -> p.getMember().getId().equals(viewer.id()))) {
            throw ApiException.forbidden("함께하는 원우만 톡방에 들어갈 수 있어요");
        }
        return new Room(meetup, people, clock.instant());
    }

    // ---------- 보기 ----------

    /** 가장 최근 50개, 또는 before 보다 오래된 50개 */
    @Transactional(readOnly = true)
    public ChatPage page(LoginMember viewer, Long meetupId, Long before) {
        Room room = room(viewer, meetupId);
        Instant now = clock.instant();
        PageRequest limit = PageRequest.of(0, PAGE + 1);
        List<ChatMessage> found = new ArrayList<>(before == null
                ? messages.findLatest(meetupId, limit)
                : messages.findBefore(meetupId, before, limit));
        boolean hasMore = found.size() > PAGE;
        if (hasMore) {
            found = found.subList(0, PAGE);
        }
        Collections.reverse(found);
        ChatState state = states.find(meetupId, viewer.id()).orElse(null);
        Meetup m = room.meetup();
        return new ChatPage(m.getId(), m.getTitle(), m.statusAt(now), m.getMeetAt(), room.people().size(),
                m.isFederated(), views(found, room, viewer, now), hasMore, room.canWrite(),
                state == null ? 0 : state.getLastReadId(), state != null && state.isMuted(),
                PhotoLimits.CHAT_KEEP_DAYS, photosLeftToday(viewer.id(), now), reads(room, viewer),
                pinned(room, viewer), room.canWrite() && m.isHostedBy(viewer.id()), canStartAfter(room, now),
                (m.isHostedBy(viewer.id()) || viewer.isOwner()) && m.isOpenAt(now));
    }

    /** after 다음에 온 메시지 (실시간 알림을 받거나 화면으로 돌아왔을 때) */
    @Transactional(readOnly = true)
    public ChatUpdates updates(LoginMember viewer, Long meetupId, Long after) {
        Room room = room(viewer, meetupId);
        List<ChatMessage> found = messages.findAfter(meetupId, after, PageRequest.of(0, UPDATES_MAX));
        return new ChatUpdates(views(found, room, viewer, clock.instant()), reads(room, viewer), pinned(room, viewer));
    }

    /** 메시지 하나 (공감이 바뀌었다는 실시간 알림을 받았을 때) */
    @Transactional(readOnly = true)
    public MessageView message(LoginMember viewer, Long meetupId, Long messageId) {
        Room room = room(viewer, meetupId);
        return views(List.of(messageIn(meetupId, messageId)), room, viewer, clock.instant()).getFirst();
    }

    /** 나 말고 함께하는 원우들이 각자 마지막으로 읽은 메시지 번호 (톡방을 아직 안 연 원우는 0) */
    private List<Long> reads(Room room, LoginMember viewer) {
        Map<Long, Long> readIds = new HashMap<>();
        states.findReadIds(room.meetup().getId()).forEach(r -> readIds.put((Long) r[0], (Long) r[1]));
        return room.memberIds().stream()
                .filter(id -> !id.equals(viewer.id()))
                .map(id -> readIds.getOrDefault(id, 0L))
                .sorted()
                .toList();
    }

    private List<MessageView> views(List<ChatMessage> list, Room room, LoginMember viewer, Instant now) {
        if (list.isEmpty()) {
            return List.of();
        }
        List<Long> ids = list.stream().map(ChatMessage::getId).toList();
        Map<Long, List<ChatPhoto>> photos = messages.findPhotos(ids)
                .stream().collect(Collectors.groupingBy(ChatPhoto::getMessageId));
        Set<Long> hidden = blocks.findBlockedIds(viewer.id());
        boolean revealed = MeetupMapper.canSeeRealNames(room.meetup(), viewer, true);
        Map<Long, Long> refs = room.refs();
        // 답장의 원래 메시지 (이 화면에 없는 오래된 것일 수도 있다)
        List<Long> replyIds = list.stream().map(ChatMessage::getReplyToId).filter(Objects::nonNull).distinct().toList();
        Map<Long, QuoteView> quotes = new HashMap<>();
        if (!replyIds.isEmpty()) {
            messages.findWithSender(replyIds)
                    .forEach(o -> quotes.put(o.getId(), quote(o, room, viewer, revealed, hidden)));
        }
        Map<Long, List<ReactionView>> reacted = reactionsOf(ids, viewer.id());
        Map<Long, ChatPolls.PollView> pollViews = polls.views(ids, viewer.id());
        Map<Long, List<Long>> mentioned = polls.mentions(ids);
        Map<Long, LinkPreviews.LinkPreview> links = linkPreviews.of(ids);
        Map<Long, Member> people = new HashMap<>();
        room.people().forEach(p -> people.put(p.getMember().getId(), p.getMember()));
        return list.stream()
                .map(m -> {
                    MessageView v = view(m, photos.getOrDefault(m.getId(), List.of()), viewer, revealed, refs, hidden,
                            now, m.getReplyToId() == null ? null : quotes.get(m.getReplyToId()),
                            reacted.getOrDefault(m.getId(), List.of()));
                    if (v.hidden() || v.deleted()) {
                        return v;
                    }
                    List<Long> ms = mentioned.getOrDefault(m.getId(), List.of());
                    List<String> names = ms.stream().filter(people::containsKey)
                            .map(id -> mentionName(m.getBody(), people.get(id).getName(),
                                    mapper.personView(people.get(id), viewer, revealed,
                                            room.meetup().isHostedBy(id), null).name()))
                            .toList();
                    ChatPolls.PollView poll = pollViews.get(m.getId());
                    boolean canClose = poll != null && !poll.closed() && room.canWrite()
                            && (m.isSentBy(viewer.id()) || room.meetup().isHostedBy(viewer.id()));
                    return new MessageView(v.id(), v.kind(), v.sender(), v.mine(), v.body(), v.sticker(), v.photos(),
                            v.deleted(), v.hidden(), v.createdAt(), v.reply(), v.reactions(), names,
                            ms.contains(viewer.id()), poll, canClose, links.get(m.getId()));
                })
                .toList();
    }

    private MessageView view(ChatMessage m, List<ChatPhoto> photos, LoginMember viewer, boolean revealed,
            Map<Long, Long> refs, Set<Long> hiddenSenders, Instant now, QuoteView reply,
            List<ReactionView> reacted) {
        Member sender = m.getMember();
        boolean mine = sender.getId().equals(viewer.id());
        boolean hidden = !mine && hiddenSenders.contains(sender.getId());
        boolean expired = !now.isBefore(m.getCreatedAt().plus(KEEP));
        boolean gone = hidden || m.isDeleted();
        List<PhotoView> photoViews = hidden ? List.of() : photos.stream()
                .map(p -> new PhotoView(p.getStorageKey(), expired ? null : storage.viewUrl(p.getStorageKey()),
                        expired))
                .toList();
        return new MessageView(m.getId(), m.getKind(),
                mapper.personView(sender, viewer, revealed, m.getMeetup().isHostedBy(sender.getId()),
                        refs.get(sender.getId())),
                mine, hidden ? null : m.getBody(), hidden ? null : m.getSticker(), photoViews, m.isDeleted(),
                hidden, m.getCreatedAt(), gone ? null : reply, gone ? List.of() : reacted, List.of(), false, null,
                false, null);
    }

    /** 다른 메시지를 한 줄로 (답장의 원래 메시지 · 톡방 공지) */
    private QuoteView quote(ChatMessage m, Room room, LoginMember viewer, boolean revealed, Set<Long> hiddenSenders) {
        Member sender = m.getMember();
        boolean mine = sender.getId().equals(viewer.id());
        String name = mapper.personView(sender, viewer, revealed, room.meetup().isHostedBy(sender.getId()), null)
                .name();
        String preview = m.isDeleted() ? "삭제된 메시지예요"
                : !mine && hiddenSenders.contains(sender.getId()) ? "차단한 원우의 메시지예요"
                : m.getSticker() != null ? ChatStickers.preview(m.getSticker())
                : m.getBody() != null ? shorten(m.getBody(), 80)
                : "사진";
        return new QuoteView(m.getId(), name, mine, preview);
    }

    /** 메시지마다 공감 (공감 순서대로, 몇 명 · 나도 눌렀는지) */
    private Map<Long, List<ReactionView>> reactionsOf(List<Long> ids, Long viewerId) {
        Map<Long, EnumMap<ChatReactionKind, Integer>> counts = new HashMap<>();
        Map<Long, ChatReactionKind> mine = new HashMap<>();
        for (Object[] r : reactions.findOf(ids)) {
            Long messageId = (Long) r[0];
            ChatReactionKind kind = (ChatReactionKind) r[2];
            counts.computeIfAbsent(messageId, k -> new EnumMap<>(ChatReactionKind.class)).merge(kind, 1, Integer::sum);
            if (viewerId.equals(r[1])) {
                mine.put(messageId, kind);
            }
        }
        Map<Long, List<ReactionView>> out = new HashMap<>();
        counts.forEach((id, byKind) -> out.put(id, byKind.entrySet().stream()
                .map(e -> new ReactionView(e.getKey(), e.getValue(), e.getKey() == mine.get(id)))
                .toList()));
        return out;
    }

    /** 지금 톡방 공지 (없으면 null) */
    private QuoteView pinned(Room room, LoginMember viewer) {
        return messages.findPinned(room.meetup().getId()).stream()
                .filter(m -> !m.isDeleted())
                .findFirst()
                .map(m -> quote(m, room, viewer, MeetupMapper.canSeeRealNames(room.meetup(), viewer, true),
                        blocks.findBlockedIds(viewer.id())))
                .orElse(null);
    }

    /** 이 톡방의 메시지 하나 */
    private ChatMessage messageIn(Long meetupId, Long messageId) {
        return messages.findWithSender(List.of(messageId)).stream()
                .filter(m -> m.getMeetup().getId().equals(meetupId))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("메시지를 찾을 수 없어요"));
    }

    private int photosLeftToday(Long memberId, Instant now) {
        long sent = messages.countPhotosSince(memberId, now.minus(Duration.ofDays(1)));
        return (int) Math.max(0, PhotoLimits.CHAT_PER_DAY - sent);
    }

    // ---------- 보내기 ----------

    /** 사진 올릴 주소. 올린 뒤 send 에 이름(key)을 넣어 보낸다 */
    public List<UploadTicket> uploads(LoginMember viewer, Long meetupId, List<String> contentTypes) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        checkTypes(contentTypes);
        if (contentTypes.size() > photosLeftToday(viewer.id(), clock.instant())) {
            throw dailyLimit();
        }
        return photoUploads.issue(viewer.id(), PhotoKeys.Purpose.CHAT, meetupId, contentTypes);
    }

    public MessageView send(LoginMember viewer, Long meetupId, SendRequest req) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        Instant now = clock.instant();
        if (!sendLimit.tryAcquire(viewer.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "너무 빨리 보내고 있어요. 잠시 후 다시 보내 주세요");
        }
        String body = req.body() == null || req.body().isBlank() ? null : req.body().strip();
        List<String> keys = req.photoKeys() == null ? List.of() : List.copyOf(new LinkedHashSet<>(req.photoKeys()));
        Long replyTo = req.replyToId() == null ? null : replyTarget(meetupId, req.replyToId()).getId();
        if (req.sticker() != null) {
            return sendSticker(room, viewer, req.sticker(), body != null || !keys.isEmpty(), replyTo, now);
        }
        if (body == null && keys.isEmpty()) {
            throw ApiException.badRequest("EMPTY", "보낼 메시지를 써 주세요");
        }
        if (!keys.isEmpty()) {
            if (keys.size() > PhotoLimits.PER_SEND) {
                throw ApiException.badRequest("TOO_MANY_PHOTOS", "사진은 한 번에 5장까지 보낼 수 있어요");
            }
            if (keys.size() > photosLeftToday(viewer.id(), now)) {
                throw dailyLimit();
            }
            for (String key : keys) {
                checkUploaded(key, PhotoKeys.Purpose.CHAT, meetupId, PhotoLimits.CHAT_MAX_BYTES);
                photoUploads.claim(viewer.id(), key);
            }
        }
        Member me = members.getReferenceById(viewer.id());
        ChatMessage message = new ChatMessage(room.meetup(), me, body, now);
        message.replyTo(replyTo);
        keys.forEach(message::addPhoto);
        try {
            messages.saveAndFlush(message);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.badRequest("PHOTO_USED", "이미 보낸 사진이에요. 다시 골라 주세요");
        }
        Set<Long> mentioned = mentioned(room, viewer, req.mentions());
        polls.mention(message.getId(), mentioned);
        attachLinkCard(room, message);
        return sent(room, viewer, message, now, mentioned);
    }

    /** 지도 링크가 있으면 (저장이 끝난 뒤) 뒤에서 카드를 만들고, 다 되면 그 메시지만 다시 받으라고 알린다 */
    private void attachLinkCard(Room room, ChatMessage message) {
        if (message.getBody() == null) {
            return;
        }
        Long meetupId = room.meetup().getId();
        Long messageId = message.getId();
        List<Long> memberIds = List.copyOf(room.memberIds());
        Runnable start = () -> linkPreviews.attachLater(messageId, message.getBody(), () -> live.publish(memberIds,
                "chat-change", Map.of("meetupId", meetupId, "messageId", messageId)));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    start.run();
                }
            });
        } else {
            start.run();
        }
    }

    /** 부른 원우: 이 톡방에 함께하는 원우만 (ref → 회원), 나는 빼고 */
    private Set<Long> mentioned(Room room, LoginMember viewer, List<Long> refs) {
        if (refs == null || refs.isEmpty()) {
            return Set.of();
        }
        Map<Long, Long> memberOfRef = new HashMap<>();
        room.refs().forEach((memberId, ref) -> memberOfRef.put(ref, memberId));
        Set<Long> out = new java.util.LinkedHashSet<>();
        for (Long ref : refs) {
            Long memberId = memberOfRef.get(ref);
            if (memberId == null) {
                throw ApiException.badRequest("MENTION", "함께하는 원우만 부를 수 있어요");
            }
            if (!memberId.equals(viewer.id())) {
                out.add(memberId);
            }
        }
        return out;
    }

    // ---------- 투표 ----------

    /** 투표 만들기: 함께하는 원우 누구나 (2차 장소 · 시간 정하기) */
    public MessageView createPoll(LoginMember viewer, Long meetupId, ChatDtos.PollRequest req) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        Instant now = clock.instant();
        if (!sendLimit.tryAcquire(viewer.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "너무 빨리 보내고 있어요. 잠시 후 다시 보내 주세요");
        }
        String question = req.question().strip();
        List<String> options = req.options().stream().map(String::strip).distinct().toList();
        if (options.size() < ChatPolls.MIN_OPTIONS) {
            throw ApiException.badRequest("POLL_OPTIONS", "서로 다른 선택지를 2개 이상 만들어 주세요");
        }
        com.anam3.common.ContentFilter.check(question, String.join(" ", options));
        ChatMessage message = new ChatMessage(room.meetup(), members.getReferenceById(viewer.id()),
                "📊 투표: " + question, now);
        messages.saveAndFlush(message);
        polls.create(message.getId(), question, options, Boolean.TRUE.equals(req.multiple()));
        return sent(room, viewer, message, now);
    }

    /** 투표하기 · 바꾸기 · 취소(빈 목록). 마감된 투표는 바꿀 수 없다 */
    public MessageView vote(LoginMember viewer, Long meetupId, Long messageId, List<Long> optionIds) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        ChatMessage message = messageIn(meetupId, messageId);
        if (message.isDeleted() || !polls.exists(messageId)) {
            throw ApiException.badRequest("POLL", "투표를 찾을 수 없어요");
        }
        if (polls.isClosed(messageId)) {
            throw ApiException.badRequest("POLL_CLOSED", "마감된 투표예요");
        }
        Set<Long> chosen = new java.util.LinkedHashSet<>(optionIds);
        if (!polls.optionIds(messageId).containsAll(chosen)) {
            throw ApiException.badRequest("POLL", "없는 선택지예요");
        }
        if (chosen.size() > 1 && !polls.isMultiple(messageId)) {
            throw ApiException.badRequest("POLL_SINGLE", "하나만 고를 수 있어요");
        }
        Instant now = clock.instant();
        if (!reactLimit.tryAcquire(viewer.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "너무 빨리 누르고 있어요. 잠시 후 다시 눌러 주세요");
        }
        polls.vote(messageId, viewer.id(), chosen, now);
        live.publish(room.memberIds(), "chat-change", Map.of("meetupId", meetupId, "messageId", messageId));
        return views(List.of(message), room, viewer, now).getFirst();
    }

    /** 투표 마감: 만든 사람 · 연 사람 */
    public MessageView closePoll(LoginMember viewer, Long meetupId, Long messageId) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        ChatMessage message = messageIn(meetupId, messageId);
        if (!polls.exists(messageId)) {
            throw ApiException.badRequest("POLL", "투표를 찾을 수 없어요");
        }
        if (!message.isSentBy(viewer.id()) && !room.meetup().isHostedBy(viewer.id())) {
            throw ApiException.forbidden("만든 원우나 연 사람만 마감할 수 있어요");
        }
        Instant now = clock.instant();
        polls.close(messageId, now);
        live.publish(room.memberIds(), "chat-change", Map.of("meetupId", meetupId, "messageId", messageId));
        return views(List.of(message), room, viewer, now).getFirst();
    }

    // ---------- 2차 ----------

    /** 2차 카드를 열 수 있는지: 모임 시간이 지났고(여럿이 모인 3교시) 8시간 안 · 아직 카드가 없다 (지웠으면 다시) */
    private boolean canStartAfter(Room room, Instant now) {
        Meetup m = room.meetup();
        if (!room.canWrite() || !m.isGatheredAt(now) || !now.isBefore(m.getMeetAt().plus(AFTER_WINDOW))) {
            return false;
        }
        Long existing = polls.afterMessageOf(m.getId());
        return existing == null || messages.findById(existing).map(ChatMessage::isDeleted).orElse(true);
    }

    /** 2차 장소를 찾을 곳: 3교시 장소 (없으면 연 사람 학교 캠퍼스). 함께하는 원우만 */
    @Transactional(readOnly = true)
    public com.anam3.common.GeoPoint afterCenter(LoginMember viewer, Long meetupId) {
        Meetup m = room(viewer, meetupId).meetup();
        return m.getLocation() != null ? m.getLocation() : m.getSchool().getCampus();
    }

    /** "2차 갈 사람?" 카드 열기: 함께하는 원우 누구나, 3교시마다 하나 */
    public MessageView startAfter(LoginMember viewer, Long meetupId, ChatDtos.AfterRequest req) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        Instant now = clock.instant();
        if (!canStartAfter(room, now)) {
            throw polls.afterMessageOf(meetupId) != null
                    ? ApiException.conflict("AFTER_EXISTS", "이미 2차 카드가 있어요. 톡방에서 골라 주세요")
                    : ApiException.badRequest("AFTER_NOT_YET", "2차는 모임 시간부터 8시간 동안 열 수 있어요");
        }
        if (!sendLimit.tryAcquire(viewer.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "너무 빨리 보내고 있어요. 잠시 후 다시 보내 주세요");
        }
        Map<String, ChatPolls.PlaceOption> unique = new java.util.LinkedHashMap<>();
        for (ChatDtos.AfterOption o : req.options()) {
            String label = o.label().strip();
            unique.putIfAbsent(label, new ChatPolls.PlaceOption(label, o.location()));
        }
        List<ChatPolls.PlaceOption> options = List.copyOf(unique.values());
        com.anam3.common.ContentFilter.check(AFTER_QUESTION,
                String.join(" ", options.stream().map(ChatPolls.PlaceOption::label).toList()));
        ChatMessage message = new ChatMessage(room.meetup(), members.getReferenceById(viewer.id()),
                "🍻 " + AFTER_QUESTION, now);
        messages.saveAndFlush(message);
        polls.startAfter(meetupId, message.getId(), AFTER_QUESTION, options);
        return sent(room, viewer, message, now);
    }

    /** "집 갈래요" · 취소 */
    public MessageView passAfter(LoginMember viewer, Long meetupId, Long messageId, boolean pass) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        ChatMessage message = afterMessage(meetupId, messageId);
        if (polls.isClosed(messageId)) {
            throw ApiException.badRequest("POLL_CLOSED", "2차 장소를 이미 정했어요");
        }
        Instant now = clock.instant();
        if (!reactLimit.tryAcquire(viewer.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "너무 빨리 누르고 있어요. 잠시 후 다시 눌러 주세요");
        }
        polls.pass(messageId, viewer.id(), pass);
        live.publish(room.memberIds(), "chat-change", Map.of("meetupId", meetupId, "messageId", messageId));
        return views(List.of(message), room, viewer, now).getFirst();
    }

    /**
     * 2차 장소 정하기: 카드를 연 원우 · 연 사람. optionId 가 없으면 가장 많이 고른 곳.
     * 카드를 마감하고 "2차는 ○○!" 메시지를 카드에 답장으로 올린다
     */
    public MessageView decideAfter(LoginMember viewer, Long meetupId, Long messageId, Long optionId) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        ChatMessage card = afterMessage(meetupId, messageId);
        if (!card.isSentBy(viewer.id()) && !room.meetup().isHostedBy(viewer.id())) {
            throw ApiException.forbidden("2차 카드를 연 원우나 연 사람만 정할 수 있어요");
        }
        if (polls.isClosed(messageId)) {
            throw ApiException.badRequest("POLL_CLOSED", "2차 장소를 이미 정했어요");
        }
        Long chosen = polls.winner(messageId, optionId);
        if (chosen == null) {
            throw ApiException.badRequest("AFTER_NO_VOTE",
                    optionId == null ? "아직 아무도 장소를 고르지 않았어요" : "없는 장소예요");
        }
        Instant now = clock.instant();
        polls.decide(messageId, chosen, now);
        int going = polls.goingCount(messageId);
        ChatMessage decided = new ChatMessage(room.meetup(), members.getReferenceById(viewer.id()),
                "🍻 2차는 " + polls.label(chosen) + "!" + (going > 0 ? " " + going + "명 가요" : ""), now);
        decided.replyTo(messageId);
        messages.saveAndFlush(decided);
        live.publish(room.memberIds(), "chat-change", Map.of("meetupId", meetupId, "messageId", messageId));
        sent(room, viewer, decided, now);
        return views(List.of(card), room, viewer, now).getFirst();
    }

    private ChatMessage afterMessage(Long meetupId, Long messageId) {
        ChatMessage message = messageIn(meetupId, messageId);
        if (message.isDeleted() || !polls.isAfter(messageId)) {
            throw ApiException.badRequest("AFTER", "2차 카드를 찾을 수 없어요");
        }
        return message;
    }

    /** 이모티콘: 정해진 것만, 글·사진 없이 하나만 */
    private MessageView sendSticker(Room room, LoginMember viewer, String sticker, boolean withOthers, Long replyTo,
            Instant now) {
        if (!ChatStickers.exists(sticker)) {
            throw ApiException.badRequest("STICKER", "없는 이모티콘이에요");
        }
        if (withOthers) {
            throw ApiException.badRequest("STICKER_ALONE", "이모티콘은 글·사진과 따로 보내 주세요");
        }
        ChatMessage message = ChatMessage.sticker(room.meetup(), members.getReferenceById(viewer.id()), sticker, now);
        message.replyTo(replyTo);
        messages.saveAndFlush(message);
        return sent(room, viewer, message, now);
    }

    /** 답장할 메시지: 이 톡방의, 지우지 않은 원우 메시지 */
    private ChatMessage replyTarget(Long meetupId, Long messageId) {
        return messages.findById(messageId)
                .filter(m -> m.getMeetup().getId().equals(meetupId) && !m.isNotice() && !m.isDeleted())
                .orElseThrow(() -> ApiException.badRequest("REPLY_GONE", "답장할 메시지를 찾을 수 없어요"));
    }

    /** 보낸 뒤: 보낸 사람은 거기까지 읽은 것으로 · 열린 화면에 알리고 · 폰 알림 */
    private MessageView sent(Room room, LoginMember viewer, ChatMessage message, Instant now) {
        return sent(room, viewer, message, now, Set.of());
    }

    /**
     * 글 속에 실제로 쓰인 "@이름". 쓴 사람은 그때 보이던 이름(성사 전이면 가린 이름)으로 불렀고,
     * 보는 사람에게는 실명(나 · 성사 뒤)으로 보일 수 있어 이름이 달라진다 → 글에 있는 쪽을 돌려줘야 화면이 굵게 칠한다
     */
    static String mentionName(String body, String realName, String shownName) {
        if (body != null && body.contains("@" + realName)) {
            return realName;
        }
        String masked = NameMasker.mask(realName);
        if (body != null && body.contains("@" + masked)) {
            return masked;
        }
        return shownName;
    }

    private MessageView sent(Room room, LoginMember viewer, ChatMessage message, Instant now, Set<Long> mentioned) {
        Long meetupId = room.meetup().getId();
        stateOf(room.meetup(), viewer.id()).readUpTo(message.getId());
        notifications.readChat(viewer.id(), meetupId); // 보냈으면 이 톡방은 본 것
        live.publish(room.memberIds(), "chat", Map.of("meetupId", meetupId, "messageId", message.getId()));
        notifyNew(room, message, mentioned);
        return views(List.of(message), room, viewer, now).getFirst();
    }

    // ---------- 공감 · 공지 ----------

    /** 공감 누르기 · 바꾸기 · 빼기(reaction 이 null). 메시지마다 한 사람이 하나 */
    public MessageView react(LoginMember viewer, Long meetupId, Long messageId, ChatReactionKind reaction) {
        Room room = room(viewer, meetupId);
        requireWritable(room);
        Instant now = clock.instant();
        if (!reactLimit.tryAcquire(viewer.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "너무 빨리 누르고 있어요. 잠시 후 다시 눌러 주세요");
        }
        ChatMessage message = messageIn(meetupId, messageId);
        if (message.isNotice() || message.isDeleted() || hiddenFor(viewer, message)) {
            throw ApiException.badRequest("REACTION", "공감할 수 없는 메시지예요");
        }
        ChatReaction current = reactions.find(messageId, viewer.id()).orElse(null);
        if (reaction == null) {
            if (current != null) {
                reactions.delete(current);
            }
        } else if (current != null) {
            current.change(reaction, now);
        } else {
            reactions.save(new ChatReaction(message, members.getReferenceById(viewer.id()), reaction, now));
        }
        reactions.flush();
        live.publish(room.memberIds(), "chat-change", Map.of("meetupId", meetupId, "messageId", messageId));
        return views(List.of(message), room, viewer, now).getFirst();
    }

    /** 톡방 공지 올리기(messageId) · 내리기(null). 연 사람만, 톡방마다 하나 */
    public PinResult pin(LoginMember viewer, Long meetupId, Long messageId) {
        Room room = room(viewer, meetupId);
        if (!room.meetup().isHostedBy(viewer.id())) {
            throw ApiException.forbidden("톡방 공지는 연 사람만 올릴 수 있어요");
        }
        requireWritable(room);
        ChatMessage target = messageId == null ? null : messageIn(meetupId, messageId);
        if (target != null && (target.isNotice() || target.isDeleted() || hiddenFor(viewer, target))) {
            throw ApiException.badRequest("PIN", "공지로 올릴 수 없는 메시지예요");
        }
        messages.findPinned(meetupId).stream().filter(m -> m != target).forEach(ChatMessage::unpin);
        if (target != null) {
            target.pin(clock.instant());
        }
        messages.flush();
        live.publish(room.memberIds(), "chat-change", Map.of("meetupId", meetupId));
        return new PinResult(pinned(room, viewer));
    }

    /** 내가 차단한 원우의 메시지 */
    private boolean hiddenFor(LoginMember viewer, ChatMessage message) {
        return !message.isSentBy(viewer.id())
                && blocks.findBlockedIds(viewer.id()).contains(message.getMember().getId());
    }

    // ---------- 들어옴 · 나감 ----------

    /**
     * 참여했다 → 톡방에 "○○님이 들어왔어요". 들어온 사람은 그 순간까지 읽은 것으로 친다
     * (예전 메시지 옆 "안 읽은 사람 수"에 세지 않는다 — 카톡처럼). 폰 알림은 보내지 않는다.
     */
    public void joined(Meetup meetup, Long memberId) {
        ChatMessage notice = notice(meetup, memberId, ChatKind.JOIN);
        stateOf(meetup, memberId).readUpTo(notice.getId());
    }

    /**
     * 1차 장소를 바꿨다 → 톡방에 "○○님이 장소를 확정했어요: ○○". 바꾼 사람은 거기까지 읽은 것으로 친다.
     * 폰 알림은 3교시 변경 알림(PushNotifier.changed)이 보낸다
     */
    public void placeChanged(Meetup meetup, Long actorId) {
        postNotice(meetup, actorId, ChatMessage.placeNotice(meetup, members.getReferenceById(actorId),
                meetup.getPlace(), clock.instant()));
    }

    /** 정산 요청 → 톡방에 "💸 ○○님이 정산을 요청했어요 · 1인 ○원" (화면에서 누르면 상세의 정산 칸으로) */
    public void settlementRequested(Meetup meetup, Long payerId, int perPerson) {
        postNotice(meetup, payerId, ChatMessage.settleNotice(meetup, members.getReferenceById(payerId), perPerson,
                clock.instant()));
    }

    /** 누가 한 일을 알리는 안내 줄을 남기고 톡방에 알린다 (한 사람이 참여자면 그 사람은 읽은 것으로) */
    private void postNotice(Meetup meetup, Long actorId, ChatMessage message) {
        ChatMessage notice = messages.saveAndFlush(message);
        List<Long> people = participations.findMemberIds(meetup.getId());
        if (people.contains(actorId)) {
            stateOf(meetup, actorId).readUpTo(notice.getId());
        }
        Long meetupId = meetup.getId();
        afterCommit(() -> live.publish(people, "chat", Map.of("meetupId", meetupId, "messageId", notice.getId())));
    }

    /** 나갔거나 내보내졌다 → 톡방에 "○○님이 나갔어요" (내보낸 것은 드러내지 않는다) */
    public void left(Meetup meetup, Long memberId) {
        notice(meetup, memberId, ChatKind.LEAVE);
    }

    /** 연 사람이 바뀌었다 → 톡방에 "○○님이 연 사람이 됐어요" (왜 바뀌었는지는 드러내지 않는다. 폰 알림은 PushNotifier.hostChanged) */
    public void hostChanged(Meetup meetup, Long newHostId) {
        notice(meetup, newHostId, ChatKind.HOST);
    }

    private ChatMessage notice(Meetup meetup, Long memberId, ChatKind kind) {
        ChatMessage notice = messages.saveAndFlush(
                ChatMessage.notice(meetup, members.getReferenceById(memberId), kind, clock.instant()));
        List<Long> people = participations.findMemberIds(meetup.getId());
        Long meetupId = meetup.getId();
        afterCommit(() -> live.publish(people, "chat", Map.of("meetupId", meetupId, "messageId", notice.getId())));
        return notice;
    }

    /** 내 메시지 지우기: 자리는 남고 "지운 메시지"로 보인다. 사진은 저장소에서도 지운다 */
    public void delete(LoginMember viewer, Long meetupId, Long messageId) {
        Room room = room(viewer, meetupId);
        ChatMessage message = messages.findById(messageId)
                .filter(m -> m.getMeetup().getId().equals(meetupId))
                .orElseThrow(() -> ApiException.notFound("메시지를 찾을 수 없어요"));
        if (!message.isSentBy(viewer.id()) || message.isNotice()) {
            throw ApiException.forbidden("내가 보낸 메시지만 삭제할 수 있어요");
        }
        if (message.isDeleted()) {
            return;
        }
        List<String> keys = message.getPhotos().stream().map(ChatPhoto::getStorageKey).toList();
        message.delete(clock.instant());
        afterCommit(() -> keys.forEach(storage::delete));
        live.publish(room.memberIds(), "chat",
                Map.of("meetupId", meetupId, "messageId", messageId, "deleted", true));
    }

    // ---------- 읽음 · 알림 ----------

    /** 여기까지 읽었다. 톡방을 보고 있는 동안 화면이 계속 보낸다 (그동안은 폰 알림을 보내지 않는다) */
    public void read(LoginMember viewer, Long meetupId, long lastId) {
        Room room = room(viewer, meetupId);
        Long last = messages.findLastId(meetupId);
        ChatState state = stateOf(room.meetup(), viewer.id());
        long before = state.getLastReadId();
        state.readUpTo(Math.min(lastId, last == null ? 0 : last));
        live.viewing(viewer.id(), meetupId);
        // 톡방을 봤으니 알림함의 이 톡방 줄 · 나를 부른 줄도 읽음
        notifications.readChat(viewer.id(), meetupId);
        // 내 다른 기기(폰·PC)의 안 읽은 수도 맞춘다
        live.publish(List.of(viewer.id()), "chat-read", Map.of("meetupId", meetupId));
        // 더 읽었으면 톡방을 연 다른 원우 화면의 "안 읽은 사람 수"를 줄인다 (1분마다 오는 '보고 있어요'는 빼고)
        if (state.getLastReadId() > before) {
            Set<Long> others = new HashSet<>(room.memberIds());
            others.remove(viewer.id());
            live.publish(others, "chat-reads", Map.of("meetupId", meetupId));
        }
    }

    /** 톡방을 닫았다 — 이제 새 메시지는 폰 알림으로 */
    public void leaveRoom(LoginMember viewer, Long meetupId) {
        live.leftRoom(viewer.id(), meetupId);
    }

    public void mute(LoginMember viewer, Long meetupId, boolean muted) {
        Room room = room(viewer, meetupId);
        stateOf(room.meetup(), viewer.id()).mute(muted);
    }

    private ChatState stateOf(Meetup meetup, Long memberId) {
        return states.find(meetup.getId(), memberId).orElseGet(() -> {
            try {
                return states.saveAndFlush(new ChatState(meetup, members.getReferenceById(memberId)));
            } catch (DataIntegrityViolationException e) {
                // 같은 사람이 동시에 두 번 (폰·PC) — 먼저 만든 것을 쓴다
                return states.find(meetup.getId(), memberId).orElseThrow(() -> e);
            }
        });
    }

    /** 내 톡방 목록 (메시지가 있는 곳만, 최근 순) */
    @Transactional(readOnly = true)
    public RoomList rooms(LoginMember viewer) {
        List<Object[]> found = messages.findRoomsOf(viewer.id(), PageRequest.of(0, ROOMS_MAX));
        if (found.isEmpty()) {
            return new RoomList(0, List.of());
        }
        List<Long> meetupIds = found.stream().map(r -> (Long) r[0]).toList();
        List<Long> lastIds = found.stream().map(r -> (Long) r[1]).toList();
        Set<Long> hidden = blocks.findBlockedIds(viewer.id());
        Map<Long, Long> unread = new HashMap<>();
        messages.countUnread(viewer.id(), meetupIds, hidden.isEmpty() ? List.of(-1L) : hidden)
                .forEach(r -> unread.put((Long) r[0], (Long) r[1]));
        Map<Long, ChatState> stateBy = new HashMap<>();
        states.findOf(viewer.id(), meetupIds).forEach(s -> stateBy.put(s.getMeetupId(), s));
        Map<Long, ChatMessage> lastBy = new HashMap<>();
        messages.findWithMeetup(lastIds).forEach(m -> lastBy.put(m.getMeetup().getId(), m));
        Map<Long, Integer> photoCount = new HashMap<>();
        messages.findPhotos(lastIds).forEach(p -> photoCount.merge(p.getMessageId(), 1, Integer::sum));

        Instant now = clock.instant();
        List<RoomView> rooms = new ArrayList<>();
        long total = 0;
        for (Long id : meetupIds) {
            ChatMessage last = lastBy.get(id);
            if (last == null) {
                continue;
            }
            Meetup m = last.getMeetup();
            ChatState state = stateBy.get(id);
            boolean muted = state != null && state.isMuted();
            long count = unread.getOrDefault(id, 0L);
            if (!muted) {
                total += count;
            }
            Member sender = last.getMember();
            boolean mine = sender.getId().equals(viewer.id());
            String senderName = mine ? "나"
                    : mapper.personView(sender, viewer, MeetupMapper.canSeeRealNames(m, viewer, true),
                            m.isHostedBy(sender.getId()), null).name();
            String preview = last.isNotice() ? noticeText(last.getKind(), senderName, last.getBody(), mine)
                    : last.isDeleted() ? "삭제된 메시지예요"
                    : !mine && hidden.contains(sender.getId()) ? "차단한 원우의 메시지예요"
                    : last.getSticker() != null ? ChatStickers.preview(last.getSticker())
                    : last.getBody() != null ? shorten(last.getBody(), 60)
                    : "사진 " + photoCount.getOrDefault(last.getId(), 1) + "장";
            // 들어옴/나감 줄은 보낸 사람 없이 한 줄로 ("○○님이 들어왔어요")
            rooms.add(new RoomView(id, m.getTitle(), m.statusAt(now), m.getMeetAt(), count, muted, preview,
                    last.isNotice() ? null : senderName, last.getCreatedAt()));
        }
        return new RoomList(total, rooms);
    }

    /**
     * 폰 알림: 보낸 사람 · 이 톡방 알림을 끈 사람 · 지금 톡방을 보고 있는 사람 · 보낸 사람을 차단한 사람은 빼고.
     * 밤(23~8시)에는 보내지 않는다 — 모임 즈음은 예외.
     */
    /**
     * 새 메시지 알림. 부른 원우(mentioned)에게는 조용히 해 둔 톡방이어도, 방금 알림을 받았어도 "나를 불렀어요"로 보낸다
     * (보고 있는 원우 · 보낸 사람을 차단한 원우 · 톡 알림을 모두 끈 원우는 빼고)
     */
    private void notifyNew(Room room, ChatMessage message, Set<Long> mentioned) {
        Meetup m = room.meetup();
        Instant now = clock.instant();
        boolean aroundMeetup = !now.isBefore(m.getMeetAt().minus(NIGHT_BEFORE))
                && now.isBefore(m.getMeetAt().plus(NIGHT_AFTER));
        // 밤에는 폰을 울리지 않지만 알림함에는 담는다 (아침에 본다)
        boolean quiet = QuietHours.contains(now) && !aroundMeetup;
        Member sender = message.getMember();
        Set<Long> muted = new HashSet<>(states.findMutedMemberIds(m.getId()));
        Set<Long> blockedSender = blocks.findBlockerIds(sender.getId());
        // 나를 부른 알림은 같은 원우에게서 10분에 한 번만 (같은 사람을 계속 불러 폰을 울리지 못하게)
        List<Long> called = mentioned.stream()
                .filter(id -> !id.equals(sender.getId()) && !blockedSender.contains(id))
                .filter(id -> !live.isViewing(id, m.getId()))
                .filter(id -> mentionLimit.tryAcquire(sender.getId() + ">" + id, now))
                .toList();
        // 알림함에 담을 원우 (조용히 해 둔 톡방은 빼고 · 30초 묶음과 상관없이)
        List<Long> inbox = room.memberIds().stream()
                .filter(id -> !id.equals(sender.getId()) && !mentioned.contains(id))
                .filter(id -> !muted.contains(id) && !blockedSender.contains(id))
                .filter(id -> !live.isViewing(id, m.getId()))
                .toList();
        List<Long> to = quiet ? List.of()
                : inbox.stream().filter(id -> pushLimit.tryAcquire(id + ":" + m.getId(), now)).toList();
        if (inbox.isEmpty() && called.isEmpty()) {
            return;
        }
        // 성사 전에는 서로 가려진 이름 (3교시 공개 규칙). 같은 톡방 사람은 모두 같은 규칙이라 한 번에 보낸다
        Member full = members.findById(sender.getId()).orElse(null);
        String name = full == null ? "원우"
                : (m.isReached() && !m.isCanceled()) || full.isOwner() || full.isWithdrawn() ? full.getName()
                : NameMasker.mask(full.getName());
        String text = message.getSticker() != null ? ChatStickers.preview(message.getSticker())
                : message.getBody() != null ? shorten(message.getBody(), 80)
                : "사진 " + message.getPhotos().size() + "장을 보냈어요";
        String path = "/meetups/" + m.getId() + "/chat";
        PushMessage chat = new PushMessage(PushType.CHAT, m.getTitle(), name + ": " + text, path, "chat-" + m.getId());
        notifications.recordChat(inbox, chat);
        if (!to.isEmpty()) {
            push.sendPushOnly(to, chat);
        }
        if (!called.isEmpty()) {
            // 나를 부른 글은 묻히지 않게 알림함에 따로 한 줄씩
            PushMessage call = new PushMessage(PushType.CHAT, m.getTitle(), name + "님이 나를 불렀어요: " + text, path,
                    "chat-" + m.getId() + "-mention-" + message.getId());
            notifications.record(called, call);
            // 톡방 알림을 꺼 둔 원우는 알림함에만 (폰은 울리지 않는다)
            List<Long> ring = called.stream().filter(id -> !muted.contains(id)).toList();
            if (!quiet && !ring.isEmpty()) {
                push.sendPushOnly(ring, call);
            }
        }
    }

    // ---------- 도우미 ----------

    private static void requireWritable(Room room) {
        if (!room.canWrite()) {
            throw ApiException.badRequest("CHAT_CLOSED", room.meetup().isCanceled() ? "취소된 3교시 톡방이라 읽기만 할 수 있어요"
                    : room.meetup().isReached() ? "모인 지 7일이 지난 톡방이라 읽기만 할 수 있어요"
                    : "모이지 못한 3교시 톡방이라 읽기만 할 수 있어요");
        }
    }

    static void checkTypes(List<String> contentTypes) {
        if (contentTypes.size() > PhotoLimits.PER_SEND) {
            throw ApiException.badRequest("TOO_MANY_PHOTOS", "사진은 한 번에 5장까지 올릴 수 있어요");
        }
        for (String type : contentTypes) {
            if (!PhotoKeys.TYPES.containsKey(type)) {
                throw ApiException.badRequest("PHOTO_TYPE", "사진(JPG·WEBP)만 올릴 수 있어요");
            }
        }
    }

    /** 이 3교시에 받은 주소로 올라왔고, 너무 크지 않은지 */
    public void checkUploaded(String key, PhotoKeys.Purpose purpose, Long meetupId, long maxBytes) {
        if (!PhotoKeys.belongsTo(key, purpose, meetupId)) {
            throw ApiException.badRequest("PHOTO_KEY", "사진을 다시 올려 주세요");
        }
        Long size = storage.size(key).orElseThrow(
                () -> ApiException.badRequest("PHOTO_MISSING", "사진이 아직 올라가지 않았어요. 다시 올려 주세요"));
        if (size > maxBytes) {
            storage.delete(key);
            throw ApiException.badRequest("PHOTO_TOO_LARGE", "사진이 너무 커요. 다시 골라 주세요");
        }
    }

    private static ApiException dailyLimit() {
        return ApiException.badRequest("PHOTO_DAILY_LIMIT",
                "톡방 사진은 하루에 " + PhotoLimits.CHAT_PER_DAY + "장까지 보낼 수 있어요");
    }

    /** 톡방 목록 미리보기의 안내 줄. mine: 내가 한 일이면 "나님이"가 아니라 톡방 안내 줄처럼 쓴다 */
    static String noticeText(ChatKind kind, String name, String body, boolean mine) {
        String who = mine ? "내가" : name + "님이";
        String by = mine ? "" : name + "님이 ";
        return switch (kind) {
            case JOIN -> who + " 들어왔어요";
            case PLACE -> "📍 " + by + "장소를 확정했어요: " + body;
            case SETTLE -> "💸 " + by + "정산을 요청했어요 · 1인 " + won(body);
            case HOST -> "👑 " + who + " 연 사람이 됐어요";
            default -> who + " 나갔어요";
        };
    }

    /** "12300" → "12,300원" (숫자가 아니면 그대로) */
    static String won(String amount) {
        try {
            return String.format(java.util.Locale.ROOT, "%,d원", Integer.parseInt(amount));
        } catch (NumberFormatException e) {
            return amount;
        }
    }

    static String shorten(String text, int max) {
        String oneLine = text.replaceAll("\\s+", " ").strip();
        return oneLine.length() > max ? oneLine.substring(0, max) + "…" : oneLine;
    }

    static void afterCommit(Runnable task) {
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
}
