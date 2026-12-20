package com.framenote.videos.application.port;

import com.framenote.videos.domain.VideoFormat;
import java.io.IOException;

/**
 * Normaliza contenedores no reproducibles directamente en navegador (como MKV, AVI o MOV)
 * hacia un archivo MP4 reproducible en HTML5 cuando FFmpeg está disponible.
 */
public interface MediaTranscoder {

    record StoredMedia(String storageKey, String mimeType, long finalSizeBytes, String videoCodec,
                       Integer width, Integer height, Long probedDurationMs) {}

    StoredMedia storeAndNormalize(String baseId, VideoFormat detectedFormat, MediaContent source) throws IOException;
}
