package com.framenote.videos.api;

import com.framenote.common.security.GatewayHeaders;
import com.framenote.videos.application.VideoService;
import com.framenote.videos.application.Views.MediaLink;
import com.framenote.videos.application.Views.ResolvedMedia;
import com.framenote.videos.application.Views.SupportedFormatView;
import com.framenote.videos.application.port.MediaContent;
import com.framenote.videos.domain.Video;
import com.framenote.videos.domain.VideoVersion;
import com.framenote.videos.infrastructure.media.LocalMediaStorage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class VideoController {
    private final VideoService videos;
    private final LocalMediaStorage storage;

    public VideoController(VideoService videos, LocalMediaStorage storage) {
        this.videos = videos;
        this.storage = storage;
    }

    public record VideoRequest(String title) {}

    /** Catálogo de formatos de video admitidos (MP4, WEBM, MOV, MKV, AVI). */
    @GetMapping("/videos/formats")
    public List<SupportedFormatView> formats() {
        return videos.supportedFormats();
    }

    @PostMapping("/projects/{pid}/videos")
    public Video create(@PathVariable String pid, @RequestBody VideoRequest r,
                        @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return videos.create(pid, accountId, r.title());
    }

    @GetMapping("/projects/{pid}/videos")
    public List<Video> list(@PathVariable String pid,
                            @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return videos.list(pid, accountId);
    }

    @GetMapping("/videos/{vid}")
    public Video video(@PathVariable String vid,
                       @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return videos.video(vid, accountId);
    }

    @GetMapping("/videos/{vid}/versions")
    public List<VideoVersion> versions(@PathVariable String vid,
                                       @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return videos.versions(vid, accountId);
    }

    /** Sube una versión en cualquiera de los formatos soportados (MP4, WEBM, MOV, MKV, AVI). */
    @PostMapping(value = "/videos/{vid}/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VideoVersion upload(@PathVariable String vid, @RequestParam(required = false) Long durationMs,
                               @RequestParam(required = false) String changeNotes,
                               @RequestParam MultipartFile file,
                               @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        MediaContent content = new MediaContent() {
            @Override public long size() { return file.getSize(); }
            @Override public InputStream open() throws IOException { return file.getInputStream(); }
        };
        return videos.upload(vid, accountId, durationMs, content, changeNotes);
    }

    @GetMapping("/versions/{id}")
    public VideoVersion version(@PathVariable String id,
                                @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return videos.version(id, accountId);
    }

    @GetMapping("/versions/{id}/stream")
    public MediaLink stream(@PathVariable String id,
                            @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return videos.streamLink(id, accountId);
    }

    /** Público pero protegido por firma temporal. Sirve el MIME real (video/mp4, video/webm, etc.) con HTTP Range. */
    @GetMapping("/media/{versionId}")
    public ResponseEntity<Resource> media(@PathVariable String versionId, @RequestParam long exp, @RequestParam String sig) {
        ResolvedMedia resolved = videos.resolveSignedMediaResource(versionId, exp, sig);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(resolved.mimeType()))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .header("Accept-Ranges", "bytes")
                .body(storage.resource(resolved.storageKey()));
    }

    @DeleteMapping("/videos/{vid}")
    public Map<String, Boolean> deleteVideo(@PathVariable String vid,
                                            @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        videos.deleteVideo(vid, accountId);
        return Map.of("deleted", true);
    }

    @DeleteMapping("/versions/{id}")
    public Map<String, Boolean> deleteVersion(@PathVariable String id,
                                              @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        videos.deleteVersion(id, accountId);
        return Map.of("deleted", true);
    }
}
