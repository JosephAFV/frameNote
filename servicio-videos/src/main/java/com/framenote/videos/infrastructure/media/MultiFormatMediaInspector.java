package com.framenote.videos.infrastructure.media;

import com.framenote.videos.application.port.MediaContent;
import com.framenote.videos.application.port.MediaInspector;
import com.framenote.videos.domain.VideoFormat;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Inspector binario multi-formato por magic bytes (sin confiar en la extensión enviada por el navegador).
 * Detecta contenedores ISO BMFF (MP4 y QuickTime MOV), Matroska/EBML (WEBM y MKV) y RIFF (AVI).
 */
@Component
@Primary
public class MultiFormatMediaInspector implements MediaInspector {

    private static final int HEADER_PEEK_BYTES = 4096;

    @Override
    public MediaInfo inspect(MediaContent content) {
        if (content == null || content.size() < 12) {
            return invalid();
        }
        try {
            byte[] header = peekHeader(content, (int) Math.min(content.size(), HEADER_PEEK_BYTES));
            if (header.length < 12) {
                return invalid();
            }

            // 1. Contenedores EBML: WebM y Matroska (MKV) inician con 0x1A 0x45 0xDF 0xA3
            if ((header[0] & 0xFF) == 0x1A && (header[1] & 0xFF) == 0x45
                    && (header[2] & 0xFF) == 0xDF && (header[3] & 0xFF) == 0xA3) {
                String ascii = new String(header, StandardCharsets.ISO_8859_1).toLowerCase();
                VideoFormat format = ascii.contains("webm") ? VideoFormat.WEBM : VideoFormat.MKV;
                return new MediaInfo(true, null, format, null, null, null);
            }

            // 2. Contenedor RIFF AVI: "RIFF" [4 bytes tamaño] "AVI "
            if (header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'A' && header[9] == 'V' && header[10] == 'I' && header[11] == ' ') {
                Long aviDuration = parseAviDurationMs(header);
                return new MediaInfo(true, aviDuration, VideoFormat.AVI, null, null, null);
            }

            // 3. Contenedores ISO BMFF / QuickTime: caja "ftyp" en bytes 4..7
            if (header[4] == 'f' && header[5] == 't' && header[6] == 'y' && header[7] == 'p') {
                String majorBrand = new String(header, 8, 4, StandardCharsets.ISO_8859_1);
                VideoFormat format = "qt  ".equals(majorBrand) ? VideoFormat.MOV : VideoFormat.MP4;
                Long durationMs = parseIsoBmffDuration(content);
                return new MediaInfo(true, durationMs, format, null, null, null);
            }

            return invalid();
        } catch (IOException error) {
            return invalid();
        }
    }

    private static MediaInfo invalid() {
        return new MediaInfo(false, null, null, null, null, null);
    }

    private static byte[] peekHeader(MediaContent content, int length) throws IOException {
        try (InputStream in = content.open()) {
            return in.readNBytes(length);
        }
    }

    /** Extrae duración de la cabecera avih (microSecPerFrame * totalFrames) en archivos AVI si está presente. */
    private static Long parseAviDurationMs(byte[] header) {
        String text = new String(header, StandardCharsets.ISO_8859_1);
        int idx = text.indexOf("avih");
        if (idx < 0 || idx + 8 + 20 > header.length) {
            return null;
        }
        ByteBuffer buf = ByteBuffer.wrap(header, idx + 8, 20).order(ByteOrder.LITTLE_ENDIAN);
        long microSecPerFrame = Integer.toUnsignedLong(buf.getInt());
        buf.getInt(); // maxBytesPerSec
        buf.getInt(); // paddingGranularity
        buf.getInt(); // flags
        long totalFrames = Integer.toUnsignedLong(buf.getInt());
        if (microSecPerFrame <= 0 || totalFrames <= 0) {
            return null;
        }
        return Math.round((microSecPerFrame * (double) totalFrames) / 1000.0);
    }

    private static Long parseIsoBmffDuration(MediaContent content) throws IOException {
        try (DataInputStream in = new DataInputStream(content.open())) {
            long remaining = content.size();
            boolean first = true;
            while (remaining >= 8) {
                long size = Integer.toUnsignedLong(in.readInt());
                String type = fourCc(in);
                long headerSize = 8;
                if (size == 1) {
                    size = in.readLong();
                    headerSize = 16;
                } else if (size == 0) {
                    size = remaining;
                }
                if (size < headerSize || size > remaining) {
                    return null;
                }
                if (first) {
                    if (!"ftyp".equals(type)) return null;
                    first = false;
                }
                long body = size - headerSize;
                if ("moov".equals(type)) {
                    return readMvhd(in, body);
                }
                skip(in, body);
                remaining -= size;
            }
            return null;
        }
    }

    private static Long readMvhd(DataInputStream in, long length) throws IOException {
        long remaining = length;
        while (remaining >= 8) {
            long size = Integer.toUnsignedLong(in.readInt());
            String type = fourCc(in);
            long headerSize = 8;
            if (size == 1) {
                size = in.readLong();
                headerSize = 16;
            }
            if (size < headerSize || size > remaining) return null;
            if ("mvhd".equals(type)) {
                int version = in.readUnsignedByte();
                skip(in, 3);
                long timescale;
                long duration;
                if (version == 1) {
                    skip(in, 16);
                    timescale = Integer.toUnsignedLong(in.readInt());
                    duration = in.readLong();
                } else {
                    skip(in, 8);
                    timescale = Integer.toUnsignedLong(in.readInt());
                    duration = Integer.toUnsignedLong(in.readInt());
                }
                if (timescale == 0 || duration <= 0 || duration == 0xFFFFFFFFL) return null;
                return Math.round(duration * 1000.0 / timescale);
            }
            skip(in, size - headerSize);
            remaining -= size;
        }
        return null;
    }

    private static String fourCc(DataInputStream in) throws IOException {
        byte[] bytes = new byte[4];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static void skip(InputStream in, long count) throws IOException {
        long left = count;
        while (left > 0) {
            long skipped = in.skip(left);
            if (skipped <= 0) {
                if (in.read() < 0) throw new EOFException();
                skipped = 1;
            }
            left -= skipped;
        }
    }
}
