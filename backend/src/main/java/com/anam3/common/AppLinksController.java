package com.anam3.common;

import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 앱 링크 확인 파일. 공유한 3교시 링크(https://…/meetups/12)나 체크인 QR(…/meetups/12/checkin?c=0427)을
 * 눌렀을 때 브라우저 대신 앱이 바로 열린다.
 * 안드로이드: 앱 서명 인증서 (ANDROID_CERT_SHA256 — 없으면 빈 목록 → 브라우저로 열린다).
 * 아이폰: 팀 ID (APPLE_TEAM_ID — 없으면 빈 목록). 앱에도 applinks 권한이 있어야 한다 (ios-release.yml).
 */
@RestController
public class AppLinksController {

    private final AppProperties props;

    public AppLinksController(AppProperties props) {
        this.props = props;
    }

    @GetMapping(value = "/.well-known/assetlinks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<Map<String, Object>> assetLinks() {
        List<String> certs = props.androidCertSha256();
        if (certs.isEmpty()) {
            return List.of();
        }
        return List.of(Map.of(
                "relation", List.of("delegate_permission/common.handle_all_urls"),
                "target", Map.of(
                        "namespace", "android_app",
                        "package_name", props.androidPackage(),
                        "sha256_cert_fingerprints", certs)));
    }

    /** 안드로이드 앱 링크(AndroidManifest.xml)와 같은 주소만 앱으로 연다 */
    @GetMapping(value = "/.well-known/apple-app-site-association", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> appleAppSiteAssociation() {
        String appId = props.iosAppId();
        if (appId == null) {
            return Map.of("applinks", Map.of("details", List.of()));
        }
        return Map.of("applinks", Map.of("details", List.of(Map.of(
                "appIDs", List.of(appId),
                "components", List.of(
                        Map.of("/", "/meetups/*", "comment", "3교시 · 체크인 QR"),
                        Map.of("/", "/notices/*", "comment", "공지"))))));
    }
}
