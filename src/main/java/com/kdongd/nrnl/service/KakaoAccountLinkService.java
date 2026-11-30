package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.AuthProvider;
import com.kdongd.nrnl.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class KakaoAccountLinkService {
    private final UserRepository users;
    private final JdbcTemplate jdbc;

    public KakaoAccountLinkService(UserRepository users, JdbcTemplate jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public LoginLinks status(long userId) {
        var user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (user.getProvider() == AuthProvider.GOOGLE) {
            boolean linked = users.hasKakaoLink(userId);
            return new LoginLinks(!linked, linked
                    ? List.of(AuthProvider.GOOGLE, AuthProvider.KAKAO)
                    : List.of(AuthProvider.GOOGLE));
        }
        return new LoginLinks(false, user.getProvider() == AuthProvider.KAKAO
                ? List.of(AuthProvider.KAKAO) : List.of());
    }

    public record LoginLinks(boolean canLink, List<AuthProvider> providers) {}

    @Transactional
    public void link(long userId, String providerId) {
        var target = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (target.getProvider() != AuthProvider.GOOGLE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "기존 Google 계정에서 연결해주세요.");
        }

        var linked = users.findByKakaoLink(providerId);
        if (linked.isPresent()) {
            if (linked.get().getId().equals(userId)) return;
            throw conflict();
        }

        var previous = users.findByProviderAndProviderId(AuthProvider.KAKAO, providerId);
        if (previous.isPresent()) {
            var account = previous.get();
            if (account.getNickname() != null || hasSavedData(account.getId())) {
                throw conflict();
            }
        }

        users.insertKakaoLink(providerId, userId);
    }

    private boolean hasSavedData(long userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM user_profiles WHERE user_id = ?
                    UNION ALL SELECT 1 FROM workout WHERE user_id = ?
                    UNION ALL SELECT 1 FROM coaching_cache WHERE user_id = ?
                    UNION ALL SELECT 1 FROM community_post WHERE user_id = ?
                    UNION ALL SELECT 1 FROM community_comment WHERE user_id = ?
                    UNION ALL SELECT 1 FROM community_post_like WHERE user_id = ?
                    UNION ALL SELECT 1 FROM community_comment_like WHERE user_id = ?
                    UNION ALL SELECT 1 FROM crew WHERE leader_id = ?
                    UNION ALL SELECT 1 FROM crew_member WHERE user_id = ?
                    UNION ALL SELECT 1 FROM crew_application WHERE user_id = ?
                )
                """, Boolean.class, userId, userId, userId, userId, userId,
                userId, userId, userId, userId, userId));
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "기록이 있거나 이미 연결된 카카오 계정입니다.");
    }
}
