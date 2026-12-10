package com.kdongd.nrnl.security;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.kdongd.nrnl.exception.KakaoAuthException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

@Component
public class KakaoOAuthClient {

    private static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
    private static final String USER_URL = "https://kapi.kakao.com/v2/user/me";

    private final RestClient client;
    private final String clientId;
    private final String clientSecret;
    private final List<String> redirectUris;

    @Autowired
    public KakaoOAuthClient(
            @Value("${kakao.client-id:}") String clientId,
            @Value("${kakao.client-secret:}") String clientSecret,
            @Value("${kakao.redirect-uris:}") String redirectUris) {
        this(defaultClient(), clientId, clientSecret, redirectUris);
    }

    // 테스트에서 MockRestServiceServer가 붙은 RestClient를 넣기 위한 생성자
    KakaoOAuthClient(RestClient client, String clientId, String clientSecret, String redirectUris) {
        this.client = client;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUris = Arrays.stream(redirectUris.split(","))
                .map(String::trim)
                .filter(uri -> !uri.isEmpty())
                .toList();
    }

    private static RestClient defaultClient() {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(requestFactory).build();
    }

    // 인가 코드로 카카오 토큰을 받고, 그 토큰으로 카카오 사용자 ID를 조회한다.
    public String resolveUserId(String code, String redirectUri) {
        if (clientId.isBlank() || clientSecret.isBlank()) {
            throw KakaoAuthException.serviceUnavailable("카카오 로그인 설정이 필요합니다.");
        }
        if (!redirectUris.contains(redirectUri)) {
            throw KakaoAuthException.badRequest("허용되지 않은 카카오 리다이렉트 URI입니다.");
        }

        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("code", code);

        try {
            Token token = client.post().uri(TOKEN_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Token.class);
            if (token == null || token.accessToken() == null || token.accessToken().isBlank()) {
                throw KakaoAuthException.badGateway("카카오 토큰 응답을 확인할 수 없습니다.");
            }

            KakaoUser user = client.get().uri(USER_URL)
                    .headers(headers -> headers.setBearerAuth(token.accessToken()))
                    .retrieve()
                    .body(KakaoUser.class);
            if (user == null || user.id() == null) {
                throw KakaoAuthException.badGateway("카카오 계정 정보를 확인할 수 없습니다.");
            }
            return user.id().toString();
        } catch (RestClientResponseException error) {
            if (error.getStatusCode().is4xxClientError()) {
                throw KakaoAuthException.unauthorized("카카오 인증이 거부되었습니다.");
            }
            throw KakaoAuthException.badGateway("카카오 서버 응답에 문제가 있습니다.");
        } catch (RestClientException error) {
            throw KakaoAuthException.badGateway("카카오 서버에 연결할 수 없습니다.");
        }
    }

    record Token(@JsonProperty("access_token") String accessToken) {
    }

    record KakaoUser(Long id) {
    }
}
