package com.anam3.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

/** 화면이 먼저 연결을 끊은 것은 오류로 기록하지 않는다 (실시간 연결을 닫을 때마다 오류 기록이 쌓이지 않게) */
class ClientGoneTest {

    @Test
    void 끊긴_연결을_알아본다() {
        assertThat(GlobalExceptionHandler.isClientGone(
                new AsyncRequestNotUsableException("Servlet container error notification for disconnected client",
                        new IOException("Broken pipe")))).isTrue();
        assertThat(GlobalExceptionHandler.isClientGone(new IllegalStateException("x", new IOException("Connection reset by peer"))))
                .isTrue();
        assertThat(GlobalExceptionHandler.isClientGone(new IllegalStateException("진짜 오류"))).isFalse();
    }
}
