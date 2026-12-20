package com.framenote.videos.infrastructure.media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.framenote.videos.application.port.MediaContent;
import com.framenote.videos.application.port.MediaTranscoder;
import com.framenote.videos.domain.VideoFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Almacena el archivo subido, extrae metadatos reales con ffprobe (códec, resolución y duración)
 * y convierte contenedores no nativos de navegador (MOV, MKV, AVI) a MP4 H.264/AAC con faststart.
 * Si FFmpeg no está instalado en el entorno local de pruebas, guarda el contenedor original sin fallar.
 */
@Component
public class FfmpegMediaTranscoder implements MediaTranscoder {

    private static final Logger log = LoggerFactory.getLogger(FfmpegMediaTranscoder.class);

    private final LocalMediaStorage storage;
    private final ObjectMapper objectMapper;
    private final boolean ffmpegAvailable;
    private final boolean ffprobeAvailable;

    public FfmpegMediaTranscoder(LocalMediaStorage storage, ObjectMapper objectMapper) {
        this.storage = storage;
        this.objectMapper = objectMapper;
        this.ffmpegAvailable = commandAvailable("ffmpeg");
        this.ffprobeAvailable = commandAvailable("ffprobe");
        log.info("Herramientas multimedia en servicio-videos · ffmpeg={} · ffprobe={}", ffmpegAvailable, ffprobeAvailable);
    }

    @Override
    public StoredMedia storeAndNormalize(String baseId, VideoFormat detectedFormat, MediaContent source) throws IOException {
        String rawKey = baseId + (detectedFormat.browserNative() ? detectedFormat.extension() : ".raw" + detectedFormat.extension());
        storage.save(rawKey, source);
        Path rawPath = storage.pathOf(rawKey);

        ProbeResult probe = ffprobeAvailable ? probeFile(rawPath) : ProbeResult.EMPTY;

        if (!detectedFormat.browserNative() && ffmpegAvailable) {
            String mp4Key = baseId + ".mp4";
            Path mp4Path = storage.pathOf(mp4Key);
            boolean converted = convertToBrowserMp4(rawPath, mp4Path, probe.videoCodec());
            if (converted && Files.exists(mp4Path) && Files.size(mp4Path) > 0) {
                Files.deleteIfExists(rawPath);
                ProbeResult finalProbe = ffprobeAvailable ? probeFile(mp4Path) : probe;
                long finalSize = Files.size(mp4Path);
                return new StoredMedia(
                        mp4Key,
                        VideoFormat.MP4.mimeType(),
                        finalSize,
                        finalProbe.videoCodec() != null ? finalProbe.videoCodec() : "h264",
                        finalProbe.width() != null ? finalProbe.width() : probe.width(),
                        finalProbe.height() != null ? finalProbe.height() : probe.height(),
                        finalProbe.durationMs() != null ? finalProbe.durationMs() : probe.durationMs());
            }
            Files.deleteIfExists(mp4Path);
        }

        // Si ya es nativo (MP4/WEBM) o FFmpeg no está instalado localmente, se conserva el archivo guardado.
        String finalKey = rawKey;
        if (!detectedFormat.browserNative()) {
            finalKey = baseId + detectedFormat.extension();
            Files.move(rawPath, storage.pathOf(finalKey));
        }
        long finalSize = Files.size(storage.pathOf(finalKey));
        return new StoredMedia(
                finalKey,
                detectedFormat.mimeType(),
                finalSize,
                probe.videoCodec(),
                probe.width(),
                probe.height(),
                probe.durationMs());
    }

    private boolean convertToBrowserMp4(Path input, Path output, String sourceVideoCodec) {
        try {
            // Si el flujo de video ya es H.264 compatible, remux rápido sin recodificar video; si no, transcodifica a libx264.
            boolean canCopyVideo = "h264".equalsIgnoreCase(sourceVideoCodec);
            List<String> command = canCopyVideo
                    ? List.of("ffmpeg", "-y", "-v", "error", "-i", input.toString(),
                              "-c:v", "copy", "-c:a", "aac", "-movflags", "+faststart", output.toString())
                    : List.of("ffmpeg", "-y", "-v", "error", "-i", input.toString(),
                              "-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-pix_fmt", "yuv420p",
                              "-c:a", "aac", "-movflags", "+faststart", output.toString());

            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            String outputLog = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            boolean finished = process.waitFor(5, TimeUnit.MINUTES);
            if (!finished) {
                process.destroyForcibly();
                log.warn("Tiempo agotado al convertir video con FFmpeg");
                return false;
            }
            if (process.exitValue() != 0) {
                log.warn("FFmpeg devolvió código {}: {}", process.exitValue(), outputLog);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("No se pudo convertir a MP4 con FFmpeg: {}", e.getMessage());
            return false;
        }
    }

    private ProbeResult probeFile(Path file) {
        try {
            Process process = new ProcessBuilder(
                    "ffprobe", "-v", "quiet", "-print_format", "json",
                    "-show_format", "-show_streams", file.toString())
                    .start();
            byte[] stdout = process.getInputStream().readAllBytes();
            if (!process.waitFor(30, TimeUnit.SECONDS) || process.exitValue() != 0) {
                process.destroyForcibly();
                return ProbeResult.EMPTY;
            }
            JsonNode root = objectMapper.readTree(stdout);
            Long durationMs = null;
            JsonNode durationNode = root.path("format").path("duration");
            if (!durationNode.isMissingNode() && !durationNode.asText().isBlank()) {
                double seconds = Double.parseDouble(durationNode.asText());
                if (seconds > 0) durationMs = Math.round(seconds * 1000.0);
            }
            String codec = null;
            Integer width = null;
            Integer height = null;
            for (JsonNode stream : root.path("streams")) {
                if ("video".equals(stream.path("codec_type").asText())) {
                    codec = stream.path("codec_name").asText(null);
                    if (stream.hasNonNull("width")) width = stream.get("width").asInt();
                    if (stream.hasNonNull("height")) height = stream.get("height").asInt();
                    if (durationMs == null && stream.hasNonNull("duration")) {
                        double s = Double.parseDouble(stream.get("duration").asText());
                        if (s > 0) durationMs = Math.round(s * 1000.0);
                    }
                    break;
                }
            }
            return new ProbeResult(durationMs, codec, width, height);
        } catch (Exception e) {
            return ProbeResult.EMPTY;
        }
    }

    private static boolean commandAvailable(String binary) {
        try {
            Process p = new ProcessBuilder(binary, "-version").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private record ProbeResult(Long durationMs, String videoCodec, Integer width, Integer height) {
        static final ProbeResult EMPTY = new ProbeResult(null, null, null, null);
    }
}
