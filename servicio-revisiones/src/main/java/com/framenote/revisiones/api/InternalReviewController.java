package com.framenote.revisiones.api;

import com.framenote.revisiones.application.FeedbackService;
import com.framenote.revisiones.application.Views.ReviewSummary;
import org.springframework.web.bind.annotation.*;

/** API interna: espacios consulta el avance de la revisión antes de aprobar (requiere X-Internal-Token). */
@RestController
@RequestMapping("/internal")
public class InternalReviewController {
    private final FeedbackService feedback;

    public InternalReviewController(FeedbackService feedback) {
        this.feedback = feedback;
    }

    @GetMapping("/projects/{pid}/review-summary")
    public ReviewSummary summary(@PathVariable String pid) {
        return feedback.summary(pid);
    }

    /** Consulta interna usada por servicio-asistente (Python + Ollama) para sintetizar mejoras del video. */
    @GetMapping("/versions/{vid}/annotations")
    public java.util.List<com.framenote.revisiones.application.Views.AnnotationView> versionAnnotations(
            @PathVariable String vid, @RequestParam String accountId) {
        return feedback.list(vid, accountId);
    }
}
