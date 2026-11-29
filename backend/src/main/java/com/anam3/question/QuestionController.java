package com.anam3.question;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.auth.LoginMember;
import com.anam3.question.QuestionService.QuestionList;

/** 참여 전 질문 */
@RestController
@RequestMapping("/api/meetups/{meetupId}/questions")
public class QuestionController {

    private final QuestionService questions;

    public QuestionController(QuestionService questions) {
        this.questions = questions;
    }

    public record AskRequest(@NotBlank(message = "물어볼 내용을 써 주세요") @Size(max = 200, message = "질문은 200자까지 쓸 수 있어요") String body) {
    }

    public record AnswerRequest(@NotBlank(message = "답을 써 주세요") @Size(max = 300, message = "답은 300자까지 쓸 수 있어요") String answer) {
    }

    @GetMapping
    public QuestionList list(@AuthenticationPrincipal LoginMember me, @PathVariable Long meetupId) {
        return questions.list(me, meetupId);
    }

    @PostMapping
    public QuestionList ask(@AuthenticationPrincipal LoginMember me, @PathVariable Long meetupId,
            @Valid @RequestBody AskRequest req) {
        return questions.ask(me, meetupId, req.body());
    }

    @PutMapping("/{id}/answer")
    public QuestionList answer(@AuthenticationPrincipal LoginMember me, @PathVariable Long meetupId, @PathVariable Long id,
            @Valid @RequestBody AnswerRequest req) {
        return questions.answer(me, meetupId, id, req.answer());
    }

    @DeleteMapping("/{id}")
    public QuestionList delete(@AuthenticationPrincipal LoginMember me, @PathVariable Long meetupId,
            @PathVariable Long id) {
        return questions.delete(me, meetupId, id);
    }
}
