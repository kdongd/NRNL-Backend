package com.kdongd.nrnl.security;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Arrays;

@Component
public class KakaoOAuthClient {
    private final RestClient client;
    private final String clientId;
    private final String clientSecret;
    private final String[] redirectUris;

    public KakaoOAuthClient(
            @Value("${kakao.client-id:}") String clientId,
            @Value("${kakao.client-secret:}") String clientSecret,
            @Value("${kakao.redirect-uris:}") String redirectUris) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUris = redirectUris.split(",");

        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().requestFactory(requestFactory).build();
    }

    public String resolveUserId(String code, String redirectUri) {
        if (clientId.isBlank() || clientSecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "카카오 로그인 설정이 필요합니다.");
        }
        if (Arrays.stream(redirectUris).map(String::trim).noneMatch(redirectUri::equals)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "허용되지 않은 카카오 리다이렉트 URI입니다.");
        }

        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("code", code);

        try {
            var token = client.post().uri("https://kauth.kakao.com/oauth/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                    .retrieve().body(Token.class);
            if (token == null || token.accessToken() == null || token.accessToken().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "카카오 토큰 응답을 확인할 수 없습니다.");
            }

            var user = client.get().uri("https://kapi.kakao.com/v2/user/me")
                    .headers(headers -> headers.setBearerAuth(token.accessToken()))
                    .retrieve().body(KakaoUser.class);
            if (user == null || user.id() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "카카오 계정 정보를 확인할 수 없습니다.");
            }
            return user.id().toString();
        } catch (RestClientResponseException error) {
            if (error.getStatusCode().is4xxClientError()) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "카카오 인증이 거부되었습니다.");
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "카카오 서버 응답에 문제가 있습니다.");
        } catch (RestClientException error) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "카카오 서버에 연결할 수 없습니다.");
        }
    }

    private record Token(@JsonProperty("access_token") String accessToken) {
    }

    private record KakaoUser(Long id) {
    }
}
