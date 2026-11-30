package com.anam3.push;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.anam3.member.MemberStatus;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** 내 알림, 최근 것부터 */
    @Query("select n from Notification n where n.member.id = :memberId order by n.createdAt desc, n.id desc")
    List<Notification> findRecent(@Param("memberId") Long memberId, Pageable page);

    @Query("select count(n) from Notification n where n.member.id = :memberId and n.readAt is null")
    long countUnread(@Param("memberId") Long memberId);

    /** 안 읽은 수를 종류별로 (알림함 탭 숫자 · 종 숫자) */
    @Query("select n.type, count(n) from Notification n where n.member.id = :memberId and n.readAt is null group by n.type")
    List<Object[]> countUnreadByType(@Param("memberId") Long memberId);

    /** 이 회원들의 같은 묶음 알림, 최근 것부터 (새 알림으로 바꿔 쓴다) */
    @Query("select n from Notification n where n.member.id in :memberIds and n.tag = :tag"
            + " order by n.createdAt desc, n.id desc")
    List<Notification> findByTag(@Param("memberIds") Collection<Long> memberIds, @Param("tag") String tag);

    /** 이 중 활동 중인 회원 (탈퇴·차단된 회원의 알림함에는 담지 않는다) */
    @Query("select m.id from Member m where m.id in :memberIds and m.status = :active")
    List<Long> findActiveMemberIds(@Param("memberIds") Collection<Long> memberIds,
            @Param("active") MemberStatus active);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.member.id = :memberId and n.readAt is null"
            + " and n.createdAt <= :upTo")
    int markReadUpTo(@Param("memberId") Long memberId, @Param("upTo") Instant upTo, @Param("now") Instant now);

    /** 이 종류들만 upTo 까지 읽음 (알림함 탭의 모두 읽음 · 열면 톡 말고 읽음) */
    @Modifying
    @Query("update Notification n set n.readAt = :now where n.member.id = :memberId and n.readAt is null"
            + " and n.createdAt <= :upTo and n.type in :types")
    int markReadUpTo(@Param("memberId") Long memberId, @Param("upTo") Instant upTo, @Param("now") Instant now,
            @Param("types") Collection<PushType> types);

    /** 이 주소로 가는 안 읽은 알림을 읽음 (톡방에 들어갔다) */
    @Modifying
    @Query("update Notification n set n.readAt = :now where n.member.id = :memberId and n.readAt is null"
            + " and n.path = :path")
    int markReadByPath(@Param("memberId") Long memberId, @Param("path") String path, @Param("now") Instant now);

    @Modifying
    @Query("delete from Notification n where n.member.id = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);

    @Modifying
    @Query("delete from Notification n where n.path = :path or n.path = concat(:path, '/chat')")
    int deleteByPath(@Param("path") String path);

    @Modifying
    @Query("delete from Notification n where n.createdAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
