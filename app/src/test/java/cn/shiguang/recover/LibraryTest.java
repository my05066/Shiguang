package cn.shiguang.recover;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.DocumentsContract;
import org.junit.*;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class LibraryTest {
    private Library library;
    private final Uri tree=Uri.parse("content://sample/tree/primary%3ATencent");

    static class FakeMedia extends ContentProvider {
        Bundle options;
        int count, largeCount;
        boolean rejectOwner;
        public boolean onCreate(){return true;}
        public String getType(Uri uri){return null;}
        public Uri insert(Uri uri,ContentValues v){throw new AssertionError("unexpected insert");}
        public int delete(Uri uri,String s,String[] args){throw new AssertionError("unexpected delete");}
        public int update(Uri uri,ContentValues v,String s,String[] args){throw new AssertionError("unexpected update");}
        public Cursor query(Uri uri,String[] cols,String where,String[] args,String sort){
            return query(uri,cols,new Bundle(),null);
        }
        @Override public Cursor query(Uri uri,String[] cols,Bundle args,CancellationSignal signal) {
            options=args;
            count++;
            if(rejectOwner && cols.length==9)throw new IllegalArgumentException();
            MatrixCursor rows=new MatrixCursor(cols);
            if(uri.getAuthority().equals("sample")){
                String parent=DocumentsContract.getTreeDocumentId(uri);
                rows.addRow(new Object[]{parent,"Tencent",DocumentsContract.Document.MIME_TYPE_DIR,0,0});
                rows.addRow(new Object[]{"primary:Tencent/foo","foo","text/plain",6,0});
            }else if(uri.equals(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)){
                rows.addRow(new Object[]{10,"clip.mp4","DCIM/Camera/",4000,8,1080,1920,"external_primary",65000,null});
                rows.addRow(new Object[]{11,"abc.mp4","Movies/",4000,9,1920,1080,"external_primary",13000,"com.tencent.mm"});
                rows.addRow(new Object[]{12,"qq.mov","Movies/QQ/",4000,10,1280,720,"external_primary",3000,null});
                rows.addRow(new Object[]{13,"saved.mp4",VideoFiles.DEST,4000,11,1280,720,"external_primary",3000,null});
                rows.addRow(new Object[]{14,"Screen_Recording.mp4","Movies/",4000,10,1280,720,"abcd-4321",5000,null});
            }else if(largeCount>0){
                for(int i=0;i<largeCount;i++)
                    rows.addRow(new Object[]{i,"Photo"+i+".png","DCIM/",10,i,100,100,"external_primary",null});
            }else{
                Object[][] all={
                    {1,"old.jpg","DCIM/",11,5,700,900,"external_primary",null},
                    {2,"mmexport1.jpg","Pictures/",11,5,700,900,"external_primary",null},
                    {3,"a.jpg","Pictures/QQ/",11,6,700,900,"external_primary",null},
                    {4,"copy.jpg",PhotoFiles.DEST,11,7,700,900,"external_primary",null},
                    {5,"moved.jpg","Download/",11,4,700,900,"external_primary","com.tencent.mm"},
                    {6,"shot.jpg","Pictures/Screenshots/",11,8,700,900,"abcd-4321",null},
                    {7,"abc.jpg","Download/",11,3,700,900,"external_primary","com.tencent.mobileqq"}
                };
                for(Object[] row:all)rows.addRow(Arrays.copyOf(row,cols.length));
            }
            return rows;
        }
    }
    private FakeMedia fake;

    @Before public void setup(){
        library=new Library(RuntimeEnvironment.getApplication().getContentResolver());
        fake=new FakeMedia();
        ShadowContentResolver.registerProviderInternal("media",fake);
        ShadowContentResolver.registerProviderInternal("sample",fake);
    }
    private Library.Report scan(int mode) throws Exception {
        return library.scan(mode,tree,new CancellationSignal(),(n,m)->{});
    }
    @Test public void localSearchIncludesRegularImagesAcrossVolumes() throws Exception {
        Library.Report result=scan(Library.LOCAL);
        assertFalse(fake.options.containsKey(MediaStore.QUERY_ARG_MATCH_TRASHED));
        assertEquals(2,result.photos.size());
        assertEquals("shot.jpg",result.photos.get(0).name);
        assertEquals("content://media/abcd-4321/images/media/6",result.photos.get(0).uri.toString());
        assertEquals("old.jpg",result.photos.get(1).name);
    }
    @Test public void fallbackForProvidersWithoutOwnerMetadata() throws Exception {
        fake.rejectOwner=true;
        Library.Report result=scan(Library.LOCAL);
        assertEquals(4,result.photos.size());
        assertEquals(2,fake.count);
    }
    @Test public void scansBeyondOldLimit() throws Exception {
        fake.largeCount=20023;
        Library.Report result=scan(Library.LOCAL);
        assertEquals(20023,result.photos.size());
        assertFalse(result.limited);
        assertEquals("Photo20022.png",result.photos.get(0).name);
    }
    @Test public void chatsExcludeOtherAlbumsAndOwnExports() throws Exception {
        Library.Report wx=scan(Library.WECHAT),qq=scan(Library.QQ);
        assertEquals(2,wx.photos.size());
        assertEquals(2,qq.photos.size());
        for(Library.Photo item:wx.photos)assertEquals("微信",item.source);
        for(Library.Photo item:qq.photos)assertEquals("QQ",item.source);
    }
    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    @Test public void videoQuerySeparatesSourcesAndSkipsExports() throws Exception {
        for(int mode:new int[]{Library.LOCAL,Library.WECHAT,Library.QQ}){
            Library.Report report=library.scan(mode,null,new CancellationSignal(),(n,m)->{},Collections.emptyMap(),true);
            assertEquals(mode==Library.LOCAL?2:1,report.photos.size());
            Library.Photo item=report.photos.get(0);
            assertTrue(item.video());
            assertTrue(item.uri.getPath().contains("/video/media/"));
            assertEquals(mode==Library.LOCAL?"Screen_Recording.mp4":mode==Library.WECHAT?"abc.mp4":"qq.mov",item.name);
            assertEquals(mode==Library.LOCAL?5000:mode==Library.WECHAT?13000:3000,item.duration);
        }
    }
    @Test public void deepScanChecksVideoTrackAndHiddenFile() throws Exception {
        File hidden=tmp.newFolder(".backup");
        File sample=new File(hidden,"clip.cache");
        try(java.io.InputStream in=getClass().getResourceAsStream("/sample.mp4")){
            Files.copy(in,sample.toPath());
        }
        Files.copy(sample.toPath(),tmp.getRoot().toPath().resolve("audio.mp4"));
        Files.copy(sample.toPath(),tmp.getRoot().toPath().resolve("mmexport123.mp4"));
        // Android file URIs use a leading slash even on a Windows test host.
        String path=Uri.fromFile(sample).getPath();
        byte[] bytes=Files.readAllBytes(sample.toPath());
        ShadowContentResolver resolver=Shadows.shadowOf(RuntimeEnvironment.getApplication().getContentResolver());
        for(File f:new File[]{sample,new File(tmp.getRoot(),"audio.mp4"),new File(tmp.getRoot(),"mmexport123.mp4")})
            resolver.registerInputStream(Uri.fromFile(f),new java.io.ByteArrayInputStream(bytes));
        org.robolectric.shadows.ShadowMediaMetadataRetriever.addMetadata(path,android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO,"yes");
        org.robolectric.shadows.ShadowMediaMetadataRetriever.addMetadata(path,android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH,"96");
        org.robolectric.shadows.ShadowMediaMetadataRetriever.addMetadata(path,android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT,"64");
        org.robolectric.shadows.ShadowMediaMetadataRetriever.addMetadata(path,android.media.MediaMetadataRetriever.METADATA_KEY_DURATION,"1000");
        assertEquals(1000,VideoFiles.inspect(RuntimeEnvironment.getApplication().getContentResolver(),Uri.fromFile(sample)).duration);
        Library.Report r=library.scan(Library.LOCAL,null,new CancellationSignal(),(n,m)->{},Collections.singletonMap("external_primary",tmp.getRoot()),true);
        assertEquals(1,r.extra);
        assertEquals(3,r.photos.size());
        assertEquals("clip.cache",r.photos.get(0).name);
        assertEquals(1000,r.photos.get(0).duration);
    }
    @Test public void findsHiddenExtensionlessPhotoAndSkipsDuplicatesAndChats() throws Exception {
        byte[] tiny=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        for(String rel:new String[]{".hidden/no_suffix","DCIM/old.jpg","Download/moved.jpg",
                "Download/abc.jpg","Android/data/private/a","Pictures/WeiXin/test.png","Pictures/QQ_Images/b",
                PhotoFiles.DEST+"copy.png","Pictures/mmexport456.jpg"}){
            File f=new File(tmp.getRoot(),rel);
            Files.createDirectories(f.getParentFile().toPath());
            Files.write(f.toPath(),tiny);
        }
        Files.write(tmp.newFile("fake.jpg").toPath(),new byte[]{1,2,3,4});
        Library.Report result=library.scan(Library.LOCAL,null,new CancellationSignal(),(n,m)->{},
                Collections.singletonMap("external_primary",tmp.getRoot()));
        assertTrue(result.deep);
        assertEquals(1,result.extra);
        assertEquals(3,result.photos.size());
        assertEquals("no_suffix",result.photos.get(0).name);
        assertEquals("file",result.photos.get(0).uri.getScheme());
    }
    @Test public void folderDoesNotLoopOnRepeatedDirectoryId() throws Exception {
        Library.Report result=scan(Library.FOLDER);
        assertEquals(1,fake.count);
        assertEquals(1,result.checked);
        assertTrue(result.photos.isEmpty());
    }
}
