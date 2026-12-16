package com.framenote.espacios.application.port;

import com.framenote.espacios.domain.Membership;
import java.util.List;
import java.util.Optional;

public interface MembershipStore {
    Optional<Membership> findById(String id);
    List<Membership> findByWorkspaceId(String workspaceId);
    List<Membership> findByAccountId(String accountId);
    Optional<Membership> findByWorkspaceIdAndAccountId(String workspaceId, String accountId);
    <S extends Membership> S save(S entity);
    void delete(Membership entity);
}
