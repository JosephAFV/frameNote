package com.framenote.revisiones.api;

import com.framenote.revisiones.application.FeedbackService;
import com.framenote.revisiones.application.Views.AnnotationView;
import com.framenote.revisiones.application.Views.CommentView;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class FeedbackController {
    private final FeedbackService feedback;

    public FeedbackController(FeedbackService feedback) {
        this.feedback = feedback;
    }

    public record AnnotationRequest(long timestampMs, Double x, Double y, String text, String geometryJson) {}
    public record CommentRequest(String text) {}
    public record StateRequest(String state) {}

    @PostMapping("/versions/{vid}/annotations")
    public AnnotationView annotate(@PathVariable String vid, @RequestBody AnnotationRequest r, @AuthenticationPrincipal Jwt jwt) {
        return feedback.annotate(vid, jwt.getSubject(), r.timestampMs(), r.x(), r.y(), r.text(), r.geometryJson());
    }

    @GetMapping("/versions/{vid}/annotations")
    public List<AnnotationView> annotations(@PathVariable String vid, @AuthenticationPrincipal Jwt jwt) {
        return feedback.list(vid, jwt.getSubject());
    }

    @PostMapping("/annotations/{aid}/comments")
    public CommentView comment(@PathVariable String aid, @RequestBody CommentRequest r, @AuthenticationPrincipal Jwt jwt) {
        return feedback.comment(aid, jwt.getSubject(), r.text());
    }

    @GetMapping("/annotations/{aid}/comments")
    public List<CommentView> comments(@PathVariable String aid, @AuthenticationPrincipal Jwt jwt) {
        return feedback.comments(aid, jwt.getSubject());
    }

    @PatchMapping("/annotations/{aid}/status")
    public AnnotationView status(@PathVariable String aid, @RequestBody StateRequest r, @AuthenticationPrincipal Jwt jwt) {
        return feedback.changeStatus(aid, jwt.getSubject(), r.state());
    }

    @DeleteMapping("/annotations/{aid}")
    public Map<String, Boolean> delete(@PathVariable String aid, @AuthenticationPrincipal Jwt jwt) {
        feedback.delete(aid, jwt.getSubject());
        return Map.of("deleted", true);
    }

    @GetMapping("/projects/{pid}/review-summary")
    public com.framenote.revisiones.application.Views.ReviewSummary summary(@PathVariable String pid,
                                                                           @AuthenticationPrincipal Jwt jwt) {
        return feedback.summary(pid, jwt.getSubject());
    }
}
