package com.framenote.videos.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.videos.application.port.MediaContent;
import com.framenote.videos.application.port.MediaInspector.MediaInfo;
import com.framenote.videos.domain.VideoFormat;
import com.framenote.videos.infrastructure.media.MultiFormatMediaInspector;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class MultiFormatMediaInspectorTest {

    private final MultiFormatMediaInspector inspector = new MultiFormatMediaInspector();

    @Test
    void detectsMp4AndExtractsDuration() throws IOException {
        byte[] mp4Bytes = isoBmff("isom", 1000, 15_400);
        MediaInfo info = inspector.inspect(content(mp4Bytes));
        assertTrue(info.validContainer());
        assertEquals(VideoFormat.MP4, info.format());
        assertEquals(15_400L, info.durationMs());
    }

    @Test
    void detectsQuickTimeMovAndExtractsDuration() throws IOException {
        byte[] movBytes = isoBmff("qt  ", 600, 6_000);
        MediaInfo info = inspector.inspect(content(movBytes));
        assertTrue(info.validContainer());
        assertEquals(VideoFormat.MOV, info.format());
        assertEquals(10_000L, info.durationMs());
    }

    @Test
    void detectsWebmFromEbmlHeader() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3});
        out.write(new byte[] {0x42, (byte) 0x82, (byte) 0x84});
        out.write("webm".getBytes(StandardCharsets.US_ASCII));
        out.write(new byte[32]);

        MediaInfo info = inspector.inspect(content(out.toByteArray()));
        assertTrue(info.validContainer());
        assertEquals(VideoFormat.WEBM, info.format());
    }

    @Test
    void detectsMkvFromEbmlHeader() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3});
        out.write(new byte[] {0x42, (byte) 0x82, (byte) 0x88});
        out.write("matroska".getBytes(StandardCharsets.US_ASCII));
        out.write(new byte[32]);

        MediaInfo info = inspector.inspect(content(out.toByteArray()));
        assertTrue(info.validContainer());
        assertEquals(VideoFormat.MKV, info.format());
    }

    @Test
    void detectsAviAndCalculatesDurationFromAvih() {
        ByteBuffer buf = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(56);
        buf.put("AVI ".getBytes(StandardCharsets.US_ASCII));
        buf.put("avih".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(40);
        buf.putInt(40_000); // 40ms por cuadro = 25 fps
        buf.putInt(0);
        buf.putInt(0);
        buf.putInt(0);
        buf.putInt(250);    // 250 cuadros -> 10_000 ms

        MediaInfo info = inspector.inspect(content(buf.array()));
        assertTrue(info.validContainer());
        assertEquals(VideoFormat.AVI, info.format());
        assertEquals(10_000L, info.durationMs());
    }

    @Test
    void rejectsNonVideoFiles() {
        MediaInfo info = inspector.inspect(content("archivo de texto plano falsificado como .mp4".getBytes(StandardCharsets.UTF_8)));
        assertFalse(info.validContainer());
        assertNull(info.format());
    }

    private static MediaContent content(byte[] bytes) {
        return new MediaContent() {
            @Override public long size() { return bytes.length; }
            @Override public InputStream open() { return new ByteArrayInputStream(bytes); }
        };
    }

    private static byte[] isoBmff(String majorBrand, int timescale, int duration) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(16);
        out.writeBytes("ftyp");
        out.writeBytes(majorBrand);
        out.writeInt(512);
        int mvhdSize = 8 + 4 + 4 + 4 + 4 + 4 + 80;
        out.writeInt(8 + mvhdSize);
        out.writeBytes("moov");
        out.writeInt(mvhdSize);
        out.writeBytes("mvhd");
        out.writeInt(0);
        out.writeInt(0);
        out.writeInt(0);
        out.writeInt(timescale);
        out.writeInt(duration);
        out.write(new byte[80]);
        return bytes.toByteArray();
    }
}
