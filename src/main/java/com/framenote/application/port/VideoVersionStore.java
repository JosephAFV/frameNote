package com.framenote.application.port;

import com.framenote.domain.VideoVersion;
import java.util.List;
import java.util.Optional;

public interface VideoVersionStore {
    Optional<VideoVersion> findById(String id);
    boolean existsByIdAndStatus(String id, String status);
    Optional<String> findVideoIdById(String id);
    List<VideoVersion> findByStatus(String status);
    List<VideoVersion> findByVideoIdOrderByVersionDesc(String videoId);
    boolean existsAvailableInProject(String projectId);
    <S extends VideoVersion> S save(S entity);
}
