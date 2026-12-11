package com.anam3.push;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.anam3.member.MemberStatus;

public interface PushDeviceRepository extends JpaRepository<PushDevice, Long> {

    Optional<PushDevice> findByToken(String token);

    /** 이 회원의 기기, 최근에 연 것부터 */
    @Query("select d from PushDevice d where d.member.id = :memberId order by d.lastSeenAt desc, d.id desc")
    List<PushDevice> findAllOfMember(@Param("memberId") Long memberId);

    /** 이 회원들의 기기 (활동 중인 회원만) */
    @Query("""
            select new com.anam3.push.PushTarget(m.id, m.pushOff, d.token, d.platform, d.p256dh, d.authSecret)
            from PushDevice d join d.member m
            where m.id in :memberIds and m.status = :active
            """)
    List<PushTarget> findTargets(@Param("memberIds") Collection<Long> memberIds,
            @Param("active") MemberStatus active);

    /** 한 학교 원우 모두의 기기 (활동 중인 회원만) */
    @Query("""
            select new com.anam3.push.PushTarget(m.id, m.pushOff, d.token, d.platform, d.p256dh, d.authSecret)
            from PushDevice d join d.member m
            where m.school.id = :schoolId and m.status = :active
            """)
    List<PushTarget> findSchoolTargets(@Param("schoolId") Long schoolId, @Param("active") MemberStatus active);

    /**
     * 한 학교 한 대학원 한 기수 원우의 기기 (활동 중인 회원만) — 우리 기수만 3교시.
     * 대학원은 학과의 대학원, 학과에 없으면 학교의 대학원. graduateSchool 이 null 이면 대학원을 보지 않는다 (예전 3교시)
     */
    @Query("""
            select new com.anam3.push.PushTarget(m.id, m.pushOff, d.token, d.platform, d.p256dh, d.authSecret)
            from PushDevice d join d.member m join m.school s left join m.department dep
            where s.id = :schoolId and m.cohort = :cohort and m.status = :active
              and (:graduateSchool is null or coalesce(dep.graduateSchool, s.graduateSchool) = :graduateSchool)
            """)
    List<PushTarget> findCohortTargets(@Param("schoolId") Long schoolId, @Param("cohort") int cohort,
            @Param("graduateSchool") String graduateSchool, @Param("active") MemberStatus active);

    /** 다섯 학교 원우 모두의 기기 (활동 중인 회원만) */
    @Query("""
            select new com.anam3.push.PushTarget(m.id, m.pushOff, d.token, d.platform, d.p256dh, d.authSecret)
            from PushDevice d join d.member m
            where m.status = :active
            """)
    List<PushTarget> findAllTargets(@Param("active") MemberStatus active);

    @Modifying
    @Query("delete from PushDevice d where d.token = :token")
    int deleteByToken(@Param("token") String token);

    @Modifying
    @Query("delete from PushDevice d where d.member.id = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);

    /** 이 기기만 남기고 이 회원의 기기를 지운다 (다른 기기에서 모두 로그아웃) */
    @Modifying
    @Query("delete from PushDevice d where d.member.id = :memberId and d.token <> :keep")
    int deleteOthersOfMember(@Param("memberId") Long memberId, @Param("keep") String keep);
}
