package com.anam3.storage;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

/** DB 백업 파일 이름(저장소 key): backups/db/{한국 시각 yyyyMMdd-HHmmss}.zip — 사진(chat/ · memories/)과 섞이지 않는다 */
public final class BackupKeys {

    private static final Pattern VALID = Pattern.compile("^backups/db/\\d{8}-\\d{6}\\.zip$");
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneId.of("Asia/Seoul"));

    private BackupKeys() {
    }

    public static String create(Instant at) {
        return "backups/db/" + NAME.format(at) + ".zip";
    }

    public static boolean isValid(String key) {
        return key != null && VALID.matcher(key).matches();
    }
}
