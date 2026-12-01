package com.kdongd.nrnl.controller;

import com.kdongd.nrnl.dto.TokenResponse;
import com.kdongd.nrnl.exception.KakaoAuthException;
import com.kdongd.nrnl.security.KakaoOAuthClient;
import com.kdongd.nrnl.security.RefreshTokenCookies;
import com.kdongd.nrnl.service.AuthService;
import com.kdongd.nrnl.service.KakaoAccountLinkService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class KakaoAuthController {

    private final KakaoOAuthClient kakao;
    private final AuthService auth;
    private final RefreshTokenCookies cookies;
    private final KakaoAccountLinkService links;

    public KakaoAuthController(KakaoOAuthClient kakao, AuthService auth,
                               RefreshTokenCookies cookies, KakaoAccountLinkService links) {
        this.kakao = kakao;
        this.auth = auth;
        this.cookies = cookies;
        this.links = links;
    }

    // 클라이언트는 인가 코드만 보낸다. 카카오 사용자 ID는 서버가 카카오에 직접 물어봐서 받은 값만 쓴다.
    @PostMapping("/auth/kakao")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody KakaoLoginRequest request) {
        String providerId = kakao.resolveUserId(request.code(), request.redirectUri());
        return cookies.respondWithTokens(auth.loginWithKakao(providerId));
    }

    @GetMapping("/users/me/login-links/kakao")
    public KakaoAccountLinkService.LoginLinks status(@AuthenticationPrincipal Long userId) {
        return links.status(userId);
    }

    @PostMapping("/users/me/login-links/kakao")
    public ResponseEntity<Void> link(@AuthenticationPrincipal Long userId,
                                     @Valid @RequestBody KakaoLoginRequest request) {
        String providerId = kakao.resolveUserId(request.code(), request.redirectUri());
        try {
            links.link(userId, providerId);
        } catch (DataIntegrityViolationException conflict) {
            // 같은 카카오 계정을 동시에 연결하면 kakao_account_link의 PK/UNIQUE가 최종적으로 막는다.
            throw KakaoAuthException.conflict("이미 연결된 카카오 계정입니다.");
        }
        return ResponseEntity.noContent().build();
    }

    public record KakaoLoginRequest(
            @NotBlank @Size(max = 4096) String code,
            @NotBlank @Size(max = 2048) String redirectUri) {
    }
}
