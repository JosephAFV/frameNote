package com.framenote.videos.domain;

import java.util.Arrays;
import java.util.List;

/**
 * Formatos de contenedor multimedia admitidos por FrameNote.
 * Los formatos nativos web (MP4, WEBM) se sirven directamente; MOV, MKV y AVI se normalizan a MP4 H.264
 * cuando FFmpeg está disponible en el contenedor para garantizar reproducción universal en el navegador.
 */
public enum VideoFormat {
    MP4("MP4", ".mp4", "video/mp4", true, "MPEG-4 Part 14 (H.264/AAC)"),
    WEBM("WEBM", ".webm", "video/webm", true, "WebM (VP8/VP9/AV1)"),
    MOV("MOV", ".mov", "video/quicktime", false, "Apple QuickTime Movie"),
    MKV("MKV", ".mkv", "video/x-matroska", false, "Matroska Multimedia Container"),
    AVI("AVI", ".avi", "video/x-msvideo", false, "Audio Video Interleave");

    private final String code;
    private final String extension;
    private final String mimeType;
    private final boolean browserNative;
    private final String description;

    VideoFormat(String code, String extension, String mimeType, boolean browserNative, String description) {
        this.code = code;
        this.extension = extension;
        this.mimeType = mimeType;
        this.browserNative = browserNative;
        this.description = description;
    }

    public String code() { return code; }
    public String extension() { return extension; }
    public String mimeType() { return mimeType; }
    public boolean browserNative() { return browserNative; }
    public String description() { return description; }

    public static List<String> supportedCodes() {
        return Arrays.stream(values()).map(VideoFormat::code).toList();
    }
}
