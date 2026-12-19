package com.framenote.videos.infrastructure.media;

import com.framenote.videos.application.port.MediaUrlSigner;
import com.framenote.common.CommonProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Firma HMAC-SHA256 de "versión:vencimiento" con una clave derivada del secreto interno del servicio. */
@Component
public class HmacMediaUrlSigner implements MediaUrlSigner {
    private final byte[] key;

    public HmacMediaUrlSigner(CommonProperties properties) {
        this.key = ("media:" + properties.internal().token()).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String signature(String versionId, Instant expiresAt) {
        return sign(versionId + ":" + expiresAt.getEpochSecond());
    }

    @Override
    public boolean verify(String versionId, long expiresAtEpochSeconds, String signature) {
        if (signature == null) return false;
        byte[] expected = sign(versionId + ":" + expiresAtEpochSeconds).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
    }
}
