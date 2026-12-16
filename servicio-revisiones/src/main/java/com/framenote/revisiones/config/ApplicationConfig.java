package com.framenote.revisiones.config;

import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.Notifier;
import com.framenote.revisiones.application.FeedbackService;
import com.framenote.revisiones.application.port.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Raíz de composición del servicio de revisiones. */
@Configuration
public class ApplicationConfig {
    @Bean
    FeedbackService feedbackService(ReviewContext context, AnnotationStore annotations, CommentStore comments,
                                    Notifier notifier, AccountDirectory directory, GeometryPolicy geometry) {
        return new FeedbackService(context, annotations, comments, notifier, directory, geometry);
    }
}
