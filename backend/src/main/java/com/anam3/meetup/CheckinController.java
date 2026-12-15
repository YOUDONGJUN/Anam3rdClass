package com.anam3.meetup;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.auth.LoginMember;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 현장 체크인: 연 사람은 숫자(QR)를 띄우고, 함께하기로 한 원우는 그 숫자로 체크인한다 */
@RestController
@RequestMapping("/api/meetups/{id}/checkin")
public class CheckinController {

    public record CheckinRequest(
            @NotBlank(message = "연 사람 폰의 4자리 숫자를 넣어 주세요")
            @Size(max = 8, message = "4자리 숫자를 넣어 주세요")
            String code) {
    }

    private final CheckinService checkins;

    public CheckinController(CheckinService checkins) {
        this.checkins = checkins;
    }

    @GetMapping
    public CheckinService.CheckinCode code(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return checkins.code(me, id);
    }

    @PostMapping
    public CheckinService.CheckinResult checkIn(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @Valid @RequestBody CheckinRequest req) {
        return checkins.checkIn(me, id, req.code());
    }
}
