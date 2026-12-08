package com.anam3.meetup;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 성사된 3교시에서 나간 기록 (V17). 성사되면 실명·단톡방이 보이므로, 참여했다 바로 나가기를 되풀이하지 못하게 센다
 */
@Entity
@Table(name = "meetup_leaves")
public class MeetupLeave {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "meetup_id", nullable = false)
    private Long meetupId;

    @Column(name = "left_at", nullable = false)
    private Instant leftAt;

    /** 횟수에 세지 않는 나감 (연 사람이 모임 시간을 옮기거나 되살린 3교시에서). 신고·차단할 수 있게 기록은 남긴다 */
    @Column(nullable = false)
    private boolean excused;

    protected MeetupLeave() {
    }

    public Long getId() {
        return id;
    }

    public Long getMemberId() {
        return memberId;
    }

    public Long getMeetupId() {
        return meetupId;
    }

    public Instant getLeftAt() {
        return leftAt;
    }

    public MeetupLeave(Long memberId, Long meetupId, Instant leftAt, boolean excused) {
        this.memberId = memberId;
        this.meetupId = meetupId;
        this.leftAt = leftAt;
        this.excused = excused;
    }

    public boolean isExcused() {
        return excused;
    }
}
