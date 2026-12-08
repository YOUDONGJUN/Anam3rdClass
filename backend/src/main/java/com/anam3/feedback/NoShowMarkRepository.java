package com.anam3.feedback;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NoShowMarkRepository extends JpaRepository<NoShowMark, Long> {

    /** 이 3교시에서 이 원우를 "안 온 원우"로 고른 서로 다른 원우 수 */
    @Query("select count(distinct n.reporterId) from NoShowMark n where n.meetupId = :meetupId and n.memberId = :memberId")
    long countReporters(@Param("meetupId") Long meetupId, @Param("memberId") Long memberId);

    /** 관리 화면: 이 원우가 since 뒤로 "안 온 원우"로 골린 수 (3교시마다 한 번) */
    @Query("select count(distinct n.meetupId) from NoShowMark n where n.memberId = :memberId and n.createdAt >= :since")
    long countMarkedMeetups(@Param("memberId") Long memberId, @Param("since") Instant since);

    /** 3교시를 지울 때 */
    @Modifying
    @Query("delete from NoShowMark n where n.meetupId = :meetupId")
    int deleteByMeetupId(@Param("meetupId") Long meetupId);
}
