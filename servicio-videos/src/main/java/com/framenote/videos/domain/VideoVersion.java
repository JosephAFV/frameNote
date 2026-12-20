package com.framenote.videos.domain;

import com.framenote.common.domain.RuleViolationException;
import java.time.Instant;

/** Versión publicada de un video con sus metadatos de formato, códec, resolución y notas de cambio. */
public class VideoVersion {
    public static final int MAX_CHANGE_NOTES = 1000;

    public String id = java.util.UUID.randomUUID().toString();
    public String videoId;
    public int version;
    public long durationMs;
    public long sizeBytes;
    public String status;
    public String storageKey;
    public Boolean storagePurged = false;
    public String changeNotes;
    public String originalFormat = "MP4";
    public String mimeType = "video/mp4";
    public String videoCodec;
    public Integer width;
    public Integer height;
    public Instant createdAt = Instant.now();

    public VideoVersion() {}

    public static String validChangeNotes(String notes) {
        if (notes == null || notes.isBlank()) return null;
        String clean = notes.strip();
        if (clean.length() > MAX_CHANGE_NOTES)
            throw new RuleViolationException("Las notas de cambio admiten hasta " + MAX_CHANGE_NOTES + " caracteres");
        return clean;
    }
}
