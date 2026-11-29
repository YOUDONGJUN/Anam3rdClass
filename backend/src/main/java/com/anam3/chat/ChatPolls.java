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

/**
 * 톡방 투표와 @멘션 저장 (ChatService 가 부른다). 투표는 누가 골랐는지 보이지 않고 수만 보인다.
 */
@Component
public class ChatPolls {

    public static final int MIN_OPTIONS = 2;
    public static final int MAX_OPTIONS = 6;
    /** 한 메시지에 부를 수 있는 원우 */
    public static final int MAX_MENTIONS = 10;

    /** 투표 선택지 하나: 몇 명이 골랐는지, 나도 골랐는지 */
    public record OptionView(Long id, String label, int count, boolean mine) {
    }

    /** voters: 투표한 사람 수 (여러 개 고르기면 선택지 합보다 적다) */
    public record PollView(String question, boolean multiple, boolean closed, List<OptionView> options, int voters,
            boolean voted) {
    }

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public ChatPolls(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    // ---------- 투표 ----------

    public void create(Long messageId, String question, List<String> options, boolean multiple) {
        jdbc.update("insert into chat_polls (message_id, question, multiple) values (?, ?, ?)", messageId, question,
                multiple);
        for (int i = 0; i < options.size(); i++) {
            jdbc.update("insert into chat_poll_options (message_id, position, label) values (?, ?, ?)", messageId, i,
                    options.get(i));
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
        named.query("select id, message_id, label from chat_poll_options where message_id in (:ids) order by message_id, position",
                pollIds, rs -> {
                    options.computeIfAbsent(rs.getLong("message_id"), k -> new LinkedHashMap<>())
                            .put(rs.getLong("id"), rs.getString("label"));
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
        Map<Long, PollView> out = new HashMap<>();
        polls.forEach((messageId, p) -> {
            List<OptionView> list = new ArrayList<>();
            options.getOrDefault(messageId, new LinkedHashMap<>()).forEach((id, label) -> list
                    .add(new OptionView(id, label, counts.getOrDefault(id, 0), mine.contains(id))));
            Set<Long> who = voters.getOrDefault(messageId, Set.of());
            out.put(messageId, new PollView((String) p[0], (Boolean) p[1], (Boolean) p[2], list, who.size(),
                    who.contains(viewerId)));
        });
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
