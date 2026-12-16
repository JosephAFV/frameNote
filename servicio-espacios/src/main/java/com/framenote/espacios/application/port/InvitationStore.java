package com.framenote.espacios.application.port;

import com.framenote.espacios.domain.Invitation;
import java.util.List;
import java.util.Optional;

public interface InvitationStore {
    Optional<Invitation> findById(String id);
    Optional<Invitation> findByTokenHash(String tokenHash);
    List<Invitation> findByProjectIdAndRevokedFalseAndAcceptedAtIsNull(String projectId);
    <S extends Invitation> S save(S entity);
}
