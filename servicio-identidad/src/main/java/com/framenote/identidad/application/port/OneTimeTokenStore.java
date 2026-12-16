package com.framenote.identidad.application.port;

import com.framenote.identidad.domain.OneTimeToken;
import java.util.List;
import java.util.Optional;

public interface OneTimeTokenStore {
    Optional<OneTimeToken> findByTokenHash(String tokenHash);
    List<OneTimeToken> findByAccountIdAndPurposeAndUsedAtIsNull(String accountId, String purpose);
    <S extends OneTimeToken> S save(S entity);
}
