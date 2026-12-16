package com.framenote.identidad.application.port;

import com.framenote.identidad.domain.RefreshToken;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RefreshTokenStore {
    Optional<RefreshToken> findByTokenHash(String tokenHash);
    List<RefreshToken> findByAccountIdAndRevokedAtIsNull(String accountId);
    List<RefreshToken> findByExpiresAtBefore(Instant moment);
    <S extends RefreshToken> S save(S entity);
    void delete(RefreshToken entity);
}
