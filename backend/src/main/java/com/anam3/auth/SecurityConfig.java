package com.anam3.auth;

import java.io.IOException;
import java.time.Clock;
import java.util.List;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.anam3.common.AppProperties;
import com.anam3.member.MemberRepository;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
            MemberRepository members, Clock clock) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // 쿠키가 아닌 Authorization 헤더 방식이라 CSRF 대상 아님
                .cors(cors -> {
                })
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h
                        .frameOptions(f -> f.sameOrigin()) // 로컬 H2 콘솔용
                        .referrerPolicy(r -> r.policy(
                                org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .addHeaderWriter(SecurityConfig::writeSecurityHeaders))
                .authorizeHttpRequests(auth -> auth
                        // 실시간 연결(/api/live)이 끝날 때의 비동기 디스패치: 처음 요청에서 이미 로그인을 확인했다
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                        .requestMatchers("/api/auth/**", "/api/health", "/api/health/db").permitAll()
                        // 화면 오류 알리기: 로그인 전 첫 화면에서도 날 수 있다 (IP 마다 횟수 제한)
                        .requestMatchers(HttpMethod.POST, "/api/client-errors").permitAll()
                        // 폴더 저장소(내 PC·테스트)의 사진: 로그인 대신 서명된 주소로 확인한다 (LocalFileController)
                        .requestMatchers("/api/files/**").permitAll()
                        // 로그아웃한 앱이 이 기기로 알림을 그만 보내 달라고 할 때 (로그인이 풀린 뒤일 수 있다)
                        .requestMatchers(HttpMethod.POST, "/api/push/unregister").permitAll()
                        // 대학원장 전용: 학교·도메인·학과 바꾸기, 교수 임명·해임, 예전 회원 이메일 지정
                        .requestMatchers(HttpMethod.GET, "/api/admin/schools").hasAnyRole("MANAGER", "OWNER")
                        .requestMatchers("/api/admin/schools/**", "/api/admin/departments/**").hasRole("OWNER")
                        .requestMatchers(HttpMethod.POST, "/api/admin/schools").hasRole("OWNER")
                        .requestMatchers("/api/admin/members/*/role", "/api/admin/members/*/email", "/api/admin/members/*/withdraw")
                        .hasRole("OWNER")
                        // 3교시 후기 통계는 대학원장만 (교수는 후기 결과를 보지 않는다)
                        .requestMatchers("/api/admin/feedback-stats").hasRole("OWNER")
                        // 관리자 조치 기록은 대학원장만 (교수들이 한 일을 대학원장이 돌아본다)
                        .requestMatchers("/api/admin/actions").hasRole("OWNER")
                        // 운영 오류 기록 · 운영 지표 · DB 백업은 대학원장만
                        .requestMatchers("/api/admin/errors", "/api/admin/errors/**", "/api/admin/metrics", "/api/admin/backups")
                        .hasRole("OWNER")
                        // 교수·대학원장: 나머지 관리 화면
                        .requestMatchers("/api/admin/**").hasAnyRole("MANAGER", "OWNER")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll()) // 화면(정적 파일)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) ->
                                writeError(res, 401, "UNAUTHORIZED", "로그인이 필요해요"))
                        .accessDeniedHandler((req, res, ex) ->
                                writeError(res, 403, "FORBIDDEN", "권한이 없어요")))
                .addFilterBefore(new JwtAuthenticationFilter(jwtService, members, clock),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /**
     * 화면을 지키는 머리글. 스크립트는 우리 서버 것만 (끼어든 스크립트가 로그인 토큰을 빼 가지 못하게 —
     * 카카오톡 공유 SDK 도 우리 서버(public/vendor)에 두고 쓴다), 연결·사진은 우리 서버와 사진 저장소(R2)만.
     * 링크로 여는 외부 페이지(카카오·지도·송금)는 이동이라 상관없다.
     * 카카오톡 공유만 두 곳을 더 연다: 폰에서 보낼 내용을 카카오에 확인받는 연결(kapi.kakao.com),
     * PC 에서 카카오 공유 창으로 보내는 양식(sharer.kakao.com)
     * 안드로이드 앱은 Capacitor 가 화면을 대신 받아 오면서 이 머리글을 쓰지 않는다 (앱이 넣는 스크립트가 막히지 않는다)
     */
    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline'",
            // 톡방 지도 링크 카드 사진: 카카오맵(kakaocdn) · 네이버지도(pstatic)
            "img-src 'self' data: blob: https://*.r2.cloudflarestorage.com https://*.kakaocdn.net https://*.pstatic.net",
            "connect-src 'self' https://*.r2.cloudflarestorage.com https://kapi.kakao.com",
            "font-src 'self' data:",
            "media-src 'self' blob:",
            "worker-src 'self'",
            "manifest-src 'self'",
            "frame-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self' https://sharer.kakao.com",
            "frame-ancestors 'self'");

    static void writeSecurityHeaders(jakarta.servlet.http.HttpServletRequest req, HttpServletResponse res) {
        if (!req.getRequestURI().startsWith("/h2-console")) { // 로컬 H2 콘솔은 자체 스크립트를 쓴다
            res.setHeader("Content-Security-Policy", CONTENT_SECURITY_POLICY);
        }
        // 위치는 "가까운 순"에만 쓴다. 카메라·마이크는 쓰지 않는다 (사진은 파일 고르기로)
        res.setHeader("Permissions-Policy", "geolocation=(self), camera=(), microphone=(), payment=(), usb=()");
    }

    /** 스프링 기본 인메모리 사용자 생성을 막는다 (우리는 카카오 로그인 + JWT 만 쓴다) */
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(username);
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(AppProperties props) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(props.corsAllowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    static void writeError(HttpServletResponse res, int status, String code, String message)
            throws IOException {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
}
