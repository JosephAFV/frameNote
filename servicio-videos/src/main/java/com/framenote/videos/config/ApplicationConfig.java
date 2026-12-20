package com.framenote.videos.config;

import com.framenote.common.internal.Notifier;
import com.framenote.common.tx.TransactionEvents;
import com.framenote.videos.application.ApplicationSettings;
import com.framenote.videos.application.MediaCleanupService;
import com.framenote.videos.application.VideoService;
import com.framenote.videos.application.port.*;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Raíz de composición del servicio de videos. */
@Configuration
@EnableConfigurationProperties(VideosProperties.class)
public class ApplicationConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    VideoService videoService(ProjectDirectory projects, VideoStore videos, VideoVersionStore versions,
                              MediaStorage storage, MediaInspector inspector, MediaTranscoder transcoder,
                              MediaUrlSigner signer, TransactionEvents transactions, Notifier notifier,
                              VideosProperties properties, Clock clock) {
        return new VideoService(projects, videos, versions, storage, inspector, transcoder, signer, transactions,
                notifier, new ApplicationSettings(properties.media().linkTtl()), clock);
    }

    @Bean
    MediaCleanupService mediaCleanupService(VideoVersionStore versions, VideoStore videos, ProjectDirectory projects,
                                            MediaStorage storage) {
        return new MediaCleanupService(versions, videos, projects, storage);
    }
}
