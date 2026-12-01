package com.anam3.chat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.anam3.common.GeoPoint;

/**
 * 톡방 투표와 @멘션 저장 (ChatService 가 부른다). 투표는 누가 골랐는지 보이지 않고 수만 보인다.
 */
@Component
public class ChatPolls {

    public static final int MIN_OPTIONS = 2;
    public static final int MAX_OPTIONS = 6;
    /** 한 메시지에 부를 수 있는 원우 */
    public static final int MAX_MENTIONS = 10;

    /** 2차 카드의 장소 후보 */
    public static final int AFTER_MAX_OPTIONS = 6;

    /** 투표 선택지 하나: 몇 명이 골랐는지, 나도 골랐는지 · location: 2차 장소 위치 (없으면 null) */
    public record OptionView(Long id, String label, int count, boolean mine, GeoPoint location) {
    }

    /** 2차 카드: decidedOptionId 정한 장소 (아직이면 null) · passes "집 갈래요" 수 · passed 나도 집에 간다 */
    public record AfterView(Long decidedOptionId, int passes, boolean passed) {
    }

    /** voters: 투표한 사람 수 (여러 개 고르기면 선택지 합보다 적다) · after: 2차 카드면 2차 정보 (아니면 null) */
    public record PollView(String question, boolean multiple, boolean closed, List<OptionView> options, int voters,
            boolean voted, AfterView after) {
    }

    /** 2차 장소 후보 하나 (위치는 장소 검색에서 골랐을 때만) */
    public record PlaceOption(String label, GeoPoint location) {
    }

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public ChatPolls(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    // ---------- 투표 ----------

    public void create(Long messageId, String question, List<String> options, boolean multiple) {
        createWithPlaces(messageId, question, options.stream().map(o -> new PlaceOption(o, null)).toList(), multiple);
    }

    private void createWithPlaces(Long messageId, String question, List<PlaceOption> options, boolean multiple) {
        jdbc.update("insert into chat_polls (message_id, question, multiple) values (?, ?, ?)", messageId, question,
                multiple);
        for (int i = 0; i < options.size(); i++) {
            GeoPoint at = options.get(i).location();
            jdbc.update("insert into chat_poll_options (message_id, position, label, lat, lng) values (?, ?, ?, ?, ?)",
                    messageId, i, options.get(i).label(), at == null ? null : at.lat(), at == null ? null : at.lng());
        }
    }

    public boolean exists(Long messageId) {
        Integer n = jdbc.queryForObject("select count(*) from chat_polls where message_id = ?", Integer.class,
                messageId);
        return n != null && n > 0;
    }

    public boolean isClosed(Long messageId) {
        List<Timestamp> closed = jdbc.queryForList("select closed_at from chat_polls where message_id = ?",
                Timestamp.class, messageId);
        return !closed.isEmpty() && closed.getFirst() != null;
    }

    public boolean isMultiple(Long messageId) {
        List<Boolean> multiple = jdbc.queryForList("select multiple from chat_polls where message_id = ?",
                Boolean.class, messageId);
        return !multiple.isEmpty() && Boolean.TRUE.equals(multiple.getFirst());
    }

    /** 이 투표의 선택지 번호 */
    public Set<Long> optionIds(Long messageId) {
        return new HashSet<>(jdbc.queryForList("select id from chat_poll_options where message_id = ?", Long.class,
                messageId));
    }

    /** 고른 것을 통째로 바꾼다 (비우면 투표 취소) */
    public void vote(Long messageId, Long memberId, Collection<Long> optionIds, Instant now) {
        jdbc.update("delete from chat_poll_votes where message_id = ? and member_id = ?", messageId, memberId);
        if (!optionIds.isEmpty()) {
            // 2차 카드: 장소를 고르면 "집 갈래요"는 풀린다
            jdbc.update("delete from after_party_passes where message_id = ? and member_id = ?", messageId, memberId);
        }
        for (Long optionId : optionIds) {
            jdbc.update("insert into chat_poll_votes (option_id, member_id, message_id, created_at) values (?, ?, ?, ?)",
                    optionId, memberId, messageId, Timestamp.from(now));
        }
    }

    public void close(Long messageId, Instant now) {
        jdbc.update("update chat_polls set closed_at = ? where message_id = ? and closed_at is null", Timestamp.from(now),
                messageId);
    }

    /** 메시지마다 투표 (투표가 아닌 메시지는 없다) */
    public Map<Long, PollView> views(Collection<Long> messageIds, Long viewerId) {
        if (messageIds.isEmpty()) {
            return Map.of();
        }
        MapSqlParameterSource ids = new MapSqlParameterSource("ids", messageIds);
        Map<Long, Object[]> polls = new HashMap<>();
        named.query("select message_id, question, multiple, closed_at from chat_polls where message_id in (:ids)", ids,
                rs -> {
                    polls.put(rs.getLong("message_id"), new Object[] { rs.getString("question"),
                            rs.getBoolean("multiple"), rs.getTimestamp("closed_at") != null });
                });
        if (polls.isEmpty()) {
            return Map.of();
        }
        MapSqlParameterSource pollIds = new MapSqlParameterSource("ids", polls.keySet());
        Map<Long, LinkedHashMap<Long, String>> options = new HashMap<>();
        Map<Long, GeoPoint> places = new HashMap<>();
        named.query("select id, message_id, label, lat, lng from chat_poll_options where message_id in (:ids) order by message_id, position",
                pollIds, rs -> {
                    long id = rs.getLong("id");
                    options.computeIfAbsent(rs.getLong("message_id"), k -> new LinkedHashMap<>())
                            .put(id, rs.getString("label"));
                    GeoPoint at = GeoPoint.of(rs.getObject("lat", Double.class), rs.getObject("lng", Double.class));
                    if (at != null) {
                        places.put(id, at);
                    }
                });
        Map<Long, Integer> counts = new HashMap<>();
        Set<Long> mine = new HashSet<>();
        Map<Long, Set<Long>> voters = new HashMap<>();
        named.query("select option_id, member_id, message_id from chat_poll_votes where message_id in (:ids)", pollIds,
                rs -> {
                    long option = rs.getLong("option_id");
                    long member = rs.getLong("member_id");
                    counts.merge(option, 1, Integer::sum);
                    voters.computeIfAbsent(rs.getLong("message_id"), k -> new HashSet<>()).add(member);
                    if (member == viewerId) {
                        mine.add(option);
                    }
                });
        Map<Long, AfterView> afters = afterViews(polls.keySet(), viewerId);
        Map<Long, PollView> out = new HashMap<>();
        polls.forEach((messageId, p) -> {
            List<OptionView> list = new ArrayList<>();
            options.getOrDefault(messageId, new LinkedHashMap<>()).forEach((id, label) -> list
                    .add(new OptionView(id, label, counts.getOrDefault(id, 0), mine.contains(id), places.get(id))));
            Set<Long> who = voters.getOrDefault(messageId, Set.of());
            out.put(messageId, new PollView((String) p[0], (Boolean) p[1], (Boolean) p[2], list, who.size(),
                    who.contains(viewerId), afters.get(messageId)));
        });
        return out;
    }

    // ---------- 2차 ----------

    /** 이 3교시의 2차 카드 (투표 메시지 번호). 없으면 null */
    public Long afterMessageOf(Long meetupId) {
        List<Long> found = jdbc.queryForList("select message_id from after_parties where meetup_id = ?", Long.class,
                meetupId);
        return found.isEmpty() ? null : found.getFirst();
    }

    /** 2차 카드를 연다. 장소는 여러 곳 고를 수 있다 (어디든 좋아요). 지운 카드가 있었으면 새 카드로 바꾼다 */
    public void startAfter(Long meetupId, Long messageId, String question, List<PlaceOption> options) {
        createWithPlaces(messageId, question, options, true);
        jdbc.update("delete from after_parties where meetup_id = ?", meetupId);
        jdbc.update("insert into after_parties (meetup_id, message_id) values (?, ?)", meetupId, messageId);
    }

    public boolean isAfter(Long messageId) {
        Integer n = jdbc.queryForObject("select count(*) from after_parties where message_id = ?", Integer.class,
                messageId);
        return n != null && n > 0;
    }

    /** "집 갈래요" (pass=false 면 취소). 집에 가면 고른 장소는 풀린다 */
    public void pass(Long messageId, Long memberId, boolean pass) {
        jdbc.update("delete from after_party_passes where message_id = ? and member_id = ?", messageId, memberId);
        if (pass) {
            jdbc.update("delete from chat_poll_votes where message_id = ? and member_id = ?", messageId, memberId);
            jdbc.update("insert into after_party_passes (message_id, member_id) values (?, ?)", messageId, memberId);
        }
    }

    /** 2차 장소: optionId 를 골랐으면 그것, 아니면 가장 많이 고른 곳 (같으면 먼저 올린 곳). 정할 곳이 없으면 null */
    public Long winner(Long messageId, Long optionId) {
        if (optionId != null) {
            return optionIds(messageId).contains(optionId) ? optionId : null;
        }
        List<Long> top = jdbc.queryForList("""
                select o.id from chat_poll_options o
                join chat_poll_votes v on v.option_id = o.id
                where o.message_id = ?
                group by o.id, o.position
                order by count(*) desc, o.position
                """, Long.class, messageId);
        return top.isEmpty() ? null : top.getFirst();
    }

    /** 장소를 정한다: 투표를 마감하고 정한 곳을 남긴다 */
    public void decide(Long messageId, Long optionId, Instant now) {
        close(messageId, now);
        jdbc.update("update after_parties set decided_option_id = ?, decided_at = ? where message_id = ?", optionId,
                Timestamp.from(now), messageId);
    }

    public String label(Long optionId) {
        return jdbc.queryForObject("select label from chat_poll_options where id = ?", String.class, optionId);
    }

    /** 이 2차에 가는 사람 (장소를 하나라도 고른 사람) */
    public int goingCount(Long messageId) {
        Integer n = jdbc.queryForObject("select count(distinct member_id) from chat_poll_votes where message_id = ?",
                Integer.class, messageId);
        return n == null ? 0 : n;
    }

    private Map<Long, AfterView> afterViews(Collection<Long> messageIds, Long viewerId) {
        Map<Long, Long> decided = new HashMap<>();
        Set<Long> afterIds = new HashSet<>();
        named.query("select message_id, decided_option_id from after_parties where message_id in (:ids)",
                new MapSqlParameterSource("ids", messageIds), rs -> {
                    long id = rs.getLong("message_id");
                    afterIds.add(id);
                    Long option = rs.getObject("decided_option_id", Long.class);
                    if (option != null) {
                        decided.put(id, option);
                    }
                });
        if (afterIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Integer> passes = new HashMap<>();
        Set<Long> mine = new HashSet<>();
        named.query("select message_id, member_id from after_party_passes where message_id in (:ids)",
                new MapSqlParameterSource("ids", afterIds), rs -> {
                    long id = rs.getLong("message_id");
                    passes.merge(id, 1, Integer::sum);
                    if (rs.getLong("member_id") == viewerId) {
                        mine.add(id);
                    }
                });
        Map<Long, AfterView> out = new HashMap<>();
        afterIds.forEach(id -> out.put(id, new AfterView(decided.get(id), passes.getOrDefault(id, 0), mine.contains(id))));
        return out;
    }

    // ---------- @멘션 ----------

    public void mention(Long messageId, Collection<Long> memberIds) {
        for (Long id : memberIds) {
            jdbc.update("insert into chat_mentions (message_id, member_id) values (?, ?)", messageId, id);
        }
    }

    /** 메시지마다 부른 원우 번호 */
    public Map<Long, List<Long>> mentions(Collection<Long> messageIds) {
        if (messageIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Long>> out = new HashMap<>();
        named.query("select message_id, member_id from chat_mentions where message_id in (:ids) order by member_id",
                new MapSqlParameterSource("ids", messageIds), rs -> {
                    out.computeIfAbsent(rs.getLong("message_id"), k -> new ArrayList<>()).add(rs.getLong("member_id"));
                });
        return out;
    }
}
