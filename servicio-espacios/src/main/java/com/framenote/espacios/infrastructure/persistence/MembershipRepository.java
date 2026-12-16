package com.framenote.espacios.infrastructure.persistence;

import com.framenote.espacios.application.port.MembershipStore;
import com.framenote.espacios.domain.Membership;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto MembershipStore. */
public interface MembershipRepository extends JpaRepository<Membership, String>, MembershipStore {
    java.util.List<Membership> findByWorkspaceId(String workspaceId);
    java.util.List<Membership> findByAccountId(String accountId);
    java.util.Optional<Membership> findByWorkspaceIdAndAccountId(String workspaceId, String accountId);
}
