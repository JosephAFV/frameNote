package com.framenote.revisiones.infrastructure.persistence;

import com.framenote.revisiones.application.port.CommentStore;
import com.framenote.revisiones.domain.Comment;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto CommentStore. */
public interface CommentRepository extends JpaRepository<Comment, String>, CommentStore {
    java.util.List<Comment> findByAnnotationIdOrderByCreatedAtAsc(String annotationId);
}
