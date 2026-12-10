package com.kdongd.nrnl.security;

import com.kdongd.nrnl.exception.KakaoAuthException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 실제 카카오 서버를 호출하지 않고 가짜 서버(MockRestServiceServer)로 요청 형식과 응답 처리를 검증한다
class KakaoOAuthClientTest {

    private static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
    private static final String USER_URL = "https://kapi.kakao.com/v2/user/me";
    private static final String REDIRECT_URI = "http://localhost:5173/auth/kakao/callback";

    private MockRestServiceServer server;
    private KakaoOAuthClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new KakaoOAuthClient(builder.build(), "client-id", "client-secret", REDIRECT_URI);
    }

    @Test
    @DisplayName("인가 코드로 토큰을 받고, 그 토큰으로 조회한 카카오 사용자 ID를 반환한다")
    void resolveUserId_exchangesCodeAndReturnsKakaoUserId() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("code=auth-code")))
                .andExpect(content().string(containsString("grant_type=authorization_code")))
                .andRespond(withSuccess("{\"access_token\":\"kakao-access\",\"token_type\":\"bearer\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(USER_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer kakao-access"))
                .andRespond(withSuccess("{\"id\":12345,\"connected_at\":\"2026-12-01T00:00:00Z\"}",
                        MediaType.APPLICATION_JSON));

        String providerId = client.resolveUserId("auth-code", REDIRECT_URI);

        assertThat(providerId).isEqualTo("12345");
        server.verify();
    }

    @Test
    @DisplayName("허용 목록에 없는 리다이렉트 URI면 카카오를 호출하지 않고 400")
    void resolveUserId_rejectsUnknownRedirectUri() {
        assertThatThrownBy(() -> client.resolveUserId("auth-code", "https://evil.example.com/callback"))
                .isInstanceOfSatisfying(KakaoAuthException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        server.verify();
    }

    @Test
    @DisplayName("카카오 설정값이 없으면 카카오를 호출하지 않고 503")
    void resolveUserId_withoutConfiguration_returnsServiceUnavailable() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer emptyServer = MockRestServiceServer.bindTo(builder).build();
        KakaoOAuthClient unconfigured = new KakaoOAuthClient(builder.build(), "", "", REDIRECT_URI);

        assertThatThrownBy(() -> unconfigured.resolveUserId("auth-code", REDIRECT_URI))
                .isInstanceOfSatisfying(KakaoAuthException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        emptyServer.verify();
    }

    @Test
    @DisplayName("카카오가 인가 코드를 거절(4xx)하면 401")
    void resolveUserId_whenKakaoRejectsCode_returnsUnauthorized() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> client.resolveUserId("expired-code", REDIRECT_URI))
                .isInstanceOfSatisfying(KakaoAuthException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        server.verify();
    }

    @Test
    @DisplayName("카카오 서버 오류(5xx)면 502")
    void resolveUserId_whenKakaoServerFails_returnsBadGateway() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> client.resolveUserId("auth-code", REDIRECT_URI))
                .isInstanceOfSatisfying(KakaoAuthException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        server.verify();
    }
}
