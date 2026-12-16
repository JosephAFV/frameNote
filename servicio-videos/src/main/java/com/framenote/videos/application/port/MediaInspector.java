package com.framenote.videos.application.port;

/** Lee los metadatos del archivo en el servidor, sin confiar en el navegador. */
public interface MediaInspector {
    MediaInfo inspect(MediaContent content);

    /**
     * @param validContainer el archivo tiene la estructura esperada (MP4)
     * @param durationMs duración leída del archivo, o nulo si no se pudo determinar
     */
    record MediaInfo(boolean validContainer, Long durationMs) {}
}
