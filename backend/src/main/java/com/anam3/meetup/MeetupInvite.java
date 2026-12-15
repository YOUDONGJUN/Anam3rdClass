package com.anam3.meetup;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 다시 모이기: 새 3교시에 부른 원우 하나 (지난 3교시에서 함께한 원우) */
@Entity
@Table(name = "meetup_invites")
public class MeetupInvite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "meetup_id", nullable = false)
    private Long meetupId;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected MeetupInvite() {
    }

    public MeetupInvite(Long meetupId, Long memberId, Instant now) {
        this.meetupId = meetupId;
        this.memberId = memberId;
        this.createdAt = now;
    }

    public Long getMemberId() {
        return memberId;
    }
}
