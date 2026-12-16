package com.framenote.identidad.infrastructure.persistence;

import com.framenote.identidad.application.port.OneTimeTokenStore;
import com.framenote.identidad.domain.OneTimeToken;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto OneTimeTokenStore. */
public interface OneTimeTokenRepository extends JpaRepository<OneTimeToken, String>, OneTimeTokenStore {
    java.util.Optional<OneTimeToken> findByTokenHash(String tokenHash);
    java.util.List<OneTimeToken> findByAccountIdAndPurposeAndUsedAtIsNull(String accountId, String purpose);
}
