package cn.shiguang.recover;

import android.content.*;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.MediaStore;
import android.provider.MediaStore.Images.Media;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

final class Library {
    static final int LOCAL = 1, WECHAT = 2, QQ = 3, FOLDER = 4;
    static final class Photo {
        final Uri uri;
        final String name, path, source;
        final long size, date, duration;
        boolean video(){return duration>=0;}
        final int width, height;
        Photo(Uri uri, String name, String path, long size, long date, int w, int h) {
            this(uri,name,path,size,date,w,h,PhotoFiles.source(path,name,null));
        }
        Photo(Uri uri, String name, String path, long size, long date, int w, int h, String source) {
            this(uri,name,path,size,date,w,h,source,-1);
        }
        Photo(Uri uri,String name,String path,long size,long date,int w,int h,String source,long duration) {
            this.duration=duration;
            this.uri = uri;
            this.name = name;
            this.path = path;
            this.source = source;
            this.size = size;
            this.date = date;
            width = w;
            height = h;
        }
        boolean small() { return !video() && width > 0 && height > 0 && Math.max(width,height) <= 512; }
    }

    private final ContentResolver cr;
    Library(ContentResolver resolver) { cr = resolver; }

    static class Report {
        final ArrayList<Photo> photos = new ArrayList<>();
        int checked, errors;
        boolean limited, deep, video;
        int extra;
        boolean mediaUnavailable;
    }
    interface Progress { void update(int checked, int found); }

    Report scan(int mode, Uri tree, CancellationSignal cancel, Progress progress) throws IOException {
        return scan(mode,tree,cancel,progress,Collections.emptyMap());
    }

    Report scan(int mode, Uri tree, CancellationSignal cancel, Progress progress,
                Map<String,File> volumes) throws IOException {
        return scan(mode,tree,cancel,progress,volumes,false);
    }
    Report scan(int mode, Uri tree, CancellationSignal cancel, Progress progress,
                Map<String,File> volumes,boolean video) throws IOException {
        Report r = new Report();
        r.video=video;
        r.deep = mode == LOCAL && !volumes.isEmpty();
        if (mode == FOLDER) folder(tree,r,cancel,progress);
        else {
            Set<String> indexed = r.deep ? new HashSet<>() : null;
            try {
                media(mode,r,cancel,progress,indexed);
            } catch (IOException | SecurityException unavailable) {
                if (!r.deep) throw unavailable;
                r.mediaUnavailable = true;
            }
            if (r.deep) {
                for (Map.Entry<String,File> v : volumes.entrySet()) {
                    cancel.throwIfCanceled();
                    walk(v.getKey(),v.getValue().toPath(),indexed,r,cancel,progress);
                }
            }
        }
        cancel.throwIfCanceled();
        r.photos.sort((a,b) -> Long.compare(b.date,a.date));
        return r;
    }

    private static String key(String volume, String path, String name) {
        String relative = path.isEmpty() || path.endsWith("/") ? path : path+"/";
        return volume+":"+relative+name;
    }

    private Cursor queryItems(CancellationSignal cancel,boolean video) {
        Uri collection=video?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:Media.EXTERNAL_CONTENT_URI;
        String[] cols = {Media._ID, Media.DISPLAY_NAME, Media.RELATIVE_PATH, Media.SIZE,
                Media.DATE_MODIFIED, Media.WIDTH, Media.HEIGHT, Media.VOLUME_NAME, Media.OWNER_PACKAGE_NAME};
        if(video){
            cols=Arrays.copyOf(cols,10);
            cols[8]=MediaStore.Video.Media.DURATION;
            cols[9]=Media.OWNER_PACKAGE_NAME;
        }
        try {
            return cr.query(collection,cols,new Bundle(),cancel);
        } catch (IllegalArgumentException | SecurityException unsupportedOwner) {
            return cr.query(collection,Arrays.copyOf(cols,cols.length-1),new Bundle(),cancel);
        }
    }

    private void media(int mode, Report r, CancellationSignal cancel, Progress progress,
                       Set<String> indexed) throws IOException {
        try (Cursor c = queryItems(cancel,r.video)) {
            if (c == null) throw new IOException();
            int owner = c.getColumnIndex(Media.OWNER_PACKAGE_NAME);
            while (c.moveToNext()) {
                cancel.throwIfCanceled();
                if (++r.checked % 100 == 0) progress.update(r.checked, r.photos.size());
                String name = Objects.toString(c.getString(1),r.video?"视频":"图片");
                String path = Objects.toString(c.getString(2),"");
                String volume = Objects.toString(c.getString(7),MediaStore.VOLUME_EXTERNAL_PRIMARY);
                // Remember excluded rows too, so the filesystem pass cannot re-add chat photos.
                if (indexed != null) indexed.add(key(volume,path,name));
                if (PhotoFiles.outputPath(path)) continue;
                String source = PhotoFiles.source(path,name,owner<0?null:c.getString(owner));
                if (mode==LOCAL && !PhotoFiles.OTHER.equals(source)) continue;
                if (mode==WECHAT && !PhotoFiles.WX.equals(source)) continue;
                if (mode==QQ && !PhotoFiles.QQ.equals(source)) continue;
                Uri base = r.video?MediaStore.Video.Media.getContentUri(volume):Media.getContentUri(volume);
                r.photos.add(new Photo(ContentUris.withAppendedId(base,c.getLong(0)),
                        name,path,c.getLong(3),c.getLong(4)*1000,c.getInt(5),c.getInt(6),source,r.video?Math.max(0,c.getLong(8)):-1));
            }
        }
    }

    private boolean addVideo(Report report,Uri uri,String name,String dir,long size,long date) throws IOException {
        try(InputStream in=open(uri)){
            if(VideoFiles.format(in)==null)return false;
        }
        VideoFiles.Info info=VideoFiles.inspect(cr,uri);
        report.photos.add(new Photo(uri,name,dir,size,date,info.width,info.height,
                PhotoFiles.source(dir,name,null),info.duration));
        return true;
    }

    // No symlink traversal. Check signatures before invoking a decoder.
    private void walk(String volume, Path root, Set<String> indexed, Report r,
                      CancellationSignal cancel, Progress progress) {
        try {
            Files.walkFileTree(root,new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attr) {
                    cancel.throwIfCanceled();
                    String rel = root.relativize(dir).toString().replace(File.separatorChar,'/');
                    if ("Android/data".equalsIgnoreCase(rel) || "Android/obb".equalsIgnoreCase(rel)
                            || PhotoFiles.outputPath(rel) || !PhotoFiles.OTHER.equals(PhotoFiles.source(rel)))
                        return FileVisitResult.SKIP_SUBTREE;
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attr) {
                    cancel.throwIfCanceled();
                    if (!attr.isRegularFile() || attr.size()==0) return FileVisitResult.CONTINUE;
                    String name = file.getFileName().toString();
                    String dir = root.relativize(file.getParent()).toString().replace(File.separatorChar,'/');
                    if (!dir.isEmpty()) dir+="/";
                    if (indexed.contains(key(volume,dir,name)) || name.startsWith(".pending-")
                            || !PhotoFiles.OTHER.equals(PhotoFiles.source(dir,name,null)))
                        return FileVisitResult.CONTINUE;
                    if (++r.checked % 100 == 0) progress.update(r.checked,r.photos.size());
                    try {
                        if(r.video){
                            if(addVideo(r,Uri.fromFile(file.toFile()),name,dir,attr.size(),
                                    attr.lastModifiedTime().toMillis()))r.extra++;
                            return FileVisitResult.CONTINUE;
                        }
                        try (InputStream input = new FileInputStream(file.toFile())) {
                            if (PhotoFiles.format(input)==null) return FileVisitResult.CONTINUE;
                        }
                        BitmapFactory.Options opt = new BitmapFactory.Options();
                        opt.inJustDecodeBounds = true;
                        BitmapFactory.decodeFile(file.toString(),opt);
                        if (opt.outWidth>0 && opt.outHeight>0) {
                            r.photos.add(new Photo(Uri.fromFile(file.toFile()),name,dir,attr.size(),
                                    attr.lastModifiedTime().toMillis(),opt.outWidth,opt.outHeight));
                            r.extra++;
                        } else r.errors++;
                    } catch (IOException | RuntimeException badFile) { r.errors++; }
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path file, IOException failure) {
                    cancel.throwIfCanceled();
                    r.errors++;
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) {
                    if (error!=null) r.errors++;
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | SecurityException inaccessible) { r.errors++; }
    }

    private void folder(Uri tree, Report r, CancellationSignal cancel, Progress progress)
            throws IOException {
        String[] cols = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};
        ArrayDeque<String[]> todo = new ArrayDeque<>();
        HashSet<String> seen = new HashSet<>();
        String root = DocumentsContract.getTreeDocumentId(tree);
        todo.add(new String[]{root,root.substring(root.indexOf(':')+1)+"/"});
        while (!todo.isEmpty()) {
            cancel.throwIfCanceled();
            String[] dir = todo.removeFirst();
            if (!seen.add(dir[0]) || PhotoFiles.outputPath(dir[1])) continue;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir[0]);
            try (Cursor c = cr.query(children,cols,null,cancel)) {
                if (c == null) throw new IOException();
                while (c.moveToNext()) {
                    cancel.throwIfCanceled();
                    String id = c.getString(0);
                    String name = Objects.toString(c.getString(1),"图片");
                    if (Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                        todo.addLast(new String[]{id,dir[1]+name+"/"});
                        continue;
                    }
                    if (!seen.add(id)) continue;
                    if (++r.checked % 10 == 0 || r.checked == 1) progress.update(r.checked,r.photos.size());
                    Uri uri = DocumentsContract.buildDocumentUriUsingTree(tree,id);
                    try {
                        if(r.video){
                            addVideo(r,uri,name,dir[1],c.getLong(3),c.getLong(4));
                            if(r.photos.size()>=20000){r.limited=true;return;}
                            continue;
                        }
                        try (InputStream in = open(uri)) {
                            if (PhotoFiles.format(in) == null) continue;
                        }
                        BitmapFactory.Options opt = new BitmapFactory.Options();
                        opt.inJustDecodeBounds = true;
                        try (InputStream header = open(uri)) { BitmapFactory.decodeStream(header,null,opt); }
                        if (opt.outWidth <= 0 || opt.outHeight <= 0) { r.errors++; continue; }
                        r.photos.add(new Photo(uri,name,dir[1],c.getLong(3),c.getLong(4),
                                opt.outWidth,opt.outHeight));
                        if (r.photos.size() >= 20000) { r.limited = true; return; }
                    } catch (IOException | RuntimeException badFile) { r.errors++; }
                }
            } catch (OperationCanceledException stopped) { throw stopped; }
            catch (IOException | RuntimeException unreadable) {
                if (dir[0].equals(root)) throw unreadable;
                r.errors++;
            }
        }
    }

    private InputStream open(Uri uri) throws IOException {
        InputStream in = cr.openInputStream(uri);
        if (in == null) throw new IOException();
        return in;
    }

    Bitmap decode(Uri uri, int maxSide) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr,uri), (d,info,src) -> {
            int side = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            if (side > maxSide) d.setTargetSampleSize(1 + (side-1)/maxSide);
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    // Keep pending files out of gallery results until the copy is complete and decodable.
    void save(Photo photo, CancellationSignal cancel) throws IOException {
        String type;
        try (InputStream in = open(photo.uri)) { type = photo.video()?VideoFiles.format(in):PhotoFiles.format(in); }
        if (type == null) throw new IOException();
        cancel.throwIfCanceled();
        ContentValues row = new ContentValues();
        row.put(Media.DISPLAY_NAME, PhotoFiles.filename(photo.name,type));
        row.put(Media.MIME_TYPE,photo.video()?VideoFiles.mime(type):"image/"+type);
        row.put(Media.RELATIVE_PATH,photo.video()?VideoFiles.DEST:PhotoFiles.DEST);
        row.put(Media.IS_PENDING,1);
        Uri collection=photo.video()?MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                :Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri outUri = cr.insert(collection,row);
        if (outUri == null) throw new IOException();
        boolean done = false;
        try {
            try (InputStream in = open(photo.uri); OutputStream out = cr.openOutputStream(outUri,"w")) {
                if (out == null) throw new IOException();
                PhotoFiles.copy(in,out,photo.size,cancel::isCanceled);
            }
            cancel.throwIfCanceled();
            if(photo.video())VideoFiles.inspect(cr,outUri);
            else decode(outUri,256).recycle();
            cancel.throwIfCanceled();
            row.clear();
            row.put(Media.IS_PENDING,0);
            if (cr.update(outUri,row,null,null) != 1) throw new IOException();
            done = true;
        } finally {
            if (!done) cr.delete(outUri,null,null);
        }
    }
}
