package com.framenote.videos.api;

import com.framenote.videos.application.VideoService;
import com.framenote.videos.application.Views.VersionContext;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** API interna: la usan espacios y revisiones (requiere X-Internal-Token). */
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

    @GetMapping("/projects/{pid}/latest-versions")
    public java.util.List<com.framenote.videos.application.Views.LatestVersion> latest(@PathVariable String pid) {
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
