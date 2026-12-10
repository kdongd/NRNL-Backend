package com.kdongd.nrnl.controller;

import com.kdongd.nrnl.config.SecurityConfig;
import com.kdongd.nrnl.domain.AuthProvider;
import com.kdongd.nrnl.dto.AuthTokens;
import com.kdongd.nrnl.exception.KakaoAuthException;
import com.kdongd.nrnl.security.CustomAuthenticationEntryPoint;
import com.kdongd.nrnl.security.JwtTokenProvider;
import com.kdongd.nrnl.security.KakaoOAuthClient;
import com.kdongd.nrnl.security.RefreshTokenCookies;
import com.kdongd.nrnl.security.TokenStatus;
import com.kdongd.nrnl.service.AuthService;
import com.kdongd.nrnl.service.KakaoAccountLinkService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(KakaoAuthController.class)
@Import({SecurityConfig.class, CustomAuthenticationEntryPoint.class, RefreshTokenCookies.class})
class KakaoAuthControllerTest {

    private static final String TOKEN = "valid-test-token";
    private static final String REDIRECT_URI = "http://localhost:5173/auth/kakao/callback";
    private static final String LOGIN_BODY = """
            {"code":"auth-code","redirectUri":"http://localhost:5173/auth/kakao/callback"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KakaoOAuthClient kakao;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private KakaoAccountLinkService links;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @Test
    @DisplayName("카카오 로그인은 비로그인으로 호출하고, 액세스 토큰은 바디로·리프레시 토큰은 쿠키로 받는다")
    void login_returnsTokens() throws Exception {
        given(kakao.resolveUserId("auth-code", REDIRECT_URI)).willReturn("12345");
        given(authService.loginWithKakao("12345")).willReturn(new AuthTokens("access-token", "refresh-token"));

        mockMvc.perform(post("/auth/kakao").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access-token"))
                .andExpect(cookie().value("refreshToken", "refresh-token"))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(cookie().path("refreshToken", "/auth"));
    }

    @Test
    @DisplayName("인가 코드가 비어 있으면 카카오를 호출하지 않고 400")
    void login_blankCode_returns400() throws Exception {
        mockMvc.perform(post("/auth/kakao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"\",\"redirectUri\":\"" + REDIRECT_URI + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(kakao, authService);
    }

    @Test
    @DisplayName("카카오 인증 실패는 다른 API와 같은 ErrorResponse 형식으로 내려간다")
    void login_kakaoFailure_usesErrorResponseFormat() throws Exception {
        given(kakao.resolveUserId("auth-code", REDIRECT_URI))
                .willThrow(KakaoAuthException.unauthorized("카카오 인증이 거부되었습니다."));

        mockMvc.perform(post("/auth/kakao").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("카카오 인증이 거부되었습니다."));
    }

    @Test
    @DisplayName("연결 상태 조회와 연결은 로그인이 필요하다")
    void linkEndpoints_requireAuthentication() throws Exception {
        mockMvc.perform(get("/users/me/login-links/kakao"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/users/me/login-links/kakao").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(kakao, links);
    }

    @Test
    @DisplayName("로그인한 회원은 카카오 연결 상태를 조회할 수 있다")
    void status_returnsLoginLinks() throws Exception {
        mockToken();
        given(links.status(1L)).willReturn(new KakaoAccountLinkService.LoginLinks(true, List.of(AuthProvider.GOOGLE)));

        mockMvc.perform(get("/users/me/login-links/kakao").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canLink").value(true))
                .andExpect(jsonPath("$.providers[0]").value("GOOGLE"));
    }

    @Test
    @DisplayName("같은 카카오 계정이 동시에 연결되어 DB 제약에 걸리면 409")
    void link_duplicateLink_returns409() throws Exception {
        mockToken();
        given(kakao.resolveUserId("auth-code", REDIRECT_URI)).willReturn("12345");
        willThrow(new DataIntegrityViolationException("duplicate")).given(links).link(1L, "12345");

        mockMvc.perform(post("/users/me/login-links/kakao").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("이미 연결된 카카오 계정입니다."));
    }

    private void mockToken() {
        given(jwtTokenProvider.validate(TOKEN)).willReturn(TokenStatus.VALID);
        given(jwtTokenProvider.getUserId(TOKEN)).willReturn(1L);
    }
}
