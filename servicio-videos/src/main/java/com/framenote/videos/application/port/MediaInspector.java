package com.framenote.videos.application.port;

import com.framenote.videos.domain.VideoFormat;

/** Lee los metadatos reales del contenedor de video en el servidor (MP4, WEBM, MOV, MKV, AVI). */
public interface MediaInspector {
    MediaInfo inspect(MediaContent content);

    /**
     * @param validContainer el archivo corresponde a un contenedor de video soportado
     * @param durationMs     duración leída del archivo, o nulo si no se pudo determinar
     * @param format         formato detectado por cabecera binaria (magic bytes)
     * @param videoCodec     códec de video detectado (p. ej. h264, vp9, hevc), opcional
     * @param width          ancho en píxeles, opcional
     * @param height         alto en píxeles, opcional
     */
    record MediaInfo(
            boolean validContainer,
            Long durationMs,
            VideoFormat format,
            String videoCodec,
            Integer width,
            Integer height) {

        public MediaInfo(boolean validContainer, Long durationMs) {
            this(validContainer, durationMs, validContainer ? VideoFormat.MP4 : null, null, null, null);
        }
    }
}
