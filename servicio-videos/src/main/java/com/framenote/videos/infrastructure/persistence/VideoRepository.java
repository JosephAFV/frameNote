package com.framenote.videos.infrastructure.persistence;

import com.framenote.videos.application.port.VideoStore;
import com.framenote.videos.domain.Video;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto VideoStore. */
public interface VideoRepository extends JpaRepository<Video, String>, VideoStore {
    boolean existsByIdAndStatus(String id, String status);
    java.util.List<Video> findByProjectId(String projectId);
}
