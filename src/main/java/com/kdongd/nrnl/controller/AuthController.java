package com.kdongd.nrnl.controller;

import com.kdongd.nrnl.dto.AuthTokens;
import com.kdongd.nrnl.dto.GoogleLoginRequest;
import com.kdongd.nrnl.dto.LoginRequest;
import com.kdongd.nrnl.dto.SignupRequest;
import com.kdongd.nrnl.dto.TokenResponse;
import com.kdongd.nrnl.exception.InvalidRefreshTokenException;
import com.kdongd.nrnl.security.RefreshTokenCookies;
import com.kdongd.nrnl.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenCookies cookies;

    public AuthController(AuthService authService, RefreshTokenCookies cookies) {
        this.authService = authService;
        this.cookies = cookies;
    }

    @PostMapping("/signup")
    public ResponseEntity<Void> signup(@Valid @RequestBody SignupRequest request) {
        authService.signup(request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthTokens tokens = authService.login(request);
        return cookies.respondWithTokens(tokens);
    }

    @PostMapping("/google")
    public ResponseEntity<TokenResponse> loginWithGoogle(@Valid @RequestBody GoogleLoginRequest request) {
        AuthTokens tokens = authService.loginWithGoogle(request);
        return cookies.respondWithTokens(tokens);
    }

    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(HttpServletRequest request) {
        String rawRefreshToken = cookies.resolve(request)
                .orElseThrow(InvalidRefreshTokenException::new);
        AuthTokens tokens = authService.refresh(rawRefreshToken);
        return cookies.respondWithTokens(tokens);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        cookies.resolve(request).ifPresent(authService::logout);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookies.expired().toString())
                .build();
    }
}
