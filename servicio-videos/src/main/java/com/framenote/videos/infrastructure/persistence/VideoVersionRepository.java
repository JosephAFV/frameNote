package com.framenote.videos.infrastructure.persistence;

import com.framenote.videos.application.port.VideoVersionStore;
import com.framenote.videos.domain.VideoVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Adaptador Spring Data del puerto VideoVersionStore. */
public interface VideoVersionRepository extends JpaRepository<VideoVersion, String>, VideoVersionStore {
    @Query("select v.videoId from VideoVersion v where v.id = ?1")
    java.util.Optional<String> findVideoIdById(String id);
    java.util.List<VideoVersion> findByStatus(String status);
    boolean existsByIdAndStatus(String id, String status);
    java.util.List<VideoVersion> findByVideoIdOrderByVersionDesc(String videoId);

    @Query("select count(v) > 0 from VideoVersion v, Video video where v.videoId = video.id and video.projectId = ?1"
            + " and v.status = 'AVAILABLE' and (video.status is null or video.status <> 'DELETED')")
    boolean existsAvailableInProject(String projectId);
}
