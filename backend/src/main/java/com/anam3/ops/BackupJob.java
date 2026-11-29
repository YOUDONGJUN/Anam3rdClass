package com.anam3.ops;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 매일 새벽 5시(한국 시간) DB 백업 (app.backup.enabled=false 면 끈다) */
@Component
@ConditionalOnProperty(prefix = "app.backup", name = "enabled", havingValue = "true", matchIfMissing = true)
public class BackupJob {

    private static final Logger log = LoggerFactory.getLogger(BackupJob.class);

    private final DbBackupService backups;
    private final ErrorLogService errorLog;
    /** 서버가 뜨자마자 한 번 (CI 에서 PostgreSQL 로 백업이 되는지 볼 때만 켠다) */
    private final boolean onStart;

    public BackupJob(DbBackupService backups, ErrorLogService errorLog,
            @Value("${app.backup.on-start:false}") boolean onStart) {
        this.backups = backups;
        this.errorLog = errorLog;
        this.onStart = onStart;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void afterStart() {
        if (onStart) {
            nightly();
        }
    }

    @Scheduled(cron = "0 0 5 * * *", zone = "Asia/Seoul")
    public void nightly() {
        try {
            backups.backup();
        } catch (RuntimeException e) {
            log.warn("DB 백업을 하지 못했습니다", e);
            errorLog.recordServer(e, "작업: DB 백업");
        }
    }
}
