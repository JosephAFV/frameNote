package com.framenote.infrastructure.persistence;

import com.framenote.application.port.AnnotationStore;
import com.framenote.domain.Annotation;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto AnnotationStore. */
public interface AnnotationRepository extends JpaRepository<Annotation, String>, AnnotationStore {
    java.util.List<Annotation> findByVersionIdOrderByTimestampMsAsc(String versionId);
}
