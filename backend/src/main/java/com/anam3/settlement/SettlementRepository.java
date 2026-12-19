package com.anam3.settlement;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    @Query("select s from Settlement s join fetch s.payer where s.meetup.id = :meetupId")
    Optional<Settlement> findByMeetupId(@Param("meetupId") Long meetupId);

    /** 고치기 · 보냄 표시가 겹치지 않게 잠그고 가져온다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Settlement s where s.meetup.id = :meetupId")
    Optional<Settlement> findByMeetupIdForUpdate(@Param("meetupId") Long meetupId);

    /** 밤이라 아침으로 미룬 알림이 있는 정산 */
    @Query("""
            select s from Settlement s join fetch s.meetup join fetch s.payer
            where s.requestPending = true or s.donePending = true
            order by s.id
            """)
    List<Settlement> findHeld();

    /** 미룬 알림을 이제 처리했다고 적는다. 이미 처리됐으면 0 (서버가 둘이어도 한 번만 보낸다) */
    @Modifying
    @Query("""
            update Settlement s set s.requestPending = false, s.donePending = false
            where s.id = :id and (s.requestPending = true or s.donePending = true)
            """)
    int releaseHeld(@Param("id") Long id);

    /** 저절로 다시 알릴 정산: 안 끝났고, 켜 두었고, 아직 안 했고, createdBefore 전에 만들었고, remindedBefore 전에 마지막으로 알렸다 */
    @Query("""
            select s from Settlement s join fetch s.meetup join fetch s.payer
            where s.doneAt is null and s.closedAt is null and s.autoRemind = true and s.autoRemindedAt is null
              and s.createdAt <= :createdBefore and s.remindedAt <= :remindedBefore
            order by s.id
            """)
    List<Settlement> findDueForAutoRemind(@Param("createdBefore") java.time.Instant createdBefore,
            @Param("remindedBefore") java.time.Instant remindedBefore);

    /** 저절로 다시 알리기를 기다리는 정산의 [만든 때, 마지막으로 알린 때] (알림 작업이 다음에 DB 를 볼 때를 정한다) */
    @Query("""
            select s.createdAt, s.remindedAt from Settlement s
            where s.doneAt is null and s.closedAt is null and s.autoRemind = true and s.autoRemindedAt is null
            """)
    List<Object[]> findAutoRemindTimes();

    boolean existsByRequestPendingTrueOrDonePendingTrue();

    /** 이 원우가 계산한, 아직 안 끝난 정산 (탈퇴할 때 닫는다) */
    @Query("""
            select s from Settlement s join fetch s.meetup
            where s.payer.id = :memberId and s.doneAt is null and s.closedAt is null
            """)
    List<Settlement> findOpenPaidBy(@Param("memberId") Long memberId);

    @Modifying
    @Query("delete from Settlement s where s.meetup.id = :meetupId")
    int deleteByMeetupId(@Param("meetupId") Long meetupId);
}
