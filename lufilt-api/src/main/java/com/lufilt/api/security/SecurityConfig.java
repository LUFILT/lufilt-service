package com.lufilt.api.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * 인증, 인가 기본 설정(설계 2.3). 기본은 모두 인증 필요이고 아래 경로만 엶.
 * 회원 묶음에서 붙일 것: Bearer JWT 검증(oauth2ResourceServer), /auth 쿠키 경로의 SameSite와 Origin 검증, OAuth2 로그인, CORS,
 * 401, 403 응답을 Problem Details(code) 형식으로
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Bearer 헤더로 인증하고 세션, 쿠키를 쓰지 않음(쿠키를 쓰는 /auth 경로의 CSRF 대책은 회원 묶음)
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(handling -> handling.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(requests -> requests
                        // kubelet 프로브
                        .requestMatchers("/actuator/health/**").permitAll()
                        // 서비스 간 내부 API. Traefik에 등록하지 않고 NetworkPolicy로 막음(설계 1.11)
                        .requestMatchers("/internal/**").permitAll()
                        // API 문서. 운영에서는 문서 자체가 꺼짐(API_DOCS_ENABLED)
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        // 오류 응답 경로(없는 경로 404 등이 401로 바뀌지 않게)
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated());
        return http.build();
    }
}
