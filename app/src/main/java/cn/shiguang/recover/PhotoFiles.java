package cn.shiguang.recover;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.BooleanSupplier;

final class PhotoFiles {
    static final String DEST = "Pictures/拾光找回/";
    static final String WX = "微信", QQ = "QQ", OTHER = "其他";

    static String source(String path) {
        String p = "/" + path.toLowerCase(Locale.ROOT).replace('\\','/').replace(':','/') + "/";
        if (p.contains("micromsg") || p.contains("com.tencent.mm/") || p.contains("wechat")
                || p.contains("/.weixin")
                || p.contains("weixin") || p.contains("微信") || p.contains("/wx_camera")
                || p.contains("/mmexport") || p.contains("/wx_")) return WX;
        if (p.contains("mobileqq") || p.contains("/qq") || p.contains("/.qq")
                || p.contains("com.tencent.mobileqq/") || p.contains("com.tencent.qqlite/")
                || p.contains("com.tencent.tim/") || p.contains("/tim/")) return QQ;
        return OTHER;
    }

    static String source(String path, String name, String owner) {
        if (owner != null) {
            String app = source(owner);
            if (!OTHER.equals(app)) return app;
        }
        if (name.startsWith(".trashed-")) {
            int end = name.indexOf('-',9);
            if (end > 9) name = name.substring(end+1);
        }
        return source(path+"/"+name);
    }

    static String album(String path) {
        String dir = "/"+path.toLowerCase(Locale.ROOT)+"/";
        if (dir.contains("/screenshot") || dir.contains("/screen_capture") ||
                dir.contains("截图") || dir.contains("截屏")) return "截图";
        if (dir.contains("/camera/") || dir.contains("/相机/")) return "相机";
        if (dir.contains("/download/") || dir.contains("/downloads/") || dir.contains("/下载/")) return "下载";
        return "其他";
    }

    static boolean outputPath(String p) {
        String path="/"+p.replace(':','/')+"/";
        return path.contains("/"+DEST)||path.contains("/"+VideoFiles.DEST);
    }

    // Inspect bytes even when the provider reports application/octet-stream or a .dat name.
    static String format(InputStream in) throws IOException {
        byte[] b = new byte[32];
        int n = 0, count;
        while (n < b.length && (count = in.read(b, n, b.length-n)) > 0) n += count;
        String h = new String(b, 0, n, StandardCharsets.ISO_8859_1);
        if (h.startsWith("\u00ff\u00d8\u00ff")) return "jpeg";
        if (h.startsWith("\u0089PNG\r\n\u001a\n")) return "png";
        if (h.startsWith("GIF87a") || h.startsWith("GIF89a")) return "gif";
        if (h.startsWith("RIFF") && h.startsWith("WEBP", 8)) return "webp";
        if (h.startsWith("BM")) return "bmp";
        if (n >= 12 && h.startsWith("ftyp",4)) {
            String brand = h.substring(8,12);
            if ("avif".equals(brand) || "avis".equals(brand)) return "avif";
            if (brand.matches("hei[cfsx]|mif1|msf1")) return "heic";
        }
        return null;
    }

    static String filename(String name, String format) {
        int dot = name.lastIndexOf('.');
        String base = (dot > 0 ? name.substring(0, dot) : name)
                .replaceAll("[^\\p{L}\\p{N}_-]", "_");
        if (base.length() > 48) base = base.substring(0,48);
        return "拾光_" + base + "." + ("jpeg".equals(format) ? "jpg" : format);
    }

    static void copy(InputStream in, OutputStream out, long expected, BooleanSupplier stop)
            throws IOException {
        byte[] buffer = new byte[65536];
        long total = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            if (stop.getAsBoolean()) throw new InterruptedIOException();
            out.write(buffer,0,n);
            total += n;
        }
        if (total == 0 || (expected > 0 && total != expected)) throw new EOFException();
    }
}
