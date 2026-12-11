package com.anam3.place;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.anam3.meetup.Meetup;

public interface PlaceFavoriteRepository extends JpaRepository<PlaceFavorite, Long> {

    /** 내 단골, 최근에 넣은 것부터 */
    List<PlaceFavorite> findByMemberIdOrderByCreatedAtDescIdDesc(Long memberId);

    Optional<PlaceFavorite> findByMemberIdAndNameKey(Long memberId, String nameKey);

    long countByMemberId(Long memberId);

    /** 가게 모음: 우리 학교에서 실제로 모였던 3교시의 장소별 횟수 · 마지막으로 모인 때 (많은 순) */
    @Query("""
            select new com.anam3.place.PlaceVisits(m.place, count(m), max(m.meetAt))
            from Meetup m
            where m.school.id = :schoolId and m.canceled = false
              and m.meetAt <= :now and m.meetAt >= :since
              and m.participantCount >= coalesce(m.minPeople, 2)
              and (m.onlyCohort is null
                   or (m.onlyCohort = :cohort and (m.onlyGraduateSchool is null or m.onlyGraduateSchool = :graduateSchool)))
            group by m.place
            order by count(m) desc, max(m.meetAt) desc
            """)
    List<PlaceVisits> countVisits(@Param("schoolId") Long schoolId, @Param("cohort") int cohort,
            @Param("graduateSchool") String graduateSchool, @Param("now") Instant now, @Param("since") Instant since, Pageable pageable);

    /** 그 장소들로 연 3교시 중 위치나 지도 링크가 있는 것 (최근 것부터) */
    @Query("""
            select m from Meetup m
            where m.school.id = :schoolId and m.canceled = false and m.place in :names
              and (m.lat is not null or m.placeUrl is not null)
            order by m.meetAt desc
            """)
    List<Meetup> findLocated(@Param("schoolId") Long schoolId, @Param("names") Collection<String> names);

    /** 그 장소들에서 모인 3교시의 후기 만족도 개수 (장소 · 만족도별) */
    @Query("""
            select new com.anam3.place.PlaceRatingCount(m.place, f.rating, count(f))
            from MeetupFeedback f join f.meetup m
            where m.school.id = :schoolId and m.canceled = false and m.place in :names and f.rating is not null
            group by m.place, f.rating
            """)
    List<PlaceRatingCount> countRatings(@Param("schoolId") Long schoolId, @Param("names") Collection<String> names);
}
