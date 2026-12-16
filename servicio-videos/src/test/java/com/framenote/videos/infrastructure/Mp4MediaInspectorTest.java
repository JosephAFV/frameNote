package com.framenote.videos.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.videos.application.port.MediaContent;
import com.framenote.videos.application.port.MediaInspector.MediaInfo;
import com.framenote.videos.infrastructure.media.Mp4MediaInspector;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;

class Mp4MediaInspectorTest {
    private final Mp4MediaInspector inspector = new Mp4MediaInspector();

    @Test
    void readsDurationWhenMoovIsAfterMdat() throws IOException {
        byte[] file = mp4(true, 1000, 12_500); // 12,5 s
        MediaInfo info = inspector.inspect(content(file));
        assertTrue(info.validContainer());
        assertEquals(12_500L, info.durationMs());
    }

    @Test
    void readsDurationWithDifferentTimescale() throws IOException {
        MediaInfo info = inspector.inspect(content(mp4(false, 90_000, 90_000 * 3)));
        assertEquals(3_000L, info.durationMs());
    }

    @Test
    void rejectsFilesWithoutFtyp() {
        MediaInfo info = inspector.inspect(content("esto no es un video, solo texto".getBytes()));
        assertFalse(info.validContainer());
    }

    private static MediaContent content(byte[] bytes) {
        return new MediaContent() {
            @Override public long size() { return bytes.length; }
            @Override public InputStream open() { return new ByteArrayInputStream(bytes); }
        };
    }

    /** MP4 mínimo: ftyp, opcionalmente mdat, y moov con mvhd versión 0. */
    private static byte[] mp4(boolean mdatFirst, int timescale, int duration) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(16); out.writeBytes("ftyp"); out.writeBytes("isom"); out.writeInt(512);
        if (mdatFirst) { out.writeInt(8 + 64); out.writeBytes("mdat"); out.write(new byte[64]); }
        int mvhdSize = 8 + 4 + 4 + 4 + 4 + 4 + 80;
        out.writeInt(8 + mvhdSize); out.writeBytes("moov");
        out.writeInt(mvhdSize); out.writeBytes("mvhd");
        out.writeInt(0);            // versión 0 + flags
        out.writeInt(0); out.writeInt(0); // creación, modificación
        out.writeInt(timescale);
        out.writeInt(duration);
        out.write(new byte[80]);
        return bytes.toByteArray();
    }
}
