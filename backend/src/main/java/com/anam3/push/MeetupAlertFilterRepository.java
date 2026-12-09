package com.anam3.push;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetupAlertFilterRepository extends JpaRepository<MeetupAlertFilter, Long> {

    /** 한 학교 원우의 거르기 */
    @Query("select f from MeetupAlertFilter f where f.memberId in (select m.id from Member m where m.school.id = :schoolId)")
    List<MeetupAlertFilter> findOfSchool(@Param("schoolId") Long schoolId);

    /**
     * 지역 고르기 칸: 이 학교 원우가 볼 수 있는 3교시(우리 학교 · 연합)가 열렸던 지역, 많은 순
     */
    @Query("""
            select new com.anam3.push.AlertRegionCount(m.region, count(m))
            from Meetup m
            where m.canceled = false and m.region is not null and m.meetAt >= :since
              and (m.federated = true or m.school.id = :schoolId)
            group by m.region
            order by count(m) desc, m.region asc
            """)
    List<AlertRegionCount> countRegions(@Param("schoolId") Long schoolId,
            @Param("since") Instant since, Pageable pageable);
}
