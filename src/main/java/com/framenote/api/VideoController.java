package com.framenote.api;

import com.framenote.application.ContentDeletionService;
import com.framenote.application.VideoService;
import com.framenote.application.Views.MediaLink;
import com.framenote.application.port.MediaContent;
import com.framenote.domain.Video;
import com.framenote.domain.VideoVersion;
import com.framenote.infrastructure.media.LocalMediaStorage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class VideoController {
    private final VideoService videos;
    private final ContentDeletionService deletion;
    private final LocalMediaStorage storage;

    public VideoController(VideoService videos, ContentDeletionService deletion, LocalMediaStorage storage) {
        this.videos = videos;
        this.deletion = deletion;
        this.storage = storage;
    }

    public record VideoRequest(String title) {}

    @PostMapping("/projects/{pid}/videos")
    public Video create(@PathVariable String pid, @RequestBody VideoRequest r, @AuthenticationPrincipal Jwt jwt) {
        return videos.create(pid, jwt.getSubject(), r.title());
    }

    @GetMapping("/projects/{pid}/videos")
    public List<Video> list(@PathVariable String pid, @AuthenticationPrincipal Jwt jwt) {
        return videos.list(pid, jwt.getSubject());
    }

    @GetMapping("/videos/{vid}")
    public Video video(@PathVariable String vid, @AuthenticationPrincipal Jwt jwt) {
        return videos.video(vid, jwt.getSubject());
    }

    @GetMapping("/videos/{vid}/versions")
    public List<VideoVersion> versions(@PathVariable String vid, @AuthenticationPrincipal Jwt jwt) {
        return videos.versions(vid, jwt.getSubject());
    }

    /** durationMs es opcional: el servidor lee la duración real del MP4. */
    @PostMapping(value = "/videos/{vid}/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VideoVersion upload(@PathVariable String vid, @RequestParam(required = false) Long durationMs,
                               @RequestParam MultipartFile file, @AuthenticationPrincipal Jwt jwt) {
        MediaContent content = new MediaContent() {
            @Override public long size() { return file.getSize(); }
            @Override public InputStream open() throws IOException { return file.getInputStream(); }
        };
        return videos.upload(vid, jwt.getSubject(), durationMs, content);
    }

    @GetMapping("/versions/{id}")
    public VideoVersion version(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return videos.version(id, jwt.getSubject());
    }

    @GetMapping("/versions/{id}/stream")
    public MediaLink stream(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return videos.streamLink(id, jwt.getSubject());
    }

    /** Público pero protegido por firma temporal. Spring atiende "Range" para que el video se reproduzca por partes. */
    @GetMapping("/media/{versionId}")
    public ResponseEntity<Resource> media(@PathVariable String versionId, @RequestParam long exp, @RequestParam String sig) {
        String key = videos.resolveSignedMedia(versionId, exp, sig);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("video/mp4"))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .header("Accept-Ranges", "bytes")
                .body(storage.resource(key));
    }

    @DeleteMapping("/videos/{vid}")
    public Map<String, Boolean> deleteVideo(@PathVariable String vid, @AuthenticationPrincipal Jwt jwt) {
        deletion.deleteVideo(vid, jwt.getSubject());
        return Map.of("deleted", true);
    }

    @DeleteMapping("/versions/{id}")
    public Map<String, Boolean> deleteVersion(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        deletion.deleteVersion(id, jwt.getSubject());
        return Map.of("deleted", true);
    }
}
