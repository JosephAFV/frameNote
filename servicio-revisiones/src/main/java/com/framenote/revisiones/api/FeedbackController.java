package com.framenote.revisiones.api;

import com.framenote.common.security.GatewayHeaders;
import com.framenote.revisiones.application.FeedbackService;
import com.framenote.revisiones.application.Views.AnnotationView;
import com.framenote.revisiones.application.Views.CommentView;
import java.util.List;
import java.util.Map;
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
    public AnnotationView annotate(@PathVariable String vid, @RequestBody AnnotationRequest r,
                                   @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return feedback.annotate(vid, accountId, r.timestampMs(), r.x(), r.y(), r.text(), r.geometryJson());
    }

    @GetMapping("/versions/{vid}/annotations")
    public List<AnnotationView> annotations(@PathVariable String vid,
                                            @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return feedback.list(vid, accountId);
    }

    @PostMapping("/annotations/{aid}/comments")
    public CommentView comment(@PathVariable String aid, @RequestBody CommentRequest r,
                               @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return feedback.comment(aid, accountId, r.text());
    }

    @GetMapping("/annotations/{aid}/comments")
    public List<CommentView> comments(@PathVariable String aid,
                                      @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return feedback.comments(aid, accountId);
    }

    @PatchMapping("/annotations/{aid}/status")
    public AnnotationView status(@PathVariable String aid, @RequestBody StateRequest r,
                                 @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return feedback.changeStatus(aid, accountId, r.state());
    }

    @DeleteMapping("/annotations/{aid}")
    public Map<String, Boolean> delete(@PathVariable String aid,
                                       @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        feedback.delete(aid, accountId);
        return Map.of("deleted", true);
    }

    @GetMapping("/projects/{pid}/review-summary")
    public com.framenote.revisiones.application.Views.ReviewSummary summary(
            @PathVariable String pid,
            @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return feedback.summary(pid, accountId);
    }
}
