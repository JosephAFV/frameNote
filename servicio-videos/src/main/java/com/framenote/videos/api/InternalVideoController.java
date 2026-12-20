package com.framenote.videos.api;

import com.framenote.videos.application.VideoService;
import com.framenote.videos.application.Views.LatestVersion;
import com.framenote.videos.application.Views.VersionContext;
import com.framenote.videos.application.Views.VersionTechnicalMetadata;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** API interna: la usan espacios, revisiones y el asistente IA (requiere X-Internal-Token). */
@RestController
@RequestMapping("/internal")
public class InternalVideoController {
    private final VideoService videos;

    public InternalVideoController(VideoService videos) {
        this.videos = videos;
    }

    @GetMapping("/versions/{id}/context")
    public VersionContext version(@PathVariable String id, @RequestParam String accountId) {
        return videos.versionContext(id, accountId);
    }

    @GetMapping("/versions/{id}/metadata")
    public VersionTechnicalMetadata metadata(@PathVariable String id, @RequestParam String accountId) {
        return videos.technicalMetadata(id, accountId);
    }

    @GetMapping("/projects/{pid}/latest-versions")
    public List<LatestVersion> latest(@PathVariable String pid) {
        return videos.latestVersions(pid);
    }

    @GetMapping("/projects/{pid}/available-version")
    public Map<String, Boolean> available(@PathVariable String pid) {
        return Map.of("available", videos.hasAvailableVersion(pid));
    }

    @PostMapping("/projects/{pid}/remove-content")
    public Map<String, Integer> removeContent(@PathVariable String pid) {
        return Map.of("videos", videos.removeProjectContent(pid));
    }
}
