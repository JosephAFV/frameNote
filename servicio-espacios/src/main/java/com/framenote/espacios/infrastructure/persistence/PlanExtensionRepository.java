package com.framenote.espacios.infrastructure.persistence;

import com.framenote.espacios.application.port.PlanExtensionStore;
import com.framenote.espacios.domain.PlanExtension;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanExtensionRepository extends JpaRepository<PlanExtension, String>, PlanExtensionStore {}
