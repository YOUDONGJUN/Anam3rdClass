package com.anam3.hand;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.auth.LoginMember;
import com.anam3.hand.HandService.HandStatus;

/** "오늘 한잔?" 손들기: 내 손 · 우리 학교에서 손든 원우 수 */
@RestController
@RequestMapping("/api/hands")
public class HandController {

    private final HandService hands;

    public HandController(HandService hands) {
        this.hands = hands;
    }

    @GetMapping
    public HandStatus status(@AuthenticationPrincipal LoginMember me) {
        return hands.status(me);
    }

    @PutMapping
    public HandStatus raise(@AuthenticationPrincipal LoginMember me) {
        return hands.raise(me);
    }

    @DeleteMapping
    public HandStatus lower(@AuthenticationPrincipal LoginMember me) {
        return hands.lower(me);
    }
}
