package com.framenote.videos.application.port;

import java.time.Instant;

/** Firma enlaces temporales para reproducir un video sin exponer el token de acceso. */
public interface MediaUrlSigner {
    String signature(String versionId, Instant expiresAt);
    boolean verify(String versionId, long expiresAtEpochSeconds, String signature);
}
