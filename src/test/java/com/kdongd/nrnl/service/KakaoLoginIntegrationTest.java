package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.AuthProvider;
import com.kdongd.nrnl.domain.User;
import com.kdongd.nrnl.dto.AuthTokens;
import com.kdongd.nrnl.exception.KakaoAuthException;
import com.kdongd.nrnl.repository.UserRepository;
import com.kdongd.nrnl.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 카카오 서버 호출(KakaoOAuthClient)은 별도 테스트에서 검증하고,
// 여기서는 카카오 사용자 ID를 받은 이후의 로그인·계정 연결을 실제 PostgreSQL(V10 포함)로 검증한다.
@Testcontainers
@SpringBootTest
class KakaoLoginIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private AuthService authService;

    @Autowired
    private KakaoAccountLinkService links;

    @Autowired
    private UserRepository users;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Test
    @DisplayName("처음 카카오로 로그인하면 계정을 만들고, 다시 로그인하면 같은 계정을 쓴다")
    void firstLoginCreatesAccountAndNextLoginReusesIt() {
        String providerId = kakaoId();

        Long firstUserId = userIdOf(authService.loginWithKakao(providerId));
        Long secondUserId = userIdOf(authService.loginWithKakao(providerId));

        assertThat(secondUserId).isEqualTo(firstUserId);
        assertThat(users.findByProviderAndProviderId(AuthProvider.KAKAO, providerId))
                .get().extracting(User::getId).isEqualTo(firstUserId);
    }

    @Test
    @DisplayName("구글 계정에 카카오를 연결하면, 카카오 로그인은 그 구글 계정으로 들어간다")
    void linkedGoogleAccountIsUsedForKakaoLogin() {
        User google = googleUser();
        String providerId = kakaoId();

        links.link(google.getId(), providerId);

        assertThat(links.status(google.getId()).canLink()).isFalse();
        assertThat(links.status(google.getId()).providers())
                .containsExactly(AuthProvider.GOOGLE, AuthProvider.KAKAO);
        assertThat(userIdOf(authService.loginWithKakao(providerId))).isEqualTo(google.getId());
    }

    @Test
    @DisplayName("기록이 없는 기존 카카오 계정은 구글 계정으로 연결을 옮길 수 있다")
    void emptyKakaoAccountCanBeLinkedToGoogleAccount() {
        String providerId = kakaoId();
        authService.loginWithKakao(providerId);
        User google = googleUser();

        links.link(google.getId(), providerId);

        assertThat(userIdOf(authService.loginWithKakao(providerId))).isEqualTo(google.getId());
    }

    @Test
    @DisplayName("구글 계정이 아니면 카카오를 연결할 수 없다")
    void nonGoogleAccountCannotLink() {
        User local = users.save(User.create(UUID.randomUUID() + "@test.com", "encoded-password"));

        assertConflict(() -> links.link(local.getId(), kakaoId()));
    }

    @Test
    @DisplayName("이미 다른 계정에 연결된 카카오 계정은 연결할 수 없다")
    void kakaoAccountLinkedElsewhereCannotBeLinkedAgain() {
        String providerId = kakaoId();
        links.link(googleUser().getId(), providerId);

        assertConflict(() -> links.link(googleUser().getId(), providerId));
    }

    @Test
    @DisplayName("이미 사용 중인(닉네임이 있는) 카카오 계정은 연결할 수 없다")
    void kakaoAccountInUseCannotBeLinked() {
        String providerId = kakaoId();
        Long kakaoUserId = userIdOf(authService.loginWithKakao(providerId));
        User kakaoUser = users.findById(kakaoUserId).orElseThrow();
        kakaoUser.updateNickname("카카오" + UUID.randomUUID().toString().substring(0, 4));
        users.saveAndFlush(kakaoUser);

        assertConflict(() -> links.link(googleUser().getId(), providerId));
    }

    private Long userIdOf(AuthTokens tokens) {
        return jwtTokenProvider.getUserId(tokens.accessToken());
    }

    private User googleUser() {
        return users.save(User.createOAuth(UUID.randomUUID() + "@gmail.com", AuthProvider.GOOGLE,
                "google-" + UUID.randomUUID()));
    }

    private String kakaoId() {
        return "kakao-" + UUID.randomUUID();
    }

    private void assertConflict(Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOfSatisfying(KakaoAuthException.class,
                error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }
}
