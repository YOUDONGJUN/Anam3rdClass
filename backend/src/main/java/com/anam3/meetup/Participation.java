package com.anam3.meetup;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import com.anam3.member.Member;

/** 번개 참여 (개설자도 참여자로 한 줄 들어간다) */
@Entity
@Table(name = "participations",
        uniqueConstraints = @UniqueConstraint(name = "uk_participation", columnNames = {"meetup_id", "member_id"}))
public class Participation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "meetup_id", nullable = false)
    private Meetup meetup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** 노쇼: 후기에서 함께한 원우 둘 이상이 "안 왔다"고 골랐다 (출석·함께했던 원우에서 빠진다) */
    @Column(name = "no_show", nullable = false)
    private boolean noShow;

    /** 현장 체크인: 모임 자리에서 연 사람 폰의 QR · 4자리 숫자로 왔다고 남긴 때 (안 했으면 null) */
    @Column(name = "checked_in_at")
    private Instant checkedInAt;

    protected Participation() {
    }

    public Participation(Meetup meetup, Member member, Instant now) {
        this.meetup = meetup;
        this.member = member;
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public Meetup getMeetup() {
        return meetup;
    }

    public Member getMember() {
        return member;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void markNoShow() {
        this.noShow = true;
    }

    public boolean isNoShow() {
        return noShow;
    }

    public void checkIn(Instant now) {
        if (checkedInAt == null) {
            this.checkedInAt = now;
        }
    }

    public boolean isCheckedIn() {
        return checkedInAt != null;
    }
}
