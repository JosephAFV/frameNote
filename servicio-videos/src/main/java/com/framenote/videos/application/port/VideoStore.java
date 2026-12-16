package com.framenote.videos.application.port;

import com.framenote.videos.domain.Video;

public interface VideoStore {
    java.util.Optional<Video> findById(String id);
    boolean existsByIdAndStatus(String id, String status);
    <S extends Video> S save(S entity);
    java.util.List<Video> findByProjectId(String projectId);
}
