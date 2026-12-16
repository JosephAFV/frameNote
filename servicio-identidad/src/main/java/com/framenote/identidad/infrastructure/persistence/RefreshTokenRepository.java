package com.framenote.identidad.infrastructure.persistence;

import com.framenote.identidad.application.port.RefreshTokenStore;
import com.framenote.identidad.domain.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto RefreshTokenStore. */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, String>, RefreshTokenStore {
    java.util.Optional<RefreshToken> findByTokenHash(String tokenHash);
    java.util.List<RefreshToken> findByAccountIdAndRevokedAtIsNull(String accountId);
    java.util.List<RefreshToken> findByExpiresAtBefore(java.time.Instant moment);
}
