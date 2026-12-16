package com.framenote.infrastructure.persistence;

import com.framenote.application.port.RefreshTokenStore;
import com.framenote.domain.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto RefreshTokenStore. */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, String>, RefreshTokenStore {
    java.util.Optional<RefreshToken> findByTokenHash(String tokenHash);
    java.util.List<RefreshToken> findByAccountIdAndRevokedAtIsNull(String accountId);
    java.util.List<RefreshToken> findByExpiresAtBefore(java.time.Instant moment);
}
