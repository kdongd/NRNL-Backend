package com.kdongd.nrnl.repository;

import com.kdongd.nrnl.domain.User;
import com.kdongd.nrnl.domain.AuthProvider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    @Query(value = "SELECT u.* FROM users u JOIN kakao_account_link l ON l.user_id = u.id WHERE l.provider_id = :providerId", nativeQuery = true)
    Optional<User> findByKakaoLink(String providerId);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM kakao_account_link WHERE user_id = :userId)", nativeQuery = true)
    boolean hasKakaoLink(long userId);

    @Modifying
    @Query(value = "INSERT INTO kakao_account_link (provider_id, user_id) VALUES (:providerId, :userId)", nativeQuery = true)
    void insertKakaoLink(String providerId, long userId);

    Optional<User> findByProviderAndProviderId(AuthProvider provider, String providerId);
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);
    boolean existsByNicknameNormalized(String nicknameNormalized);
}
