package com.anam3.recap;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.auth.LoginMember;

/** 내 3교시 돌아보기 (지금까지 · 학기별) */
@RestController
public class RecapController {

    private final RecapService recaps;

    public RecapController(RecapService recaps) {
        this.recaps = recaps;
    }

    /** period: all(지금까지) · 2026-2(2026년 2학기) */
    @GetMapping("/api/me/recap")
    public RecapService.Recap recap(@AuthenticationPrincipal LoginMember me,
            @RequestParam(defaultValue = RecapService.ALL) String period) {
        return recaps.recap(me, period);
    }
}
