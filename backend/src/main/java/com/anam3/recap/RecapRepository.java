package com.anam3.recap;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.anam3.meetup.Meetup;
import com.anam3.meetup.Participation;

/** 내 3교시 돌아보기에 쓰는 읽기 */
public interface RecapRepository extends Repository<Participation, Long> {

    /** 내가 실제로 함께한 3교시: 성사 · 모임 시간이 지남 · 취소 아님 · 내가 노쇼가 아님 (오래된 것부터) */
    @Query("""
            select m from Participation p join p.meetup m
            where p.member.id = :memberId and p.noShow = false and m.canceled = false and m.meetAt <= :now
              and m.participantCount >= coalesce(m.minPeople, 2)
            order by m.meetAt asc, m.id asc
            """)
    List<Meetup> findMet(@Param("memberId") Long memberId, @Param("now") Instant now);

    /** 그 3교시들에 나와 함께한 원우 (노쇼 빼고) */
    @Query("""
            select p from Participation p join fetch p.member
            where p.meetup.id in :meetupIds and p.member.id <> :memberId and p.noShow = false
            """)
    List<Participation> findCompanions(@Param("memberId") Long memberId,
            @Param("meetupIds") Collection<Long> meetupIds);
}
