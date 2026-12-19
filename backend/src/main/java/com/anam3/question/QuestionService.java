package com.anam3.question;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.common.ContentFilter;
import com.anam3.common.RateLimiter;
import com.anam3.common.RateLimits;
import com.anam3.meetup.Meetup;
import com.anam3.meetup.MeetupDtos.PersonView;
import com.anam3.meetup.MeetupMapper;
import com.anam3.meetup.MeetupRepository;
import com.anam3.meetup.MeetupService;
import com.anam3.member.Member;
import com.anam3.member.MemberRepository;
import com.anam3.push.PushMessage;
import com.anam3.push.PushService;
import com.anam3.push.PushType;
import com.anam3.safety.MemberBlockRepository;

/**
 * 참여 전 질문: 3교시를 볼 수 있는 원우가 연 사람에게 묻고, 연 사람이 답한다. 모두가 같이 본다.
 * <ul>
 *   <li>묻는 사람 이름은 가린다 — 참여하지 않은 사람이 누구인지 드러나지 않게 (나 · 대학원장에게만 그대로)</li>
 *   <li>모이기 전(취소 안 됨)에만 묻고 답한다. 연 사람과 차단 관계면 묻지 못한다</li>
 *   <li>지우기: 물은 사람 · 연 사람 · 그 학교 교수 · 대학원장</li>
 * </ul>
 */
@Service
@Transactional
public class QuestionService {

    /** 한 3교시에 남길 수 있는 질문 수 (모두 합쳐) */
    static final int MAX_PER_MEETUP = 50;
    /** 한 사람이 한 3교시에 답을 기다리는 질문 수 */
    static final int MAX_PENDING_PER_MEMBER = 3;

    public record QuestionView(Long id, PersonView asker, String body, String answer, Instant answeredAt,
            Instant createdAt, boolean mine, boolean canDelete) {
    }

    public record QuestionList(List<QuestionView> items, boolean canAsk, boolean canAnswer) {
    }

    private final JdbcTemplate jdbc;
    private final MeetupRepository meetups;
    private final MemberRepository members;
    private final MemberBlockRepository blocks;
    private final MeetupMapper mapper;
    private final PushService push;
    private final Clock clock;
    private final RateLimiter askLimit;

    public QuestionService(JdbcTemplate jdbc, MeetupRepository meetups, MemberRepository members,
            MemberBlockRepository blocks, MeetupMapper mapper, PushService push, Clock clock, RateLimits limits) {
        this.jdbc = jdbc;
        this.meetups = meetups;
        this.members = members;
        this.blocks = blocks;
        this.mapper = mapper;
        this.push = push;
        this.clock = clock;
        this.askLimit = limits.create(10, Duration.ofMinutes(10));
    }

    private record Row(Long id, Long memberId, String body, String answer, Instant answeredAt, Instant createdAt) {
    }

    @Transactional(readOnly = true)
    public QuestionList list(LoginMember viewer, Long meetupId) {
        Meetup meetup = visible(viewer, meetupId);
        List<Row> rows = jdbc.query("""
                select id, member_id, body, answer, answered_at, created_at from meetup_questions
                where meetup_id = ? order by id
                """, (rs, i) -> new Row(rs.getLong("id"), rs.getLong("member_id"), rs.getString("body"),
                rs.getString("answer"),
                rs.getTimestamp("answered_at") == null ? null : rs.getTimestamp("answered_at").toInstant(),
                rs.getTimestamp("created_at").toInstant()), meetupId);
        Map<Long, Member> askers = members.findAllById(rows.stream().map(Row::memberId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Member::getId, Function.identity()));
        Set<Long> hidden = hiddenFor(viewer.id());
        List<QuestionView> items = rows.stream()
                .filter(r -> !hidden.contains(r.memberId()) && askers.containsKey(r.memberId()))
                .map(r -> new QuestionView(r.id(), mapper.personView(askers.get(r.memberId()), viewer, false, false, null),
                        r.body(), r.answer(), r.answeredAt(), r.createdAt(), r.memberId().equals(viewer.id()),
                        canDelete(meetup, viewer, r.memberId())))
                .toList();
        Instant now = clock.instant();
        boolean open = meetup.isOpenAt(now);
        boolean hosting = meetup.isHostedBy(viewer.id());
        return new QuestionList(items, open && !hosting && !blockedWithHost(meetup, viewer.id()),
                open && (hosting || viewer.isOwner()));
    }

    public QuestionList ask(LoginMember viewer, Long meetupId, String body) {
        Meetup meetup = visible(viewer, meetupId);
        Instant now = clock.instant();
        if (!meetup.isOpenAt(now)) {
            throw ApiException.badRequest("NOT_OPEN", "모이기 전인 3교시에만 물어볼 수 있어요");
        }
        if (meetup.isHostedBy(viewer.id())) {
            throw ApiException.badRequest("HOST", "연 사람은 설명을 고쳐 알려 주세요");
        }
        if (blockedWithHost(meetup, viewer.id())) {
            throw ApiException.forbidden("이 3교시에는 물어볼 수 없어요");
        }
        String text = body == null ? "" : body.strip();
        if (text.isEmpty()) {
            throw ApiException.badRequest("EMPTY", "물어볼 내용을 써 주세요");
        }
        ContentFilter.check(text);
        if (!askLimit.tryAcquire(viewer.id().toString(), now)) {
            throw ApiException.badRequest("TOO_FAST", "잠시 후 다시 물어봐 주세요");
        }
        Integer total = jdbc.queryForObject("select count(*) from meetup_questions where meetup_id = ?", Integer.class,
                meetupId);
        if (total != null && total >= MAX_PER_MEETUP) {
            throw ApiException.badRequest("TOO_MANY", "질문이 너무 많아요. 연 사람의 답을 기다려 주세요");
        }
        Integer pending = jdbc.queryForObject(
                "select count(*) from meetup_questions where meetup_id = ? and member_id = ? and answer is null",
                Integer.class, meetupId, viewer.id());
        if (pending != null && pending >= MAX_PENDING_PER_MEMBER) {
            throw ApiException.badRequest("TOO_MANY", "답을 기다리는 질문이 " + MAX_PENDING_PER_MEMBER + "개예요. 답이 오면 더 물어봐 주세요");
        }
        jdbc.update("insert into meetup_questions (meetup_id, member_id, body, created_at) values (?, ?, ?, ?)", meetupId,
                viewer.id(), text, Timestamp.from(now));
        push.send(List.of(meetup.getHost().getId()), new PushMessage(PushType.QUESTION, meetup.getTitle(),
                "새 질문: " + shorten(text), "/meetups/" + meetupId + "#questions", "meetup-" + meetupId + "-question"));
        return list(viewer, meetupId);
    }

    /** 답하기 (다시 답하면 바꾼다): 연 사람 · 대학원장 */
    public QuestionList answer(LoginMember viewer, Long meetupId, Long questionId, String answer) {
        Meetup meetup = visible(viewer, meetupId);
        if (!meetup.isHostedBy(viewer.id()) && !viewer.isOwner()) {
            throw ApiException.forbidden("연 사람만 답할 수 있어요");
        }
        if (!meetup.isOpenAt(clock.instant())) {
            throw ApiException.badRequest("NOT_OPEN", "모이기 전에만 답할 수 있어요");
        }
        String text = answer == null ? "" : answer.strip();
        if (text.isEmpty()) {
            throw ApiException.badRequest("EMPTY", "답을 써 주세요");
        }
        ContentFilter.check(text);
        Long askerId = askerOf(meetupId, questionId);
        jdbc.update("update meetup_questions set answer = ?, answered_at = ? where id = ?", text,
                Timestamp.from(clock.instant()), questionId);
        push.send(List.of(askerId), new PushMessage(PushType.QUESTION, meetup.getTitle(), "연 사람이 답했어요: " + shorten(text),
                "/meetups/" + meetupId + "#questions", "meetup-" + meetupId + "-answer"));
        return list(viewer, meetupId);
    }

    public QuestionList delete(LoginMember viewer, Long meetupId, Long questionId) {
        Meetup meetup = meetups.findWithHost(meetupId).orElseThrow(() -> ApiException.notFound("3교시를 찾을 수 없어요"));
        Long askerId = askerOf(meetupId, questionId);
        if (!canDelete(meetup, viewer, askerId)) {
            throw ApiException.forbidden("삭제할 수 없어요");
        }
        jdbc.update("delete from meetup_questions where id = ?", questionId);
        return list(viewer, meetupId);
    }

    /** 3교시를 볼 수 있는 사람만 (다른 학교 · 다른 기수 전용이면 못 본다) */
    private Meetup visible(LoginMember viewer, Long meetupId) {
        Meetup meetup = meetups.findWithHost(meetupId).orElseThrow(() -> ApiException.notFound("3교시를 찾을 수 없어요"));
        if (!MeetupService.canSee(meetup, viewer) && !meetup.isHostedBy(viewer.id())) {
            throw ApiException.forbidden("이 3교시는 볼 수 없어요");
        }
        return meetup;
    }

    private Long askerOf(Long meetupId, Long questionId) {
        List<Long> found = jdbc.queryForList("select member_id from meetup_questions where id = ? and meetup_id = ?",
                Long.class, questionId, meetupId);
        if (found.isEmpty()) {
            throw ApiException.notFound("질문을 찾을 수 없어요");
        }
        return found.getFirst();
    }

    private static boolean canDelete(Meetup meetup, LoginMember viewer, Long askerId) {
        return askerId.equals(viewer.id()) || meetup.isHostedBy(viewer.id()) || MeetupService.canModerate(meetup, viewer);
    }

    private boolean blockedWithHost(Meetup meetup, Long memberId) {
        return hiddenFor(memberId).contains(meetup.getHost().getId());
    }

    /** 나와 차단 관계인 사람 (내가 막았거나 나를 막은 사람) */
    private Set<Long> hiddenFor(Long memberId) {
        Set<Long> ids = new HashSet<>(blocks.findBlockedIds(memberId));
        ids.addAll(blocks.findBlockerIds(memberId));
        return ids;
    }

    private static String shorten(String s) {
        String one = s.replaceAll("\\s+", " ");
        return one.length() > 60 ? one.substring(0, 60) + "…" : one;
    }
}
