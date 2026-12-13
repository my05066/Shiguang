package cn.shiguang.recover;

import android.graphics.*;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="zh-rCN-w390dp-h798dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderTest {
    @Test public void renderHome() throws Exception {
        try(var host=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=host.get();
            assertNotNull(a.covers);
            a.switchMedia(true);
            render(a,"video");
            a.switchMedia(false);
            render(a,"home");
            android.view.ViewGroup page=(android.view.ViewGroup)((android.widget.ScrollView)a.root.getChildAt(0)).getChildAt(0);
            assertTrue(page.getChildAt(2).getHeight()>a.dp(185));
            assertTrue(page.getChildAt(4).getHeight()>a.dp(185));
            a.mode=Library.LOCAL;
            a.report=new Library.Report();
            a.results();
            render(a,"empty");
            for(int i=0;i<4;i++){
                android.net.Uri uri=android.net.Uri.parse("content://sample/"+i);
                int w=a.covers.getWidth()/2,h=a.covers.getHeight()/2;
                a.cache.put(uri,Bitmap.createBitmap(a.covers,(i%2)*w+3,(i/2)*h+3,w-6,h-6));
                a.report.photos.add(new Library.Photo(uri,"example"+i+".png","DCIM/Camera/",2048,0,w,h));
            }
            a.results();
            a.toggle(a.shown.get(1));
            render(a,"results");
            a.job=new android.os.CancellationSignal();
            android.widget.TextView msg=a.progressScreen(a.titles[a.mode]);
            a.report.checked=4;
            a.finishScan(a.job,a.report,msg,android.os.SystemClock.uptimeMillis(),false);
            msg.animate().cancel();msg.setAlpha(1);
            render(a,"scan");
        }
    }
    private void render(MainActivity a,String name) throws IOException {
        View v=a.root;
        int w=a.dp(390),h=a.dp(798);
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(out);
        c.drawColor(0xfff2f2f7);v.draw(c);
        File dir=new File("build/screenshots");
        dir.mkdirs();
        try(OutputStream file=new FileOutputStream(new File(dir,name+".png"))){
            assertTrue(out.compress(Bitmap.CompressFormat.PNG,100,file));
        }
        out.recycle();
    }
}
