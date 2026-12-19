package com.anam3.push;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 원우가 무언가 바꾸면(API 쓰기 요청) 알림 작업이 다음 1분에 DB 를 다시 보고 다음 알림 시각을 새로 잡는다.
 * 그 밖에는 알림 작업이 다음 알림 시각까지 DB 를 건드리지 않아 DB(Neon)가 쉬는 동안 잠든다
 */
@Component
public class ReminderWake extends OncePerRequestFilter {

    /** 서버가 켜지면 한 번은 본다 */
    private final AtomicBoolean changed = new AtomicBoolean(true);

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        return !request.getRequestURI().startsWith("/api/") || "GET".equals(method) || "HEAD".equals(method)
                || "OPTIONS".equals(method);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } finally {
            changed.set(true); // 바뀐 것이 DB 에 들어간 뒤에 알린다 (먼저 알리면 바뀌기 전을 보고 다음 시각을 잡는다)
        }
    }

    /** 지난번 뒤로 바뀐 것이 있었나 (묻고 나면 지운다) */
    public boolean takeChanged() {
        return changed.getAndSet(false);
    }
}
