package cn.shiguang.recover;

import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Size;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import static android.media.MediaMetadataRetriever.*;

final class VideoFiles {
    static final String DEST="Movies/拾光找回/";

    // Container signatures are candidates only. Check for a video stream before listing raw files.
    static String format(InputStream input) throws IOException {
        byte[] bytes=new byte[128];
        int n=0;
        while(n<bytes.length){
            int count=input.read(bytes,n,bytes.length-n);
            if(count<=0)break;
            n+=count;
        }
        String s=new String(bytes,0,n,StandardCharsets.ISO_8859_1);
        if(n>=12 && s.startsWith("ftyp",4)){
            String brand=s.substring(8,12);
            if(brand.matches("hei[cfsx]|mif1|msf1|avif|avis|M4A |M4B "))return null;
            if(brand.startsWith("3g2"))return "3g2";
            if(brand.startsWith("3g"))return "3gp";
            return brand.equals("qt  ")?"mov":"mp4";
        }
        if(s.startsWith("RIFF") && s.startsWith("AVI ",8))return "avi";
        if(s.startsWith("\u001a\u0045\u00df\u00a3"))return s.contains("webm")?"webm":"mkv";
        if(s.startsWith("moov",4)||s.startsWith("mdat",4)||s.startsWith("wide",4))return "mov";
        if(s.startsWith("\u0000\u0000\u0001\u00ba"))return "mpg";
        return null;
    }

    static String mime(String ext){
        switch(ext){
            case "mov":return "video/quicktime";
            case "mkv":return "video/x-matroska";
            case "3gp":return "video/3gpp";
            case "3g2":return "video/3gpp2";
            case "avi":return "video/x-msvideo";
            case "mpg":return "video/mpeg";
            case "webm":return "video/webm";
            default:return "video/mp4";
        }
    }
    static String duration(long millis){
        if(millis<=0)return "视频";
        long s=Math.max(1,millis/1000);
        return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60)
                :String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);
    }
    static class Info {
        final int width,height;
        final long duration;
        Info(int w,int h,long ms){width=w;height=h;duration=ms;}
    }
    private static void bind(ContentResolver cr,Uri uri,MediaMetadataRetriever m) throws IOException {
        if("file".equals(uri.getScheme())){
            m.setDataSource(uri.getPath());
            return;
        }
        try(AssetFileDescriptor fd=cr.openAssetFileDescriptor(uri,"r")){
            if(fd==null)throw new FileNotFoundException();
            if(fd.getDeclaredLength()<0)m.setDataSource(fd.getFileDescriptor());
            else m.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getDeclaredLength());
        }
    }
    private static long number(MediaMetadataRetriever m,int key){
        try{return Long.parseLong(m.extractMetadata(key));}
        catch(NumberFormatException missing){return 0;}
    }
    static Info inspect(ContentResolver cr,Uri uri) throws IOException {
        MediaMetadataRetriever m=new MediaMetadataRetriever();
        try{
            bind(cr,uri,m);
            int w=(int)number(m,METADATA_KEY_VIDEO_WIDTH),h=(int)number(m,METADATA_KEY_VIDEO_HEIGHT);
            if(w<=0||h<=0||!"yes".equals(m.extractMetadata(METADATA_KEY_HAS_VIDEO)))
                throw new IOException("No video stream");
            boolean rotate=number(m,METADATA_KEY_VIDEO_ROTATION)%180!=0;
            return new Info(rotate?h:w,rotate?w:h,Math.max(0,number(m,METADATA_KEY_DURATION)));
        }finally{m.release();}
    }
    static Bitmap poster(ContentResolver cr,Uri uri,int size) throws IOException {
        if("content".equals(uri.getScheme())){
            try{
                Bitmap result=cr.loadThumbnail(uri,new Size(size,size),null);
                if(result!=null)return result;
            }catch(IOException|RuntimeException ignored){ /* Some document providers have no thumbnails. */ }
        }
        MediaMetadataRetriever m=new MediaMetadataRetriever();
        try{
            bind(cr,uri,m);
            return m.getScaledFrameAtTime(-1,OPTION_CLOSEST_SYNC,size,size);
        }finally{m.release();}
    }
}
