package cn.shiguang.recover;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class VideoFilesTest {
    String probe(String header) throws IOException {
        return VideoFiles.format(new ByteArrayInputStream(header.getBytes(StandardCharsets.ISO_8859_1)));
    }
    @Test public void distinguishesContainers() throws IOException {
        assertEquals("mov",probe("1234ftypqt  "));
        assertEquals("3gp",probe("1234ftyp3gp5"));
        assertEquals("mkv",probe("\u001aE\u00df\u00a3matroska"));
        assertEquals("webm",probe("\u001aE\u00df\u00a3webm"));
        assertEquals("avi",probe("RIFF1234AVI "));
        assertNull(probe("1234ftypM4A "));
        assertNull(probe("1234ftypheic"));
        assertNull(probe("1234ftypavif"));
        assertNull(probe("1234ftyp"));
        assertNull(probe("RIFF1234WEBP"));
        assertTrue(PhotoFiles.outputPath("primary:Movies/拾光找回/"));
    }
    @Test public void mp4CopyIsIdentical() throws IOException {
        byte[] data;
        try(InputStream in=getClass().getResourceAsStream("/sample.mp4")){data=in.readAllBytes();}
        assertEquals("mp4",VideoFiles.format(new ByteArrayInputStream(data)));
        ByteArrayOutputStream copy=new ByteArrayOutputStream();
        PhotoFiles.copy(new ByteArrayInputStream(data),copy,data.length,()->false);
        assertArrayEquals(data,copy.toByteArray());
    }
    @Test public void durationLabels(){
        assertEquals("视频",VideoFiles.duration(0));
        assertEquals("00:01",VideoFiles.duration(100));
        assertEquals("01:05",VideoFiles.duration(65000));
        assertEquals("1:00:02",VideoFiles.duration(3602000));
    }
}
