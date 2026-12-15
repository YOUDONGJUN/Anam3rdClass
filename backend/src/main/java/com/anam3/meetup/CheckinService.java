package com.anam3.meetup;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anam3.auth.LoginMember;
import com.anam3.common.ApiException;
import com.anam3.common.AppProperties;
import com.anam3.common.RateLimiter;
import com.anam3.common.RateLimits;

/**
 * 현장 체크인: 성사된 3교시 자리에서 연 사람 폰에 QR · 4자리 숫자를 띄우고, 함께하기로 한 원우가 찍거나 넣어 "왔다"고 남긴다.
 * 숫자는 3교시마다 · 30초마다 바뀐다 (서버 비밀키로 만든 HMAC 이라 따로 저장하지 않는다). 방금 바뀌었어도 넣을 수 있게 바로 앞 숫자도 받는다.
 * 체크인을 쓴 3교시는 후기의 "안 온 원우"에 체크인하지 않은 원우를 미리 골라 둔다.
 */
@Service
@Transactional
public class CheckinService {

    /** 숫자가 바뀌는 간격 */
    static final long STEP_SECONDS = 30;
    /** 모이기 30분 전부터 */
    static final Duration OPENS_BEFORE = Duration.ofMinutes(30);
    /** 모인 뒤 3시간까지 */
    static final Duration CLOSES_AFTER = Duration.ofHours(3);
    /** 한 사람이 한 3교시에 숫자를 넣어 볼 수 있는 횟수 (10분에 10번) — 4자리를 다 넣어 보지 못하게 */
    static final int TRIES = 10;

    public record CheckinCode(String code, Instant expiresAt, int checkedIn, int total) {
    }

    public record CheckinResult(boolean checkedIn) {
    }

    private final MeetupRepository meetups;
    private final ParticipationRepository participations;
    private final SecretKeySpec key;
    private final RateLimiter tries;
    private final Clock clock;

    public CheckinService(MeetupRepository meetups, ParticipationRepository participations, AppProperties props,
            RateLimits limits, Clock clock) {
        this.meetups = meetups;
        this.participations = participations;
        this.key = new SecretKeySpec(("checkin:" + props.jwt().secret()).getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.tries = limits.create(TRIES, Duration.ofMinutes(10));
        this.clock = clock;
    }

    public static Instant opensAt(Meetup m) {
        return m.getMeetAt().minus(OPENS_BEFORE);
    }

    public static Instant closesAt(Meetup m) {
        return m.getMeetAt().plus(CLOSES_AFTER);
    }

    /** 체크인할 수 있는 3교시: 성사됐고 취소되지 않음 */
    public static boolean available(Meetup m) {
        return m.isReached() && !m.isCanceled();
    }

    public static boolean isOpen(Meetup m, Instant now) {
        return available(m) && !now.isBefore(opensAt(m)) && now.isBefore(closesAt(m));
    }

    /** 연 사람: 지금 숫자 (연 사람은 띄우는 것으로 체크인한다) */
    public CheckinCode code(LoginMember viewer, Long meetupId) {
        Instant now = clock.instant();
        Meetup m = meetups.findById(meetupId).orElseThrow(() -> ApiException.notFound("3교시를 찾을 수 없어요"));
        if (!m.isHostedBy(viewer.id())) {
            throw ApiException.forbidden("연 사람만 체크인 QR을 띄울 수 있어요");
        }
        requireOpen(m, now);
        List<Participation> people = participations.findWithMember(meetupId);
        people.stream().filter(p -> p.getMember().getId().equals(viewer.id())).forEach(p -> p.checkIn(now));
        long step = now.getEpochSecond() / STEP_SECONDS;
        int checkedIn = (int) people.stream().filter(Participation::isCheckedIn).count();
        return new CheckinCode(codeAt(meetupId, step), Instant.ofEpochSecond((step + 1) * STEP_SECONDS), checkedIn,
                people.size());
    }

    /** 함께하기로 한 원우: 연 사람 폰의 숫자로 체크인 (이미 했으면 그대로) */
    public CheckinResult checkIn(LoginMember viewer, Long meetupId, String code) {
        Instant now = clock.instant();
        Meetup m = meetups.findById(meetupId).orElseThrow(() -> ApiException.notFound("3교시를 찾을 수 없어요"));
        Participation p = participations.findByMeetupIdAndMemberId(meetupId, viewer.id())
                .orElseThrow(() -> ApiException.forbidden("함께하기로 한 원우만 체크인할 수 있어요"));
        requireOpen(m, now);
        if (p.isCheckedIn()) {
            return new CheckinResult(true);
        }
        if (!tries.tryAcquire(meetupId + ":" + viewer.id(), now)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY",
                    "숫자를 너무 많이 넣었어요. 10분 뒤에 다시 넣거나 QR을 찍어 주세요");
        }
        long step = now.getEpochSecond() / STEP_SECONDS;
        String given = code == null ? "" : code.strip();
        if (!given.equals(codeAt(meetupId, step)) && !given.equals(codeAt(meetupId, step - 1))) {
            throw ApiException.badRequest("WRONG_CODE", "숫자가 맞지 않아요. 연 사람 폰의 지금 숫자를 넣어 주세요");
        }
        p.checkIn(now);
        return new CheckinResult(true);
    }

    private static void requireOpen(Meetup m, Instant now) {
        if (!available(m)) {
            throw ApiException.badRequest("CHECKIN_CLOSED", "성사된 3교시만 체크인할 수 있어요");
        }
        if (!isOpen(m, now)) {
            throw ApiException.badRequest("CHECKIN_CLOSED", "체크인은 모이기 30분 전부터 모인 뒤 3시간까지예요");
        }
    }

    /** 3교시 · 30초 칸마다 정해지는 4자리 숫자 */
    String codeAt(long meetupId, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            byte[] h = mac.doFinal((meetupId + ":" + step).getBytes(StandardCharsets.UTF_8));
            int offset = h[h.length - 1] & 0x0f;
            int value = ((h[offset] & 0x7f) << 24) | ((h[offset + 1] & 0xff) << 16) | ((h[offset + 2] & 0xff) << 8)
                    | (h[offset + 3] & 0xff);
            return String.format("%04d", value % 10_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("체크인 숫자를 만들 수 없어요", e);
        }
    }
}
