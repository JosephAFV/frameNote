package com.framenote.pagos.application.port;

import com.framenote.pagos.domain.Payment;
import java.util.List;
import java.util.Optional;

public interface PaymentStore {
    Optional<Payment> findById(String id);
    /** Lee el pago con bloqueo de escritura para que dos capturas simultáneas no extiendan el plan dos veces. */
    Optional<Payment> lockById(String id);
    List<Payment> findByWorkspaceIdOrderByCreatedAtDesc(String workspaceId);
    List<Payment> findByStatus(String status);
    <S extends Payment> S save(S entity);
}
