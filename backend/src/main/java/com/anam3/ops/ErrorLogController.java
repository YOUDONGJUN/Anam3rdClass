package com.anam3.ops;

import java.time.Clock;
import java.time.Duration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.anam3.common.ClientIp;
import com.anam3.common.RateLimiter;
import com.anam3.common.RateLimits;
import com.anam3.ops.ErrorLogService.ErrorList;
import com.anam3.ops.ErrorLogService.Source;

/**
 * 화면 오류 받기(로그인 전에도 — 첫 화면에서 날 수 있어서, IP 마다 횟수 제한)와
 * 대학원장의 오류 기록 · 운영 지표 · DB 백업 (SecurityConfig: /api/admin/errors · metrics · backups 는 대학원장만)
 */
@RestController
public class ErrorLogController {

    private final ErrorLogService errors;
    private final MetricsService metrics;
    private final DbBackupService backups;
    private final RateLimiter perIp;
    private final Clock clock;

    public ErrorLogController(ErrorLogService errors, MetricsService metrics, DbBackupService backups,
            RateLimits limits, Clock clock) {
        this.errors = errors;
        this.metrics = metrics;
        this.backups = backups;
        this.perIp = limits.create(30, Duration.ofMinutes(10));
        this.clock = clock;
    }

    public record ClientError(
            @NotNull Source source,
            @NotNull @Size(max = 2000) String message,
            @Size(max = 8000) String stack,
            @Size(max = 500) String path) {
    }

    @PostMapping("/api/client-errors")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@Valid @RequestBody ClientError req, HttpServletRequest http) {
        if (req.source() == Source.SERVER || !perIp.tryAcquire(ClientIp.of(http), clock.instant())) {
            return; // 조용히 버린다
        }
        errors.recordClient(req.source(), req.message(), req.stack(), req.path(), http.getHeader("User-Agent"));
    }

    @GetMapping("/api/admin/errors")
    public ErrorList list() {
        return errors.list();
    }

    @PostMapping("/api/admin/errors/{id}/resolve")
    public ErrorList resolve(@PathVariable Long id) {
        errors.resolve(id);
        return errors.list();
    }

    /** 운영 지표 (대학원장): 최근 8주 · 학교별 최근 4주 */
    @GetMapping("/api/admin/metrics")
    public MetricsService.Metrics metrics() {
        return metrics.metrics();
    }

    /** DB 백업 목록 (내려받기 주소 포함, 대학원장) */
    @GetMapping("/api/admin/backups")
    public DbBackupService.BackupList backups() {
        return backups.list();
    }

    /** 지금 백업 (10분에 한 번) */
    @PostMapping("/api/admin/backups")
    public DbBackupService.BackupList backupNow() {
        return backups.backupNow();
    }

    @PostMapping("/api/admin/errors/resolve-all")
    public ErrorList resolveAll() {
        errors.resolveAll();
        return errors.list();
    }
}
