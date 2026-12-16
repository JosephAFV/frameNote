package com.framenote.infrastructure.persistence;

import com.framenote.application.port.OneTimeTokenStore;
import com.framenote.domain.OneTimeToken;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto OneTimeTokenStore. */
public interface OneTimeTokenRepository extends JpaRepository<OneTimeToken, String>, OneTimeTokenStore {
    java.util.Optional<OneTimeToken> findByTokenHash(String tokenHash);
    java.util.List<OneTimeToken> findByAccountIdAndPurposeAndUsedAtIsNull(String accountId, String purpose);
}
