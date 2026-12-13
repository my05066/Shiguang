package cn.shiguang.recover;

import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class PhotoFilesTest {
    private String detect(String bytes) throws IOException {
        return PhotoFiles.format(new ByteArrayInputStream(bytes.getBytes(StandardCharsets.ISO_8859_1)){
            @Override public int read(byte[] b,int off,int len) {
                return super.read(b,off,Math.min(2,len));
            }
        });
    }

    @Test public void recognizesPhotosByBytes() throws IOException {
        assertEquals("jpeg",detect("\u00ff\u00d8\u00ff\u00e0"));
        assertEquals("png",detect("\u0089PNG\r\n\u001a\n"));
        assertEquals("webp",detect("RIFF1234WEBP"));
        assertEquals("gif",detect("GIF89a"));
        assertEquals("bmp",detect("BM"));
        assertEquals("heic",detect("1234ftypheic"));
        assertEquals("avif",detect("1234ftypavif"));
    }
    @Test public void ignoresOtherData() throws IOException {
        assertNull(detect(""));
        assertNull(detect("RIFF1234WAVE"));
        assertNull(detect("1234ftypmp42"));
        assertNull(detect("photo.jpg"));
        assertNull(detect("\u00ff\u00d8"));
    }
    @Test public void recognizesSharedPaths() {
        assertEquals("微信",PhotoFiles.source("primary:Tencent/MicroMsg/1/image"));
        assertEquals("微信",PhotoFiles.source("Pictures/WeiXin/a.jpg"));
        assertEquals("微信",PhotoFiles.source("Pictures/mmexport/WeChat_123.jpg"));
        assertEquals("QQ",PhotoFiles.source("Android/media/com.tencent.mobileqq/p/001"));
        assertEquals("QQ",PhotoFiles.source("Pictures/QQ_Images/a.png"));
        assertEquals("其他",PhotoFiles.source("DCIM/Camera/morning.jpg"));
    }
    @Test public void skipsSavedAlbum() {
        assertTrue(PhotoFiles.outputPath("primary:Pictures/拾光找回/"));
        assertTrue(PhotoFiles.outputPath("Pictures/拾光找回"));
        assertFalse(PhotoFiles.outputPath("Pictures/拾光找回备份"));
    }
    @Test public void setsRealExtension() {
        assertEquals("拾光_旅行.jpg",PhotoFiles.filename("旅行.dat","jpeg"));
        assertEquals("拾光_123.png",PhotoFiles.filename("123","png"));
        assertFalse(PhotoFiles.filename("../test.webp","png").contains("/"));
    }
    @Test public void copiesBytesWithoutReencoding() throws IOException {
        byte[] input = new byte[220001];
        new java.util.Random(16).nextBytes(input);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PhotoFiles.copy(new ByteArrayInputStream(input),out,input.length,()->false);
        assertArrayEquals(input,out.toByteArray());
    }
    @Test public void rejectsIncompleteCopy() {
        assertThrows(EOFException.class,()-> PhotoFiles.copy(new ByteArrayInputStream(new byte[4]),
                new ByteArrayOutputStream(),6,()->false));
        assertThrows(EOFException.class,()-> PhotoFiles.copy(new ByteArrayInputStream(new byte[0]),
                new ByteArrayOutputStream(),0,()->false));
    }
    @Test public void stopsOnCancel() {
        assertThrows(InterruptedIOException.class,()-> PhotoFiles.copy(new ByteArrayInputStream(new byte[3]),
                new ByteArrayOutputStream(),3,()->true));
    }
}
