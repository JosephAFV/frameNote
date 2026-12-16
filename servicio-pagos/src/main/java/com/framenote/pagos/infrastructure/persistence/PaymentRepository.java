package com.framenote.pagos.infrastructure.persistence;

import com.framenote.pagos.application.port.PaymentStore;
import com.framenote.pagos.domain.Payment;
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
