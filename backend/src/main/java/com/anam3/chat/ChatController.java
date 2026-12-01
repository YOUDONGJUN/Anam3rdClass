package com.anam3.chat;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.auth.LoginMember;
import com.anam3.chat.ChatDtos.ChatPage;
import com.anam3.chat.ChatDtos.ChatUpdates;
import com.anam3.chat.ChatDtos.MessageView;
import com.anam3.chat.ChatDtos.MuteRequest;
import com.anam3.chat.ChatDtos.PinRequest;
import com.anam3.chat.ChatDtos.PinResult;
import com.anam3.chat.ChatDtos.ReactRequest;
import com.anam3.chat.ChatDtos.ReadRequest;
import com.anam3.chat.ChatDtos.RoomList;
import com.anam3.chat.ChatDtos.SendRequest;
import com.anam3.chat.ChatDtos.UploadRequest;
import com.anam3.chat.ChatDtos.UploadTicket;

/** 3교시 톡방 */
@RestController
public class ChatController {

    private final ChatService chat;

    public ChatController(ChatService chat) {
        this.chat = chat;
    }

    /** 가장 최근 메시지 (before 가 있으면 그보다 오래된 것) */
    @GetMapping("/api/meetups/{id}/chat")
    public ChatPage page(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @RequestParam(required = false) Long before) {
        return chat.page(me, id, before);
    }

    /** after 다음에 온 메시지 */
    @GetMapping("/api/meetups/{id}/chat/updates")
    public ChatUpdates updates(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @RequestParam long after) {
        return chat.updates(me, id, after);
    }

    @PostMapping("/api/meetups/{id}/chat")
    public MessageView send(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @Valid @RequestBody SendRequest req) {
        return chat.send(me, id, req);
    }

    @PostMapping("/api/meetups/{id}/chat/uploads")
    public List<UploadTicket> uploads(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @Valid @RequestBody UploadRequest req) {
        return chat.uploads(me, id, req.contentTypes());
    }

    /** 메시지 하나 (공감이 바뀌었을 때 다시 읽는다) */
    @GetMapping("/api/meetups/{id}/chat/{messageId}")
    public MessageView message(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @PathVariable Long messageId) {
        return chat.message(me, id, messageId);
    }

    /** 공감 누르기 · 바꾸기 · 빼기 (reaction 이 null) */
    @PutMapping("/api/meetups/{id}/chat/{messageId}/reaction")
    public MessageView react(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @PathVariable Long messageId, @RequestBody ReactRequest req) {
        return chat.react(me, id, messageId, req.reaction());
    }

    /** 톡방 공지 올리기 · 내리기 (messageId 가 null) — 연 사람만 */
    /** 투표 만들기 */
    @PostMapping("/api/meetups/{id}/chat/polls")
    public MessageView createPoll(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @Valid @RequestBody ChatDtos.PollRequest req) {
        return chat.createPoll(me, id, req);
    }

    /** 투표하기 · 바꾸기 · 취소(빈 목록) */
    @PutMapping("/api/meetups/{id}/chat/{messageId}/vote")
    public MessageView vote(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @PathVariable Long messageId, @Valid @RequestBody ChatDtos.VoteRequest req) {
        return chat.vote(me, id, messageId, req.optionIds());
    }

    /** 투표 마감: 만든 사람 · 연 사람 */
    @PostMapping("/api/meetups/{id}/chat/{messageId}/close-poll")
    public MessageView closePoll(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @PathVariable Long messageId) {
        return chat.closePoll(me, id, messageId);
    }

    /** "2차 갈 사람?" 카드 열기 */
    @PostMapping("/api/meetups/{id}/chat/after")
    public MessageView startAfter(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @Valid @RequestBody ChatDtos.AfterRequest req) {
        return chat.startAfter(me, id, req);
    }

    /** "집 갈래요" · 취소 */
    @PutMapping("/api/meetups/{id}/chat/{messageId}/after-pass")
    public MessageView passAfter(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @PathVariable Long messageId, @Valid @RequestBody ChatDtos.PassRequest req) {
        return chat.passAfter(me, id, messageId, req.pass());
    }

    /** 2차 장소 정하기: 카드를 연 원우 · 연 사람 */
    @PostMapping("/api/meetups/{id}/chat/{messageId}/after-decide")
    public MessageView decideAfter(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @PathVariable Long messageId, @RequestBody(required = false) ChatDtos.DecideRequest req) {
        return chat.decideAfter(me, id, messageId, req == null ? null : req.optionId());
    }

    @PutMapping("/api/meetups/{id}/chat/pin")
    public PinResult pin(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @RequestBody PinRequest req) {
        return chat.pin(me, id, req.messageId());
    }

    @DeleteMapping("/api/meetups/{id}/chat/{messageId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @PathVariable Long messageId) {
        chat.delete(me, id, messageId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/api/meetups/{id}/chat/read")
    public ResponseEntity<Void> read(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @Valid @RequestBody ReadRequest req) {
        chat.read(me, id, req.lastId());
        return ResponseEntity.noContent().build();
    }

    /** 톡방 화면을 닫았다 (이제 새 메시지는 폰 알림으로) */
    @PostMapping("/api/meetups/{id}/chat/leave")
    public ResponseEntity<Void> leave(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        chat.leaveRoom(me, id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/api/meetups/{id}/chat/mute")
    public ResponseEntity<Void> mute(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
            @Valid @RequestBody MuteRequest req) {
        chat.mute(me, id, req.muted());
        return ResponseEntity.noContent().build();
    }

    /** 내 톡방 목록과 안 읽은 메시지 수 */
    @GetMapping("/api/me/chats")
    public RoomList rooms(@AuthenticationPrincipal LoginMember me) {
        return chat.rooms(me);
    }
}
