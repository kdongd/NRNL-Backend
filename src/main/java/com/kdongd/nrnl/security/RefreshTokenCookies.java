package com.kdongd.nrnl.security;

import com.kdongd.nrnl.dto.AuthTokens;
import com.kdongd.nrnl.dto.TokenResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.Optional;

// 리프레시 토큰 쿠키 생성·만료·읽기를 한곳에서 담당한다.
// 일반 로그인(AuthController)과 카카오 로그인(KakaoAuthController)이 같은 쿠키 정책을 쓰도록,
// 컨트롤러끼리 서로 의존하지 않고 이 컴포넌트를 함께 사용한다.
@Component
public class RefreshTokenCookies {

    private static final String COOKIE_NAME = "refreshToken";

    private final long maxAgeSeconds;

    public RefreshTokenCookies(@Value("${jwt.refresh-token-expiration-ms}") long refreshTokenExpirationMs) {
        this.maxAgeSeconds = refreshTokenExpirationMs / 1000;
    }

    // 액세스 토큰은 응답 바디로, 리프레시 토큰은 HttpOnly 쿠키로 내려준다.
    public ResponseEntity<TokenResponse> respondWithTokens(AuthTokens tokens) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, build(tokens.refreshToken(), maxAgeSeconds).toString())
                .body(TokenResponse.of(tokens.accessToken()));
    }

    public ResponseCookie expired() {
        return build("", 0);
    }

    public Optional<String> resolve(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return Optional.ofNullable(cookie.getValue());
            }
        }
        return Optional.empty();
    }

    private ResponseCookie build(String value, long maxAge) {
        return ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .path("/auth")
                .maxAge(maxAge)
                .build();
    }
}
