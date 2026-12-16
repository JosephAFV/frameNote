package com.framenote.videos.infrastructure.media;

import com.framenote.videos.application.port.MediaContent;
import com.framenote.videos.application.port.MediaInspector;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.stereotype.Component;

/**
 * Lee la estructura ISO BMFF (MP4) sin dependencias externas: comprueba la caja ftyp y obtiene la
 * duración desde moov/mvhd. Salta las cajas de datos (mdat) sin cargarlas en memoria.
 */
@Component
public class Mp4MediaInspector implements MediaInspector {
    @Override
    public MediaInfo inspect(MediaContent content) {
        try (DataInputStream in = new DataInputStream(content.open())) {
            long remaining = content.size();
            boolean first = true;
            while (remaining >= 8) {
                long size = Integer.toUnsignedLong(in.readInt());
                String type = fourCc(in);
                long header = 8;
                if (size == 1) {
                    size = in.readLong();
                    header = 16;
                } else if (size == 0) {
                    size = remaining;
                }
                if (size < header || size > remaining) return new MediaInfo(!first, null);
                if (first) {
                    if (!"ftyp".equals(type)) return new MediaInfo(false, null);
                    first = false;
                }
                long body = size - header;
                if ("moov".equals(type)) return new MediaInfo(true, readMovie(in, body));
                skip(in, body);
                remaining -= size;
            }
            return new MediaInfo(!first, null);
        } catch (IOException error) {
            return new MediaInfo(false, null);
        }
    }

    /** Busca mvhd dentro de moov y convierte duración/timescale a milisegundos. */
    private Long readMovie(DataInputStream in, long length) throws IOException {
        long remaining = length;
        while (remaining >= 8) {
            long size = Integer.toUnsignedLong(in.readInt());
            String type = fourCc(in);
            long header = 8;
            if (size == 1) {
                size = in.readLong();
                header = 16;
            }
            if (size < header || size > remaining) return null;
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
            skip(in, size - header);
            remaining -= size;
        }
        return null;
    }

    private static String fourCc(DataInputStream in) throws IOException {
        byte[] bytes = new byte[4];
        in.readFully(bytes);
        return new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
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
