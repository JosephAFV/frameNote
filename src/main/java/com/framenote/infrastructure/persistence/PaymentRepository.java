package com.framenote.infrastructure.persistence;

import com.framenote.application.port.PaymentStore;
import com.framenote.domain.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Adaptador Spring Data del puerto PaymentStore. */
public interface PaymentRepository extends JpaRepository<Payment, String>, PaymentStore {
    java.util.List<Payment> findByWorkspaceIdOrderByCreatedAtDesc(String workspaceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    java.util.Optional<Payment> lockById(@Param("id") String id);
}
