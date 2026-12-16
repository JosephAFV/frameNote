package com.framenote.application.port;

import com.framenote.domain.Payment;
import java.util.List;
import java.util.Optional;

public interface PaymentStore {
    Optional<Payment> findById(String id);
    /** Lee el pago con bloqueo de escritura para que dos capturas simultáneas no extiendan el plan dos veces. */
    Optional<Payment> lockById(String id);
    List<Payment> findByWorkspaceIdOrderByCreatedAtDesc(String workspaceId);
    <S extends Payment> S save(S entity);
}
