package com.kdongd.nrnl.controller;

import com.kdongd.nrnl.dto.TokenResponse;
import com.kdongd.nrnl.security.KakaoOAuthClient;
import com.kdongd.nrnl.service.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.server.ResponseStatusException;
import com.kdongd.nrnl.service.KakaoAccountLinkService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class KakaoAuthController {
    private final KakaoOAuthClient kakao;
    private final AuthService auth;
    private final AuthController tokenResponses;
    private final KakaoAccountLinkService links;

    public KakaoAuthController(KakaoOAuthClient kakao, AuthService auth, AuthController tokenResponses, KakaoAccountLinkService links) {
        this.kakao = kakao;
        this.auth = auth;
        this.tokenResponses = tokenResponses;
        this.links = links;
    }

    @PostMapping("/auth/kakao")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody KakaoLoginRequest request) {
        String providerId = kakao.resolveUserId(request.code(), request.redirectUri());
        return tokenResponses.respondWithTokens(auth.loginWithKakao(providerId));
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
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 연결된 카카오 계정입니다.");
        }
        return ResponseEntity.noContent().build();
    }

    public record KakaoLoginRequest(
            @NotBlank @Size(max = 4096) String code,
            @NotBlank @Size(max = 2048) String redirectUri) {
    }
}
