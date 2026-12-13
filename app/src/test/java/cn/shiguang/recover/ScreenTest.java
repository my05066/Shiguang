package cn.shiguang.recover;

import android.content.Intent;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class ScreenTest {
    private ActivityController<MainActivity> host;
    private MainActivity a;

    @Before public void open() {
        host=Robolectric.buildActivity(MainActivity.class).setup();
        a=host.get();
    }
    @After public void close() { if(host!=null)host.pause().stop().destroy(); }

    private TextView find(View v,String text){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(v instanceof TextView && ((TextView)v).getText().toString().equals(text))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                TextView match=find(g.getChildAt(i),text);
                if(match!=null)return match;
            }
        }
        return null;
    }

    @Test public void folderUsesSystemPicker() {
        assertNotNull(find(a.root,"搜索本机图片"));
        assertNull(find(a.root,"相册回收站"));
        assertNotNull(find(a.root,"微信图片"));
        assertNotNull(find(a.root,"QQ 图片"));
        assertNotNull(find(a.root,"文件夹扫描"));
        a.start(Library.FOLDER);
        Intent i=shadowOf(a).getNextStartedActivity();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE,i.getAction());
        assertTrue(i.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false));
    }

    @Test public void localEntryStartsSearchWithoutFolderPicker() throws Exception {
        shadowOf(a.getApplication()).grantPermissions(a.readPerm());
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("media",new LibraryTest.FakeMedia());
        View card=(View)find(a.root,"搜索本机图片").getParent().getParent();
        card.performClick();
        assertEquals(Library.LOCAL,a.mode);
        assertNull(shadowOf(a).getNextStartedActivity());
        a.work.submit(()->{}).get(5,java.util.concurrent.TimeUnit.SECONDS);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        if(a.pendingResults!=null){
            assertNotNull(find(a.root,"扫描完成"));
            find(a.root,"立即查看").performClick();
        }
        assertEquals(2,a.shown.size());
        assertNotNull(find(a.root,"深度扫描"));
    }

    @Test public void videoTabOpensMatchingCollectionAndPreview() throws Exception {
        find(a.root,"视频").performClick();
        assertEquals(android.Manifest.permission.READ_MEDIA_VIDEO,a.readPerm());
        assertNotNull(find(a.root,"微信视频"));
        assertNotNull(find(a.root,"QQ 视频"));
        assertNotNull(find(a.root,"文件夹视频"));
        shadowOf(a.getApplication()).grantPermissions(a.readPerm());
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("media",new LibraryTest.FakeMedia());
        ((View)find(a.root,"搜索本机视频").getParent().getParent()).performClick();
        a.work.submit(()->{}).get(5,java.util.concurrent.TimeUnit.SECONDS);
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4));
        assertEquals(2,a.shown.size());
        find(a.root,"录屏").performClick();
        assertEquals(1,a.shown.size());
        find(a.root,"1 分钟以上").performClick();
        assertEquals(65000,a.shown.get(0).duration);
        a.preview(a.shown.get(0));
        android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        View body=dialog.getWindow().getDecorView();
        find(body,"▶  播放视频").performClick();
        assertNotNull(a.activePlayer);
        assertEquals(a.shown.get(0).uri.toString(),shadowOf(a.activePlayer).getVideoURIString());
        find(body,"选择").performClick();
        assertEquals(1,a.chosen.size());
        find(body,"关闭").performClick();
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNull(a.activePlayer);
        a.onBackPressed();
        find(a.root,"图片").performClick();
        assertEquals(android.Manifest.permission.READ_MEDIA_IMAGES,a.readPerm());
        assertNotNull(find(a.root,"搜索本机图片"));
    }

    @Test public void filteringAndSelection(){
        a.mode=Library.FOLDER;
        a.report=new Library.Report();
        a.report.photos.add(new Library.Photo(Uri.parse("content://sample/1"),"a.jpg","Pictures/WeiXin/",20,0,150,150));
        a.report.photos.add(new Library.Photo(Uri.parse("content://sample/2"),"b.jpg","Pictures/QQ/",20,0,1200,800));
        a.results();
        assertFalse(a.action.isEnabled());
        assertEquals(2,a.shown.size());
        find(a.root,"微信").performClick();
        assertEquals(1,a.shown.size());
        MainActivity.Tile tile=(MainActivity.Tile)a.adapter.getView(0,null,a.grid);
        tile.target.performClick();
        assertTrue(a.action.isEnabled());
        find(a.root,"QQ").performClick();
        assertEquals(1,a.shown.size());
        assertEquals("QQ",a.shown.get(0).source);
        a.selectAll.performClick();
        assertEquals(2,a.chosen.size());
        find(a.root,"清空选择").performClick();
        assertTrue(a.chosen.isEmpty());
        find(a.root,"小图").performClick();
        assertEquals(1,a.shown.size());
        a.onBackPressed();
        assertNotNull(find(a.root,"拾光"));
    }

    @Test public void chatCardsAreIndependentAndAutoReveal() throws Exception {
        shadowOf(a.getApplication()).grantPermissions(a.readPerm());
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("media",new LibraryTest.FakeMedia());
        for(int id:new int[]{Library.WECHAT,Library.QQ}){
            ((View)find(a.root,a.titles[id]).getParent().getParent()).performClick();
            assertEquals(id,a.mode);
            a.work.submit(()->{}).get(5,java.util.concurrent.TimeUnit.SECONDS);
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4));
            assertEquals(2,a.shown.size());
            for(Library.Photo p:a.shown)assertEquals(id==Library.WECHAT?"微信":"QQ",p.source);
            assertNull(find(a.root,"微信"));
            assertNull(find(a.root,"QQ"));
            MainActivity.Tile tile=(MainActivity.Tile)a.adapter.getView(0,null,a.grid);
            tile.image.performClick();
            android.app.Dialog preview=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            View page=preview.getWindow().getDecorView();
            find(page,"下一张").performClick();
            find(page,"选择").performClick();
            assertTrue(a.chosen.contains(a.shown.get(1)));
            find(page,"关闭").performClick();
            a.onBackPressed();
        }
    }

    @Test public void backCancelsPendingScreen() throws Exception {
        a.mode=Library.LOCAL;
        a.job=new android.os.CancellationSignal();
        a.finishScan(a.job,new Library.Report(),a.progressScreen("搜索本机图片"),
                android.os.SystemClock.uptimeMillis(),false);
        a.onBackPressed();
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4));
        assertNull(a.job);
        assertNull(a.report);
        assertNotNull(find(a.root,"拾光"));
        assertNotNull(find(a.root,"开发作者：墨渊050\n仅供学习研究，严禁商用"));
    }

    @Test public void localResultsAllowDeepScanWithoutPickingFolder(){
        a.mode=Library.LOCAL;
        a.report=new Library.Report();
        a.results();
        assertNotNull(find(a.root,"没有找到可读取的照片"));
        assertNotNull(find(a.root,"深度扫描"));
        assertNull(a.action);
        find(a.root,"返回首页").performClick();
        assertEquals(0,a.mode);
    }

    @Test public void localFiltersDoNotOfferChatSources(){
        a.mode=Library.LOCAL;
        a.report=new Library.Report();
        a.report.deep=true;
        a.report.photos.add(new Library.Photo(Uri.parse("content://a/1"),"a.jpg","DCIM/Camera/",20,0,700,800));
        a.report.photos.add(new Library.Photo(Uri.parse("content://a/2"),"b.jpg","Pictures/Screenshots/",20,0,700,800));
        a.report.photos.add(new Library.Photo(Uri.parse("file:///Download/c"),"c","Download/",20,0,70,80));
        a.results();
        assertNull(find(a.root,"微信"));
        assertNull(find(a.root,"QQ"));
        for(String filter : new String[]{"截图","相机","下载","额外发现","小图"}){
            find(a.root,filter).performClick();
            assertEquals(1,a.shown.size());
        }
        find(a.root,"全部").performClick();
        assertEquals(3,a.shown.size());
        a.toggle(a.shown.get(0));
        assertTrue(a.action.getText().toString().startsWith("保存副本"));
    }
}
