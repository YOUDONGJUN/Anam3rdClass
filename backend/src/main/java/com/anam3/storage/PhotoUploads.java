package com.anam3.storage;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.chat.ChatDtos.UploadTicket;
import com.anam3.common.ApiException;

/**
 * 사진 올릴 주소(서명된 주소) 발급과 정리.
 * <ul>
 *   <li>한 사람이 1시간에 받을 수 있는 주소는 HOURLY_LIMIT 장까지 — 주소만 잔뜩 받아 저장소를 채우지 못하게</li>
 *   <li>주소를 받은 사람만 그 사진을 톡·추억으로 보낼 수 있다</li>
 *   <li>받고 하루가 지나도록 보내지 않은 사진은 저장소에서 지운다 (purge, 하루 한 번)</li>
 * </ul>
 */
@Component
public class PhotoUploads {

    private static final Logger log = LoggerFactory.getLogger(PhotoUploads.class);
    /** 한 사람이 1시간에 받을 수 있는 올릴 주소 (톡 하루 30장 · 추억 3교시마다 10장보다 넉넉하게) */
    public static final int HOURLY_LIMIT = 60;
    /** 이만큼 지나도록 보내지 않은 사진은 지운다 (올리는 주소는 15분만 쓸 수 있다) */
    static final Duration UNUSED_KEEP = Duration.ofDays(1);
    /** 보낸 기록은 이만큼만 둔다 (횟수 제한을 세는 데만 쓴다) */
    static final Duration USED_KEEP = Duration.ofDays(2);
    private static final int PURGE_BATCH = 500;

    private final JdbcTemplate jdbc;
    private final PhotoStorage storage;
    private final Clock clock;

    public PhotoUploads(JdbcTemplate jdbc, PhotoStorage storage, Clock clock) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.clock = clock;
    }

    /** 올릴 주소를 받는다 (종류는 미리 확인했다) */
    @Transactional
    public List<UploadTicket> issue(Long memberId, PhotoKeys.Purpose purpose, Long meetupId, List<String> contentTypes) {
        Instant now = clock.instant();
        Integer recent = jdbc.queryForObject(
                "select count(*) from photo_uploads where member_id = ? and created_at > ?", Integer.class, memberId,
                Timestamp.from(now.minus(Duration.ofHours(1))));
        if ((recent == null ? 0 : recent) + contentTypes.size() > HOURLY_LIMIT) {
            throw ApiException.badRequest("TOO_MANY_UPLOADS", "사진을 너무 많이 올리고 있어요. 잠시 후 다시 올려 주세요");
        }
        List<UploadTicket> tickets = new ArrayList<>();
        for (String type : contentTypes) {
            String key = PhotoKeys.create(purpose, meetupId, type);
            jdbc.update("insert into photo_uploads (storage_key, member_id, created_at) values (?, ?, ?)", key, memberId,
                    Timestamp.from(now));
            tickets.add(new UploadTicket(key, storage.uploadUrl(key, type), type));
        }
        return tickets;
    }

    /** 보낸다: 이 사람이 받은 주소이고 아직 보내지 않은 사진이어야 한다 (보내는 트랜잭션 안에서 부른다) */
    public void claim(Long memberId, String key) {
        int updated = jdbc.update(
                "update photo_uploads set used_at = ? where storage_key = ? and member_id = ? and used_at is null",
                Timestamp.from(clock.instant()), key, memberId);
        if (updated == 0) {
            throw ApiException.badRequest("PHOTO_KEY", "사진을 다시 올려 주세요");
        }
    }

    /** 하루 한 번: 보내지 않은 사진을 저장소에서 지우고, 오래된 기록을 지운다. 지운 사진 수 */
    @Transactional
    public int purge() {
        Instant now = clock.instant();
        List<String> unused = jdbc.queryForList(
                "select storage_key from photo_uploads where used_at is null and created_at < ? order by created_at",
                String.class, Timestamp.from(now.minus(UNUSED_KEEP)));
        int removed = 0;
        for (String key : unused.stream().limit(PURGE_BATCH).toList()) {
            try {
                storage.delete(key);
                jdbc.update("delete from photo_uploads where storage_key = ?", key);
                removed++;
            } catch (RuntimeException e) {
                log.warn("보내지 않은 사진 {} 을 지우지 못했습니다: {}", key, e.getMessage());
            }
        }
        jdbc.update("delete from photo_uploads where used_at is not null and created_at < ?",
                Timestamp.from(now.minus(USED_KEEP)));
        return removed;
    }
}
