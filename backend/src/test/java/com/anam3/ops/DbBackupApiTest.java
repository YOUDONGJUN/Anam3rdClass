package com.anam3.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.anam3.support.ApiTestSupport;

/** DB 백업: 대학원장만 · 표마다 CSV 를 zip 으로 · 내려받기 · 10분에 한 번 · 14일 지나면 지운다 */
class DbBackupApiTest extends ApiTestSupport {

    @BeforeEach
    void clean() {
        jdbc.update("delete from db_backups");
    }

    private Map<String, String> unzip(byte[] zip) throws Exception {
        Map<String, String> files = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                files.put(e.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    @Test
    void 대학원장이_지금_백업하고_내려받는다() throws Exception {
        signup("godae", "김고대", 61);
        String owner = ownerToken();

        String url = read(post("/api/admin/backups", owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.durable").value(false)) // 테스트는 폴더 저장소
                .andExpect(jsonPath("$.items[0].key", startsWith("backups/db/")))
                .andExpect(jsonPath("$.lastAt").isNotEmpty()), "$.items[0].downloadUrl");

        byte[] zip = mvc.perform(MockMvcRequestBuilders.get(URI.create(url))).andExpect(status().isOk())
                .andExpect(content().contentType("application/zip")).andReturn().getResponse().getContentAsByteArray();
        Map<String, String> files = unzip(zip);
        assertThat(files).containsKeys("members.csv", "meetups.csv", "chat_messages.csv", "_backup.txt");
        assertThat(files.get("members.csv").lines().findFirst().orElse("")).contains("name").contains("email");
        assertThat(files.get("members.csv")).contains("\"김고대\"");
        assertThat(files.get("meetups.csv").lines().count()).isEqualTo(1); // 빈 표도 열 이름은 남는다
        assertThat(files.get("_backup.txt")).containsPattern("flyway_version=\\d+"); // 마이그레이션이 늘어도 깨지지 않게

        // 10분에 한 번
        post("/api/admin/backups", owner, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOO_SOON"));
        clock.advance(Duration.ofMinutes(11));
        post("/api/admin/backups", owner, null).andExpect(jsonPath("$.items", hasSize(2)));

        // 14일 지난 것은 지운다
        clock.advance(Duration.ofDays(15));
        post("/api/admin/backups", owner, null).andExpect(jsonPath("$.items", hasSize(1)));
        mvc.perform(MockMvcRequestBuilders.get(URI.create(url))).andExpect(status().is4xxClientError());
        assertThat(jdbc.queryForObject("select count(*) from db_backups", Integer.class)).isEqualTo(1);
    }

    @Test
    void 대학원장만() throws Exception {
        String manager = managerToken("prof", "박교수", 50);
        post("/api/admin/backups", manager, null).andExpect(status().isForbidden());
        get("/api/admin/backups", manager).andExpect(status().isForbidden());
        get("/api/admin/backups", null).andExpect(status().isUnauthorized());
        get("/api/admin/backups", ownerToken()).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void csv_규칙() {
        assertThat(DbBackupService.csv(null)).isEmpty();
        assertThat(DbBackupService.csv("")).isEqualTo("\"\"");
        assertThat(DbBackupService.csv("a,\"b\"\nc")).isEqualTo("\"a,\"\"b\"\"\nc\"");
    }
}
