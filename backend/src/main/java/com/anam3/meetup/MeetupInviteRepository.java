package com.anam3.meetup;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetupInviteRepository extends JpaRepository<MeetupInvite, Long> {

    @Query("select i.memberId from MeetupInvite i where i.meetupId = :meetupId")
    List<Long> findMemberIds(@Param("meetupId") Long meetupId);
}
