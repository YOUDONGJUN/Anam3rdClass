package com.anam3.meetup;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetupKickRepository extends JpaRepository<MeetupKick, Long> {

    boolean existsByMeetupIdAndMemberId(Long meetupId, Long memberId);

    /** 관리 화면 원우 활동: since 뒤로 이 원우가 3교시에서 내보내진 수 */
    @Query("select count(k) from MeetupKick k where k.memberId = :memberId and k.kickedAt >= :since")
    long countSince(@Param("memberId") Long memberId, @Param("since") Instant since);
}
