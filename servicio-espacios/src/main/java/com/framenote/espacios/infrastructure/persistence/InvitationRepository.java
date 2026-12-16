package com.framenote.espacios.infrastructure.persistence;

import com.framenote.espacios.application.port.InvitationStore;
import com.framenote.espacios.domain.Invitation;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto InvitationStore. */
public interface InvitationRepository extends JpaRepository<Invitation, String>, InvitationStore {
    java.util.Optional<Invitation> findByTokenHash(String tokenHash);
    java.util.List<Invitation> findByProjectIdAndRevokedFalseAndAcceptedAtIsNull(String projectId);
}
