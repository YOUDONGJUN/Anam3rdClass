package com.anam3.feedback;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 후기에서 "안 온 원우"로 고른 기록 (익명 — 고른 사람은 아무에게도 보이지 않는다).
 * 서로 다른 원우 FeedbackService.NO_SHOW_MARKS 명 이상이 같은 원우를 고르면 그 참여를 노쇼로 친다 (Participation.noShow)
 */
@Entity
@Table(name = "no_show_marks")
public class NoShowMark {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "meetup_id", nullable = false)
    private Long meetupId;

    /** 안 왔다고 고른 원우 */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 고른 원우 */
    @Column(name = "reporter_id", nullable = false)
    private Long reporterId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected NoShowMark() {
    }

    public NoShowMark(Long meetupId, Long memberId, Long reporterId, Instant now) {
        this.meetupId = meetupId;
        this.memberId = memberId;
        this.reporterId = reporterId;
        this.createdAt = now;
    }

    public Long getMemberId() {
        return memberId;
    }
}
