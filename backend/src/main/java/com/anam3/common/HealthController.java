package com.anam3.common;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 배포 헬스체크. /api/health 는 DB 를 건드리지 않아서 DB 는 쉬게 둔다.
 * /api/health/db 는 DB 까지 대답하는지 본다 — 잠든 DB 를 깨우니 몇 시간에 한 번만 부른다 (uptime.yml).
 * DB 가 무료 한도를 넘겨 멈췄을 때(2026-12) 서버는 살아 있는데 화면은 끝없이 기다리기만 했다.
 */
@RestController
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    private final JdbcTemplate jdbc;

    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }

    @GetMapping("/api/health/db")
    public ResponseEntity<Map<String, String>> database() {
        try {
            jdbc.queryForObject("select 1", Integer.class);
            return ResponseEntity.ok(Map.of("status", "ok", "db", "ok"));
        } catch (DataAccessException e) {
            log.warn("DB 가 대답하지 않아요", e);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", "ok", "db", "down"));
        }
    }
}
