package com.anam3.meetup;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetupRepository extends JpaRepository<Meetup, Long> {

    /** 참여/나가기 동시 요청으로 정원이 넘치지 않게 행을 잠그고 가져온다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Meetup m where m.id = :id")
    Optional<Meetup> findByIdForUpdate(@Param("id") Long id);

    @Query("select m from Meetup m join fetch m.host join fetch m.school where m.id = :id")
    Optional<Meetup> findWithHost(@Param("id") Long id);

    /**
     * 아직 모이기 전인 3교시 (무산 여부는 서비스에서 걸러낸다).
     * <ul>
     *   <li>federated=false: 우리 학교 게시판 — 이 학교 3교시 중 연합이 아닌 것. 다른 기수 전용은 빼고
     *       (그 학교 교수·대학원장은 allCohorts=true 로 모두 본다)</li>
     *   <li>federated=true: 연합 게시판 — 다섯 학교의 연합 3교시 전부</li>
     * </ul>
     */
    @Query("""
            select m from Meetup m join fetch m.host join fetch m.school
            where m.canceled = false and m.meetAt > :now and m.federated = :federated
              and (m.federated = true
                   or (m.school.id = :schoolId
                       and (:allCohorts = true or m.onlyCohort is null
                            or (m.onlyCohort = :cohort
                                and (m.onlyGraduateSchool is null or m.onlyGraduateSchool = :graduateSchool)))))
            order by m.meetAt asc
            """)
    List<Meetup> findUpcoming(@Param("now") Instant now, @Param("federated") boolean federated,
            @Param("schoolId") Long schoolId, @Param("cohort") int cohort,
            @Param("graduateSchool") String graduateSchool, @Param("allCohorts") boolean allCohorts,
            Pageable pageable);

    /**
     * 성사되어 실제로 모인 3교시 (게시판 구분은 findUpcoming 과 같다).
     * 최소 인원이 없는(무조건 진행) 3교시는 2명 이상 모였을 때만 친다.
     */
    @Query("""
            select m from Meetup m join fetch m.host join fetch m.school
            where m.canceled = false and m.meetAt <= :now and m.participantCount >= coalesce(m.minPeople, 2)
              and m.federated = :federated
              and (m.federated = true
                   or (m.school.id = :schoolId
                       and (:allCohorts = true or m.onlyCohort is null
                            or (m.onlyCohort = :cohort
                                and (m.onlyGraduateSchool is null or m.onlyGraduateSchool = :graduateSchool)))))
            order by m.meetAt desc
            """)
    List<Meetup> findPastConfirmed(@Param("now") Instant now, @Param("federated") boolean federated,
            @Param("schoolId") Long schoolId, @Param("cohort") int cohort,
            @Param("graduateSchool") String graduateSchool, @Param("allCohorts") boolean allCohorts,
            Pageable pageable);

    /** 관리 화면: 대학원장은 모든 학교 */
    @Query("select m from Meetup m join fetch m.host join fetch m.school order by m.meetAt desc")
    List<Meetup> findAllWithHost(Pageable pageable);

    /** 대학원장 후기 통계: 모임 시간이 since 이후, now 이전인 3교시 (취소 포함) */
    @Query("select m from Meetup m join fetch m.school where m.meetAt >= :since and m.meetAt < :now")
    List<Meetup> findPastWithSchool(@Param("since") Instant since, @Param("now") Instant now);

    /** 관리 화면: 교수는 자기 학교 3교시 (자기 학교 원우가 연 연합 3교시 포함) */
    @Query("""
            select m from Meetup m join fetch m.host join fetch m.school
            where m.school.id = :schoolId
            order by m.meetAt desc
            """)
    List<Meetup> findAllWithHost(@Param("schoolId") Long schoolId, Pageable pageable);

    /** 관리 화면 찾기 (대학원장): 제목·장소에 q 가 든 3교시. q 는 소문자 + 앞뒤 % */
    @Query("""
            select m from Meetup m join fetch m.host join fetch m.school
            where lower(m.title) like :q or lower(m.place) like :q
            order by m.meetAt desc
            """)
    List<Meetup> searchWithHost(@Param("q") String q, Pageable pageable);

    /** 관리 화면 찾기 (교수): 자기 학교 3교시 중 제목·장소에 q 가 든 것 */
    @Query("""
            select m from Meetup m join fetch m.host join fetch m.school
            where m.school.id = :schoolId and (lower(m.title) like :q or lower(m.place) like :q)
            order by m.meetAt desc
            """)
    List<Meetup> searchWithHost(@Param("schoolId") Long schoolId, @Param("q") String q, Pageable pageable);

    /**
     * 내가 연, 아직 열려 있는 3교시 id (탈퇴·이용 제한 때 취소한다).
     * 엔티티가 아니라 id만 읽는다 — 먼저 읽어 두면 잠글 때 예전 값이 그대로 남는다
     */
    @Query("select m.id from Meetup m where m.host.id = :hostId and m.canceled = false and m.meetAt > :now")
    List<Long> findOpenHostedIds(@Param("hostId") Long hostId, @Param("now") Instant now);

    long countBySchoolId(Long schoolId);

    /** 관리 화면 원우 활동: since 뒤로 이 원우가 연 3교시 수 (canceledOnly 면 그중 취소한 것) */
    @Query("""
            select count(m) from Meetup m
            where m.host.id = :hostId and m.createdAt >= :since and (:canceledOnly = false or m.canceled = true)
            """)
    long countHostedSince(@Param("hostId") Long hostId, @Param("since") Instant since,
            @Param("canceledOnly") boolean canceledOnly);

    /** 모집 마감이 곧(until 전)인데 아직 최소 인원이 안 모였고, 마감 알림을 안 보낸 3교시 */
    @Query("""
            select m from Meetup m
            where m.canceled = false and m.deadlineRemindedAt is null and m.minPeople is not null
              and m.participantCount < m.minPeople and m.deadlineAt > :now and m.deadlineAt <= :until
            """)
    List<Meetup> findDueForDeadlineReminder(@Param("now") Instant now, @Param("until") Instant until);

    /** 마감 알림을 보냈다고 적는다. 이미 적혀 있으면 0 (서버가 둘이어도 한 번만 보낸다) */
    @Modifying
    @Query("update Meetup m set m.deadlineRemindedAt = :now where m.id = :id and m.deadlineRemindedAt is null")
    int markDeadlineReminded(@Param("id") Long id, @Param("now") Instant now);

    /** 모임 시간이 from ~ until 사이인 성사된 3교시 중 1시간 전 알림을 안 보낸 것 (최소 인원이 없으면 2명 이상) */
    @Query("""
            select m from Meetup m
            where m.canceled = false and m.meetRemindedAt is null
              and m.participantCount >= coalesce(m.minPeople, 2)
              and m.meetAt > :from and m.meetAt <= :until
            """)
    List<Meetup> findDueForMeetReminder(@Param("from") Instant from, @Param("until") Instant until);

    /** 1시간 전 알림을 보냈다고 적는다. 이미 적혀 있으면 0 (서버가 둘이어도 한 번만 보낸다) */
    @Modifying
    @Query("update Meetup m set m.meetRemindedAt = :now where m.id = :id and m.meetRemindedAt is null")
    int markMeetReminded(@Param("id") Long id, @Param("now") Instant now);

    /** 모임 시간이 from ~ until 사이인 성사된 3교시 중 10분 전 알림을 안 보낸 것 */
    @Query("""
            select m from Meetup m
            where m.canceled = false and m.soonRemindedAt is null
              and m.participantCount >= coalesce(m.minPeople, 2)
              and m.meetAt > :from and m.meetAt <= :until
            """)
    List<Meetup> findDueForSoonReminder(@Param("from") Instant from, @Param("until") Instant until);

    /** 10분 전 알림을 보냈다고 적는다. 이미 적혀 있으면 0 (서버가 둘이어도 한 번만 보낸다) */
    @Modifying
    @Query("update Meetup m set m.soonRemindedAt = :now where m.id = :id and m.soonRemindedAt is null")
    int markSoonReminded(@Param("id") Long id, @Param("now") Instant now);

    // ---- 알림 작업이 다음에 DB 를 볼 때 (그때까지 DB 를 쉬게 한다): 위 세 알림을 기다리는 3교시 중 after 뒤로 가장 이른 시각 ----

    /** 마감 알림을 기다리는 3교시 중 after 뒤로 가장 이른 모집 마감 */
    @Query("""
            select min(m.deadlineAt) from Meetup m
            where m.canceled = false and m.deadlineRemindedAt is null and m.minPeople is not null
              and m.participantCount < m.minPeople and m.deadlineAt > :after
            """)
    Instant firstDeadlineToRemind(@Param("after") Instant after);

    /** 1시간 전 알림을 기다리는 성사된 3교시 중 after 뒤로 가장 이른 모임 시간 */
    @Query("""
            select min(m.meetAt) from Meetup m
            where m.canceled = false and m.meetRemindedAt is null
              and m.participantCount >= coalesce(m.minPeople, 2) and m.meetAt > :after
            """)
    Instant firstMeetToRemind(@Param("after") Instant after);

    /** 10분 전 알림을 기다리는 성사된 3교시 중 after 뒤로 가장 이른 모임 시간 */
    @Query("""
            select min(m.meetAt) from Meetup m
            where m.canceled = false and m.soonRemindedAt is null
              and m.participantCount >= coalesce(m.minPeople, 2) and m.meetAt > :after
            """)
    Instant firstMeetToRemindSoon(@Param("after") Instant after);

    boolean existsByAnnouncePendingTrue();

    /** 밤에 열려서 새 3교시 알림을 아침으로 미룬 3교시 */
    @Query("select m from Meetup m join fetch m.host join fetch m.school where m.announcePending = true order by m.id")
    List<Meetup> findHeldAnnouncements();

    /** 미룬 알림을 이제 처리했다고 적는다. 이미 처리됐으면 0 (서버가 둘이어도 한 번만 보낸다) */
    @Modifying
    @Query("update Meetup m set m.announcePending = false where m.id = :id and m.announcePending = true")
    int releaseHeldAnnouncement(@Param("id") Long id);

    /** 성사된(최소 인원이 모인) 3교시 수. 최소 인원이 없으면 2명 이상 모였을 때만 친다 */
    @Query("select count(m) from Meetup m where m.canceled = false and m.participantCount >= coalesce(m.minPeople, 2)")
    long countConfirmed();

    @Query("""
            select count(m) from Meetup m
            where m.school.id = :schoolId and m.canceled = false and m.participantCount >= coalesce(m.minPeople, 2)
            """)
    long countConfirmed(@Param("schoolId") Long schoolId);

    /** 랭킹(성사율): 모임 시간이 since ~ now 인 3교시 (취소 포함 — 취소도 성사 못 한 것으로 센다) */
    @Query("""
            select new com.anam3.ranking.RankingHosted(m.host.id, m.canceled, m.participantCount, m.minPeople)
            from Meetup m
            where m.meetAt < :now and m.meetAt >= :since
            """)
    List<com.anam3.ranking.RankingHosted> findHosted(@Param("since") Instant since, @Param("now") Instant now);

    /**
     * 장소 추천: 우리 학교 3교시에서 쓴 장소를 많이 쓴 순서로 (취소 빼고, 내가 볼 수 없는 다른 기수 전용 빼고).
     * 같은 횟수면 최근에 쓴 것부터
     */
    @Query("""
            select m.place from Meetup m
            where m.school.id = :schoolId and m.canceled = false and m.createdAt >= :since
              and (m.onlyCohort is null
                   or (m.onlyCohort = :cohort and (m.onlyGraduateSchool is null or m.onlyGraduateSchool = :graduateSchool)))
            group by m.place
            order by count(m) desc, max(m.createdAt) desc
            """)
    List<String> findPopularPlaces(@Param("schoolId") Long schoolId, @Param("cohort") int cohort,
            @Param("graduateSchool") String graduateSchool, @Param("since") Instant since, Pageable pageable);

    /** 장소 추천의 위치: 이 이름들로 열면서 장소 검색에서 위치를 고른 3교시 (최근 것부터) */
    @Query("""
            select m from Meetup m
            where m.school.id = :schoolId and m.canceled = false and m.place in :names and m.lat is not null
              and (m.onlyCohort is null
                   or (m.onlyCohort = :cohort and (m.onlyGraduateSchool is null or m.onlyGraduateSchool = :graduateSchool)))
            order by m.createdAt desc
            """)
    List<Meetup> findLocatedByPlaces(@Param("schoolId") Long schoolId, @Param("cohort") int cohort,
            @Param("graduateSchool") String graduateSchool, @Param("names") Collection<String> names);

    /** 정기 3교시의 가장 최근 회차 (다음 회차의 본) */
    @Query("select m from Meetup m join fetch m.host where m.seriesId = :seriesId order by m.meetAt desc, m.id desc")
    List<Meetup> findLatestInSeries(@Param("seriesId") Long seriesId, org.springframework.data.domain.Pageable page);
}
