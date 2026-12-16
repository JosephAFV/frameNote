package com.framenote.espacios.application.port;

import com.framenote.espacios.domain.PlanExtension;
import java.util.Optional;

public interface PlanExtensionStore {
    Optional<PlanExtension> findById(String paymentId);
    <S extends PlanExtension> S save(S entity);
}
