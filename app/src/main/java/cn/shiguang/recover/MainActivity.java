package cn.shiguang.recover;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.*;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.util.*;
import java.util.concurrent.*;
import static cn.shiguang.recover.Library.*;

public class MainActivity extends Activity {
    static final int ACCENT=0xff007aff, INK=0xff111114, MUTED=0xff6c6c74,
            WHITE=Color.WHITE, SOFT=0xffe2edff, GOLD=0xffffedce;
    static final int FULL=-1, WRAP=-2, PICK=10, PERM=11, DEEP_ACCESS=12, MAX_SELECT=100;
    final String[] titles={"拾光","搜索本机图片","微信图片","QQ 图片","文件夹扫描"};
    final ExecutorService work=Executors.newSingleThreadExecutor();
    final ThreadPoolExecutor images=(ThreadPoolExecutor)Executors.newFixedThreadPool(2);
    final LruCache<Uri,Bitmap> cache=new LruCache<Uri,Bitmap>(16*1024*1024) {
        @Override protected int sizeOf(Uri k, Bitmap b) {return b.getAllocationByteCount();}
    };
    final LinkedHashSet<Photo> chosen=new LinkedHashSet<>();
    final List<Photo> shown=new ArrayList<>();
    Library library;
    LinearLayout root;
    int mode;
    Uri tree;
    Report report;
    CancellationSignal job;
    boolean videos;
    VideoView activePlayer;
    String kind(){return videos?"视频":"图片";}
    String unit(){return videos?"段":"张";}
    String scanCount(int checked,int found){
        return getString(videos?R.string.scan_videos:R.string.scan_count,checked,found);
    }
    void updateTitles(){
        titles[LOCAL]="搜索本机"+kind();
        titles[WECHAT]="微信"+kind();
        titles[QQ]="QQ "+kind();
        titles[FOLDER]=videos?"文件夹视频":"文件夹扫描";
    }
    void switchMedia(boolean video){
        if(videos==video)return;
        videos=video;home();
    }
    LinearLayout mediaSwitch(){
        LinearLayout tabs=box(true);
        tabs.setBackground(round(0xffe4e4ea,13));pad(tabs,3,3);
        for(boolean video:new boolean[]{false,true}){
            boolean selected=video==videos;
            TextView t=label(video?"视频":"图片",15,selected?INK:MUTED,selected);
            t.setSelected(selected);t.setGravity(Gravity.CENTER);
            if(selected){t.setBackground(round(WHITE,10));t.setElevation(dp(1));}
            click(t,()->switchMedia(video));add(tabs,t,dp(61),dp(36),0);
        }
        return tabs;
    }
    boolean saving;
    TextView action, selectAll;
    PhotoGrid adapter;
    GridView grid;
    String filter="全部";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        library=new Library(getContentResolver());
        root=box(false);
        if(Build.VERSION.SDK_INT>=35) {
            root.setOnApplyWindowInsetsListener((v,i)->{
                Insets bars=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return i;
            });
        }
        setContentView(root);
        videos=state!=null&&state.getBoolean("videos");
        home();
        if(state!=null)mode=state.getInt("requestMode",0);
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putBoolean("videos",videos);
        if(report==null && job==null)out.putInt("requestMode",mode);
    }

    int dp(int n) {return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout box(boolean row) {
        LinearLayout b=new LinearLayout(this);
        b.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(row) b.setGravity(Gravity.CENTER_VERTICAL);
        return b;
    }
    void add(LinearLayout parent,View v,int w,int h,float weight) {
        parent.addView(v,new LinearLayout.LayoutParams(w,h,weight));
    }
    void gap(LinearLayout b,int n) {add(b,new Space(this),dp(n),dp(n),0);}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    GradientDrawable round(int color,int radius) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);g.setCornerRadius(dp(radius));return g;
    }
    TextView label(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(1),1.05f);
        return t;
    }
    TextView button(String text,boolean primary,Runnable run) {
        TextView t=label(text,15,primary?WHITE:ACCENT,true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(primary?ACCENT:SOFT,15));
        pad(t,14,10); t.setMinHeight(dp(46));
        click(t,run);
        return t;
    }
    void click(View view,Runnable run) {
        view.setOnClickListener(v->run.run());
        view.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x18007aff),
                null,round(WHITE,16)));
    }
    void notice(String title,String message){
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setPositiveButton("知道了",null).show();
    }
    void toast(String message){ Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }
    void showHelp() {
        notice("关于拾光  "+BuildConfig.VERSION_NAME,
                "开发作者：墨渊050\n© 2026 墨渊050 版权所有\n仅供学习研究，严禁商用。未经作者书面许可，请勿出售、收费分发或集成到商业产品。\n\n"
                +"图片与视频\n在首页切换查找类型，选择本机、微信、QQ 或文件夹。Android 11 及以上可在结果页开启深度扫描。\n\n"
                +"微信与 QQ\n各自查找可访问的图片或视频。来源根据应用信息、路径和文件名推测，移动或改名后可能无法准确分类。\n\n"
                +"文件夹扫描\n查找所选目录和子目录中的图片或视频副本。应用无法读取私有目录、解密聊天缓存或还原已彻底删除且没有副本的文件。");
    }
    void privacy(){
        notice("隐私保护","所有查找和预览都在本机完成。拾光没有联网权限，不上传文件，不收集账号信息。\n\n普通扫描根据所选类型申请图片或视频读取权限。文件夹扫描只读取所选目录。深度扫描需要额外的所有文件访问权限，用于读取共享存储中的目录、文件头和媒体信息。可随时在系统设置中撤销。\n\n只在你确认后保存副本，原文件保持不变。新副本会出现在系统相册，可能随手机的云相册设置同步。");
    }
    Bitmap covers;
    static final int[] COLORS={0,0xff1685ff,0xff15b64b,WHITE,0xffffa519};

    void home() {
        updateTitles();
        mode=0; report=null; tree=null; chosen.clear(); shown.clear();
        adapter=null;grid=null;action=null;cache.evictAll();images.getQueue().clear();
        root.removeAllViews();
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page=box(false);pad(page,15,14);
        scroll.addView(page);root.addView(scroll);
        LinearLayout bar=box(true);
        TextView brand=label("拾光",34,INK,true);
        pad(brand,3,0);add(bar,brand,0,WRAP,1);
        bar.addView(mediaSwitch());gap(bar,7);
        FrameLayout help=new FrameLayout(this);
        help.addView(new Art(this,Art.INFO,ACCENT),new FrameLayout.LayoutParams(dp(29),dp(29),Gravity.CENTER));
        help.setContentDescription("帮助与版权信息");
        click(help,this::showHelp);add(bar,help,dp(44),dp(44),0);
        page.addView(bar);gap(page,15);
        if(covers==null) covers=BitmapFactory.decodeResource(getResources(),R.drawable.covers);
        LinearLayout first=box(true),second=box(true);
        entry(first,LOCAL,videos?"相机、录屏与下载":"相机、截图与下载");gap(first,10);
        entry(first,WECHAT,"查找微信保存的"+kind());
        entry(second,QQ,"查找 QQ 保存的"+kind());gap(second,10);
        entry(second,FOLDER,"自选目录查找"+kind());
        page.addView(first);gap(page,12);page.addView(second);gap(page,16);
        LinearLayout privacy=box(true);pad(privacy,12,12);
        privacy.setBackground(round(WHITE,17));privacy.setMinimumHeight(dp(54));
        add(privacy,new Art(this,Art.SHIELD,ACCENT),dp(26),dp(26),0);gap(privacy,8);
        privacy.addView(label("隐私保护",16,INK,true));gap(privacy,5);
        TextView tip=label("仅在本机处理，不上传文件",13,MUTED,false);
        tip.setGravity(Gravity.END);add(privacy,tip,0,WRAP,1);
        click(privacy,this::privacy);page.addView(privacy);
        add(page,new Space(this),FULL,dp(16),1);
        TextView credit=label("开发作者：墨渊050\n仅供学习研究，严禁商用",13,MUTED,false);
        credit.setLineSpacing(dp(5),1);credit.setGravity(Gravity.CENTER);pad(credit,0,6);
        click(credit,this::showHelp);
        page.addView(credit);
    }

    // Each quadrant of the bundled photo sheet is drawn directly into its own cover view.
    final class Cover extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final int id;
        final Rect area=new Rect(),dst=new Rect();
        final Path mask=new Path();
        Cover(int id){super(MainActivity.this);this.id=id;}
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);
            float rad=dp(18);
            mask.reset();mask.addRoundRect(0,0,w,h+rad,rad,rad,Path.Direction.CW);
        }
        @Override protected void onMeasure(int w,int h){
            int width=MeasureSpec.getSize(w);
            int max=dp(Math.max(134,Math.min(276,(getResources().getConfiguration().screenHeightDp-354)/2)));
            setMeasuredDimension(width,Math.min((int)(width*1.12f),max));
        }
        @Override protected void onDraw(Canvas c){
            if(covers==null)return;
            int w=covers.getWidth()/2,h=covers.getHeight()/2;
            int x=((id-1)%2)*w+w/2, y=((id-1)/2)*h+h/2;
            float scale=Math.max(getWidth()/(float)(w-6),getHeight()/(float)(h-6));
            if(scale<=0)return;
            int dx=(int)(getWidth()/(2*scale)),dy=(int)(getHeight()/(2*scale));
            area.set(x-dx,y-dy,x+dx,y+dy);
            dst.set(0,0,getWidth(),getHeight());
            c.save();c.clipPath(mask);
            c.drawBitmap(covers,area,dst,paint);
            c.restore();
        }
    }
    void entry(LinearLayout row,int id,String sub){
        LinearLayout card=box(false);card.setBackground(round(WHITE,18));
        card.setClipToOutline(true);card.setElevation(dp(1));
        FrameLayout image=new FrameLayout(this);
        image.addView(new Cover(id),new FrameLayout.LayoutParams(FULL,WRAP));
        FrameLayout badge=new FrameLayout(this);
        GradientDrawable bg=round(COLORS[id],12);bg.setStroke(dp(2),WHITE);badge.setBackground(bg);
        badge.addView(new Art(this,id,WHITE),new FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER));
        FrameLayout.LayoutParams badgeParams=new FrameLayout.LayoutParams(dp(41),dp(41),Gravity.START|Gravity.BOTTOM);
        badgeParams.setMargins(dp(11),0,0,dp(11));image.addView(badge,badgeParams);
        card.addView(image);
        LinearLayout title=box(true);title.setPadding(dp(12),dp(7),dp(7),0);
        int size=getResources().getConfiguration().screenWidthDp<360?15:17;
        add(title,label(titles[id],size,INK,true),0,WRAP,1);
        add(title,new Art(this,Art.NEXT,0xffa5a5ab),dp(18),dp(18),0);
        card.addView(title);
        TextView subtitle=label(sub,12,MUTED,false);
        subtitle.setPadding(dp(12),dp(2),dp(5),dp(10));card.addView(subtitle);
        click(card,()->start(id));add(row,card,0,WRAP,1);
    }

    String readPerm() {
        return Build.VERSION.SDK_INT>=33 ? (videos?Manifest.permission.READ_MEDIA_VIDEO:Manifest.permission.READ_MEDIA_IMAGES) :
                Manifest.permission.READ_EXTERNAL_STORAGE;
    }
    boolean allowed(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    boolean partial(){return Build.VERSION.SDK_INT>=34 && !allowed(readPerm())
            && allowed(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);}
    void askRead(){
        String[] perms=Build.VERSION.SDK_INT>=34 ?
                new String[]{readPerm(),Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}:
                new String[]{readPerm()};
        requestPermissions(perms,PERM);
    }
    void start(int id){
        mode=id;
        if(id==FOLDER) {
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),PICK); }
            catch(ActivityNotFoundException e){notice("无法选择目录","请启用系统文件管理器。");}
        } else if(allowed(readPerm()) || partial()) scan();
        else new AlertDialog.Builder(this).setTitle("允许查找"+kind())
                .setMessage("请允许读取想查找的"+kind()+"。部分授权时只能查看所选内容。")
                .setPositiveButton("继续",(d,i)->askRead()).setNegativeButton("取消",null).show();
    }
    @Override public void onRequestPermissionsResult(int request,String[] perms,int[] results){
        super.onRequestPermissionsResult(request,perms,results);
        if(request!=PERM || mode==0)return;
        if(allowed(readPerm())||partial())scan();
        else new AlertDialog.Builder(this).setTitle("没有"+kind()+"读取权限")
                .setMessage("可以在应用设置中允许读取"+kind()+"，或选择文件夹单独扫描。")
                .setPositiveButton("应用设置",(d,i)->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))))
                .setNegativeButton("返回首页",(d,i)->home()).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==PICK && result==RESULT_OK && data!=null && data.getData()!=null){
            mode=FOLDER;tree=data.getData();scan();
        } else if(request==DEEP_ACCESS){
            if(hasDeepAccess()){
                mode=LOCAL;
                scan(true);
            } else toast("未开启深度扫描，仍可使用普通搜索");
        }
    }
    boolean hasDeepAccess(){
        return Build.VERSION.SDK_INT>=30 && Environment.isExternalStorageManager();
    }
    void offerDeepScan(){
        if(Build.VERSION.SDK_INT<30)return;
        if(hasDeepAccess()){scan(true);return;}
        new AlertDialog.Builder(this).setTitle("查找相册未收录的"+kind())
                .setMessage("深度扫描需要系统的「所有文件访问权限」。该权限可读写共享存储中的文件。扫描只会读取文件目录和文件内容来辨认媒体文件，不会修改源文件或上传。可在系统设置中随时关闭。")
                .setNegativeButton("暂不开启",null)
                .setPositiveButton("去设置",(d,i)->{
                    try {
                        startActivityForResult(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:"+getPackageName())),DEEP_ACCESS);
                    } catch(ActivityNotFoundException|SecurityException unavailable) {
                        try {
                            startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),DEEP_ACCESS);
                        } catch(ActivityNotFoundException|SecurityException e) {
                            notice("无法打开设置","请在系统设置的「所有文件访问权限」中找到拾光。");
                        }
                    }
                }).show();
    }
    Map<String,File> volumes(){
        Map<String,File> roots=new LinkedHashMap<>();
        if(Build.VERSION.SDK_INT>=30 && hasDeepAccess()){
            for(StorageVolume v:getSystemService(StorageManager.class).getStorageVolumes()){
                File dir=v.getDirectory();
                if(dir==null || !(Environment.MEDIA_MOUNTED.equals(v.getState()) ||
                        Environment.MEDIA_MOUNTED_READ_ONLY.equals(v.getState())))continue;
                String volume=v.getMediaStoreVolumeName();
                roots.put(volume!=null?volume:dir.getAbsolutePath(),dir);
            }
        }
        return roots;
    }

    LinearLayout heading(String title,Runnable back){
        root.removeAllViews();
        LinearLayout bar=box(true);pad(bar,10,8);
        FrameLayout button=new FrameLayout(this);button.setContentDescription("返回");
        button.addView(new Art(this,Art.BACK,ACCENT),new FrameLayout.LayoutParams(dp(25),dp(25),Gravity.CENTER));
        add(bar,button,dp(44),dp(44),0);click(button,back);
        add(bar,label(title,19,INK,true),0,WRAP,1);root.addView(bar);return bar;
    }
    final Handler ui=new Handler(Looper.getMainLooper());
    TextView progressTitle,progressButton;
    FrameLayout progressIcon;
    Runnable pendingResults;

    TextView progressScreen(String title){
        heading(title,this::stop);
        LinearLayout center=box(false);
        center.setGravity(Gravity.CENTER);pad(center,20,12);
        progressIcon=new FrameLayout(this);
        progressIcon.setBackground(round(SOFT,38));
        progressIcon.addView(new ProgressBar(this),new FrameLayout.LayoutParams(dp(52),dp(52),Gravity.CENTER));
        add(center,progressIcon,dp(110),dp(110),0);gap(center,24);
        progressTitle=label(title,23,INK,true);
        progressTitle.setGravity(Gravity.CENTER);center.addView(progressTitle);
        gap(center,10);
        TextView count=label(saving?"正在创建副本…":"正在读取"+kind()+"信息…",15,MUTED,false);
        count.setGravity(Gravity.CENTER);center.addView(count);
        gap(center,32);
        progressButton=button(saving?"停止保存":"取消扫描",false,this::stop);
        center.addView(progressButton);
        add(root,center,FULL,0,1);
        return count;
    }
    void dismissTransition(){
        if(pendingResults!=null)ui.removeCallbacks(pendingResults);
        pendingResults=null;
    }
    void stop(){
        if(job==null)return;
        dismissTransition();job.cancel();
        if(saving)toast("正在停止，已保存的副本将保留");
        else {job=null;home();}
    }
    void finishScan(CancellationSignal current,Report r,TextView msg,long start,boolean deep){
        if(job!=current)return;
        long delay=Math.max(0,3000-(SystemClock.uptimeMillis()-start));
        if(!android.animation.ValueAnimator.areAnimatorsEnabled())delay=0;
        Runnable reveal=()->{
            if(job!=current || isDestroyed())return;
            dismissTransition();job=null;report=r;results();
            if(deep&&!r.deep)notice("未能深度扫描","未找到可访问的共享存储，当前显示普通搜索结果。");
        };
        if(delay<350){reveal.run();return;}
        progressIcon.removeAllViews();
        Art tick=new Art(this,Art.DONE,ACCENT);
        progressIcon.addView(tick,new FrameLayout.LayoutParams(dp(62),dp(62),Gravity.CENTER));
        tick.setScaleX(.6f);tick.setScaleY(.6f);
        tick.animate().scaleX(1f).scaleY(1f).setDuration(400)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.5f)).start();
        progressTitle.setText("扫描完成");
        msg.setText(scanCount(r.checked,r.photos.size()));
        msg.setAlpha(0);msg.animate().alpha(1).setDuration(450).start();
        progressButton.setText("立即查看");click(progressButton,reveal);
        pendingResults=reveal;ui.postDelayed(reveal,delay);
    }
    void scan(){scan(false);}
    void scan(boolean deep){
        if(job!=null)job.cancel();
        chosen.clear();shown.clear();report=null;filter="全部";cache.evictAll();
        images.getQueue().clear();
        CancellationSignal current=job=new CancellationSignal();
        int target=mode;
        boolean videoSearch=videos;
        Uri folder=tree;
        long start=SystemClock.uptimeMillis();
        TextView msg=progressScreen(deep?"深度扫描":titles[mode]);
        progressTitle.setText("正在查找");
        work.execute(()->{
            try{
                Map<String,File> roots=deep?volumes():Collections.emptyMap();
                Report r=library.scan(target,folder,current,(checked,found)->runOnUiThread(()->{
                    if(job==current)msg.setText(scanCount(checked,found));
                }),roots,videoSearch);
                runOnUiThread(()->finishScan(current,r,msg,start,deep));
            }catch(IOException|RuntimeException e){
                runOnUiThread(()->{
                    if(job!=current)return;
                    job=null;home();
                    notice("无法完成扫描",target==FOLDER?
                            "无法读取这个位置，请检查授权或选择另一个本地文件夹。":
                            "请在应用设置中允许读取"+kind()+"，然后重新搜索。");
                });
            }
        });
    }
    String emptyMessage(){
        if(mode==LOCAL)return partial()&&!report.deep?"当前仅能查看部分文件。请点上方授权提示，允许读取更多文件后重试。":
                "已跳过识别出的微信、QQ 文件和拾光保存的副本。请检查读取权限，或尝试扫描备份目录。";
        if(mode==WECHAT || mode==QQ)return "没有匹配的"+titles[mode]+"。请检查读取权限，或在文件夹扫描中选择实际保存目录。";
        return "请换一个本地目录再试。加密文件、应用私有目录和已保存到拾光找回的文件会被跳过。";
    }
    void results(){
        adapter=null;grid=null;
        LinearLayout bar=heading(titles[mode],this::home);
        TextView refresh=button("重扫",false,()->{
            if(report!=null)scan(report.deep && hasDeepAccess());
        });bar.addView(refresh);
        boolean empty=report.photos.isEmpty();
        String note=mode==LOCAL?"找到 "+report.photos.size()+" "+unit()+" · 已排除可识别的微信和 QQ "+kind():
                "以下为现存"+kind()+"，无法判断原文件是否已删除";
        if(mode==LOCAL && Build.VERSION.SDK_INT>=30 && !report.deep){
            LinearLayout expand=box(true);pad(expand,16,6);
            add(expand,label("查找相册没收录的"+kind()+"\n包括隐藏目录和无扩展名文件",13,MUTED,false),0,WRAP,1);
            expand.addView(button("深度扫描",false,this::offerDeepScan));
            root.addView(expand);
        }
        if(report.deep)note+="\n深度扫描额外发现 "+report.extra+" "+unit();
        if(report.mediaUnavailable)note+="\n系统图库不可用，仅显示共享目录扫描结果";
        if(mode!=FOLDER && !report.deep && partial()){
            TextView limited=label("仅获部分授权  ·  点此重新选择"+kind(),14,0xff895214,true);
            pad(limited,18,8);limited.setBackgroundColor(GOLD);click(limited,this::askRead);
            root.addView(limited);
        }
        if(report.errors>0)note+="\n有 "+report.errors+" 项无法读取";
        if(report.limited)note+="\n已达 2 万项上限，请改选更小的目录";
        TextView subtitle=label(note,13,MUTED,false);pad(subtitle,18,6);
        root.addView(subtitle);
        if(empty){
            ScrollView scroll=new ScrollView(this);
            LinearLayout state=box(false);state.setGravity(Gravity.CENTER);pad(state,28,36);
            add(state,new Art(this,LOCAL,ACCENT),dp(70),dp(70),0);
            gap(state,15);TextView emptyTitle=label(videos?"没有找到可读取的视频":"没有找到可读取的照片",18,INK,true);
            emptyTitle.setGravity(Gravity.CENTER);state.addView(emptyTitle);
            gap(state,10);TextView hint=label(emptyMessage(),14,MUTED,false);
            hint.setGravity(Gravity.CENTER);state.addView(hint);gap(state,20);
            state.addView(button(mode==FOLDER?"换个文件夹":"选择文件夹扫描",true,()->{
                home();start(FOLDER);
            }));
            gap(state,10);state.addView(button("返回首页",false,this::home));
            scroll.addView(state);root.addView(scroll);return;
        }
        {
            LinearLayout filters=box(true);pad(filters,14,9);
            HorizontalScrollView strip=new HorizontalScrollView(this);
            strip.setHorizontalScrollBarEnabled(false);
            String[] options=mode==LOCAL ?
                    (report.deep ? new String[]{"全部","额外发现","相机","截图","下载","其他","小图","非小图"}
                        : new String[]{"全部","相机","截图","下载","其他","小图","非小图"})
                    : mode==FOLDER ? new String[]{"全部","微信","QQ","小图","非小图"}
                    : new String[]{"全部","小图","非小图"};
            if(videos)options=videoFilters();
            for(String f:options){
                TextView chip=label(f,14,MUTED,true);pad(chip,13,8);
                filters.addView(chip);gap(filters,6);
                click(chip,()->{filter=f;applyFilter(filters);});
            }
            strip.addView(filters);root.addView(strip);
            applyFilter(filters);
        }
        LinearLayout controls=box(true);pad(controls,16,5);
        selectAll=label("",14,ACCENT,true);pad(selectAll,4,10);
        click(selectAll,()->{
            if(chosen.containsAll(shown))chosen.removeAll(shown);
            else for(Photo p:shown){
                if(chosen.size()>=MAX_SELECT){toast("每批最多选择 100 "+unit());break;}
                chosen.add(p);
            }
            update();
        });
        add(controls,label("点按预览，点右上角勾选",13,MUTED,false),0,WRAP,1);
        controls.addView(selectAll);root.addView(controls);
        grid=new GridView(this);grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(103));grid.setHorizontalSpacing(dp(4));grid.setVerticalSpacing(dp(4));
        pad(grid,12,0);grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        adapter=new PhotoGrid();grid.setAdapter(adapter);
        add(root,grid,FULL,0,1);
        TextView none=label("没有符合筛选条件的"+kind(),15,MUTED,false);
        none.setGravity(Gravity.CENTER);add(root,none,FULL,0,1);grid.setEmptyView(none);
        LinearLayout footer=box(true);pad(footer,16,12);
        TextView reset=button("清空选择",false,()->{chosen.clear();update();});
        footer.addView(reset);gap(footer,10);
        action=button("",true,this::confirm);add(footer,action,0,WRAP,1);
        root.addView(footer);update();
    }
    String[] videoFilters(){
        List<String> list=new ArrayList<>();list.add("全部");
        if(report.deep)list.add("额外发现");
        if(mode==LOCAL)Collections.addAll(list,"相机","录屏","下载","其他");
        if(mode==FOLDER)Collections.addAll(list,"微信","QQ");
        Collections.addAll(list,"1 分钟内","1 分钟以上");
        return list.toArray(new String[0]);
    }
    String category(Photo p){
        if(mode!=LOCAL)return p.source;
        if(p.video()){
            String path=(p.path+"/"+p.name).toLowerCase(Locale.ROOT).replace("_","").replace(" ","").replace("-","");
            if(path.contains("screenrecord")||path.contains("录屏")||path.contains("屏幕录制")
                    ||PhotoFiles.album(p.path).equals("截图"))return "录屏";
        }
        return PhotoFiles.album(p.path);
    }
    void applyFilter(LinearLayout filters){
        for(int i=0;i<filters.getChildCount();i+=2){
            TextView chip=(TextView)filters.getChildAt(i);
            boolean active=filter.contentEquals(chip.getText());
            chip.setBackground(round(active?ACCENT:WHITE,16));
            chip.setTextColor(active?WHITE:MUTED);
        }
        shown.clear();
        for(Photo p:report.photos){
            if(filter.equals("全部") || filter.equals(category(p)) ||
                    (filter.equals("1 分钟内") && p.duration>0 && p.duration<=60000) ||
                    (filter.equals("1 分钟以上") && p.duration>60000) ||
                    (filter.equals("额外发现") && "file".equals(p.uri.getScheme())) ||
                    (filter.equals("小图") && p.small()) ||
                    (filter.equals("非小图") && !p.small() && p.width>0 && p.height>0))shown.add(p);
        }
        if(adapter!=null){grid.setSelection(0);update();}
    }
    void update(){
        int n=chosen.size();
        action.setText(getString(R.string.copy_count,n));
        action.setEnabled(n>0);action.setAlpha(n==0?.48f:1);
        selectAll.setText(getString(!shown.isEmpty()&&chosen.containsAll(shown)?
                R.string.clear_count:R.string.select_count,shown.size()));
        adapter.notifyDataSetChanged();
    }
    void toggle(Photo p){
        if(!chosen.remove(p)){
            if(chosen.size()>=MAX_SELECT){toast("每批最多选择 100 "+unit());return;}
            chosen.add(p);
        }
        update();
    }
    final class Tile extends FrameLayout {
        final ImageView image=new ImageView(MainActivity.this);
        final TextView badge=label("",11,WHITE,false);
        final Art mark=new Art(MainActivity.this,Art.CHECK,WHITE);
        final FrameLayout target=new FrameLayout(MainActivity.this);
        Photo photo;
        Tile(){
            super(MainActivity.this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            setBackground(round(0xffe5e5ea,9));setClipToOutline(true);
            addView(image,new LayoutParams(FULL,FULL));
            badge.setBackground(round(0xaa101014,5));pad(badge,5,2);
            LayoutParams corner=new LayoutParams(WRAP,WRAP,Gravity.BOTTOM|Gravity.START);
            corner.setMargins(dp(5),0,0,dp(5));addView(badge,corner);
            target.addView(mark,new LayoutParams(dp(24),dp(24),Gravity.CENTER));
            addView(target,new LayoutParams(dp(44),dp(44),Gravity.TOP|Gravity.END));
            target.setOnClickListener(v->toggle(photo));
            image.setOnClickListener(v->preview(photo));
        }
        @Override protected void onMeasure(int w,int h){super.onMeasure(w,w);}
        void bind(Photo p){
            photo=p;
            image.setContentDescription("预览 "+p.name);
            boolean yes=chosen.contains(p);
            target.setContentDescription(yes?"取消选择":"选择"+kind());
            GradientDrawable border=round(yes?ACCENT:0x40000000,16);
            border.setStroke(dp(2),WHITE);mark.setBackground(border);
            mark.setChecked(yes);
            badge.setText(p.video()?"▶ "+VideoFiles.duration(p.duration):p.small()?"小图":p.source);
            badge.setVisibility(p.video()||p.small()||(mode==FOLDER && !p.source.equals(PhotoFiles.OTHER))?VISIBLE:GONE);
            load(p,image,false);
        }
    }
    final class PhotoGrid extends BaseAdapter {
        public int getCount(){return shown.size();}
        public Photo getItem(int i){return shown.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View old,ViewGroup parent){
            Tile tile=old==null?new Tile():(Tile)old;
            tile.bind(getItem(i));return tile;
        }
    }
    void load(Photo p,ImageView view,boolean large){
        view.setTag(p);
        Bitmap hit=large?null:cache.get(p.uri);
        view.setImageBitmap(hit);
        if(hit!=null)return;
        images.execute(()->{
            if(view.getTag()!=p || Thread.currentThread().isInterrupted())return;
            Bitmap b=null;
            try { b=p.video()?VideoFiles.poster(getContentResolver(),p.uri,large?960:340):library.decode(p.uri,large?1600:340); }
            catch(IOException | RuntimeException unavailable){ /* Show fallback icon below. */ }
            Bitmap result=b;
            if(result!=null&&!large)cache.put(p.uri,result);
            runOnUiThread(()->{
                if(isDestroyed()||view.getTag()!=p)return;
                if(result==null)view.setImageResource(android.R.drawable.ic_menu_report_image);
                else view.setImageBitmap(result);
            });
        });
    }

    String details(Photo p){
        String dims=p.width>0&&p.height>0?p.width+" × "+p.height:"尺寸未知";
        return dims+"  ·  "+(p.size>0?Formatter.formatShortFileSize(this,p.size):"大小未知")
                +(p.video()?"  ·  "+VideoFiles.duration(p.duration):p.small()?"  ·  小图":"")+"\n"+p.path+p.name;
    }
    final class SwipeImage extends ImageView {
        GestureDetector detector;
        SwipeImage(){super(MainActivity.this);}
        @Override public boolean onTouchEvent(MotionEvent event){
            return (detector!=null && detector.onTouchEvent(event)) || super.onTouchEvent(event);
        }
        @Override public boolean performClick(){return super.performClick();}
    }
    void preview(Photo p){
        int start=shown.indexOf(p);
        if(start<0)return;
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout body=box(false);body.setBackgroundColor(0xff09090b);
        if(Build.VERSION.SDK_INT>=35)body.setOnApplyWindowInsetsListener((v,insets)->{
            Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });
        LinearLayout bar=box(true);pad(bar,12,8);
        TextView back=label("关闭",16,WHITE,true);pad(back,10,12);
        click(back,dialog::dismiss);bar.addView(back);
        TextView index=label("",15,WHITE,true);index.setGravity(Gravity.CENTER);
        add(bar,index,0,WRAP,1);
        TextView choose=label("",16,0xff69b4ff,true);pad(choose,10,12);bar.addView(choose);
        body.addView(bar);
        SwipeImage image=new SwipeImage();image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(p.video()?"播放视频":"显示或隐藏照片信息");
        FrameLayout stage=new FrameLayout(this);
        stage.addView(image,new FrameLayout.LayoutParams(FULL,FULL));
        TextView play=button("▶  播放视频",true,image::performClick);
        play.setVisibility(p.video()?View.VISIBLE:View.GONE);
        stage.addView(play,new FrameLayout.LayoutParams(WRAP,WRAP,Gravity.CENTER));
        add(body,stage,FULL,0,1);
        TextView desc=label("",14,0xffdedee5,false);pad(desc,16,12);
        desc.setMaxLines(4);desc.setEllipsize(TextUtils.TruncateAt.END);desc.setGravity(Gravity.CENTER);
        body.addView(desc);
        LinearLayout arrows=box(true);pad(arrows,18,14);
        TextView prev=label(p.video()?"上一个":"上一张",15,WHITE,false), next=label(p.video()?"下一个":"下一张",15,WHITE,false);
        pad(prev,10,12);pad(next,10,12);arrows.addView(prev);
        add(arrows,new Space(this),0,0,1);arrows.addView(next);body.addView(arrows);
        class Pager extends GestureDetector.SimpleOnGestureListener {
            int pos;
            void mark(){choose.setText(chosen.contains(shown.get(pos))?"已选中":"选择");}
            void show(int i){
                if(i<0||i>=shown.size())return;
                stopPlayback();
                image.setVisibility(View.VISIBLE);
                play.setVisibility(p.video()?View.VISIBLE:View.GONE);
                pos=i;
                Photo item=shown.get(i);
                index.setText(getString(R.string.preview_position,i+1,shown.size()));
                prev.setAlpha(i==0?.3f:1);next.setAlpha(i==shown.size()-1?.3f:1);
                prev.setEnabled(i>0);next.setEnabled(i<shown.size()-1);
                mark();desc.setText(details(item));load(item,image,true);
            }
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onSingleTapUp(MotionEvent e){return image.performClick();}
            @Override public boolean onFling(MotionEvent a,MotionEvent b,float vx,float vy){
                if(a==null||Math.abs(a.getX()-b.getX())<dp(40)||Math.abs(vx)<Math.abs(vy))return false;
                show(pos+(vx<0?1:-1));return true;
            }
        }
        Pager pager=new Pager();
        click(play,()->{
            Photo item=shown.get(pager.pos);
            if(!item.video()||activePlayer!=null)return;
            VideoView player=new VideoView(this);
            activePlayer=player;
            stage.addView(player,new FrameLayout.LayoutParams(FULL,FULL,Gravity.CENTER));
            image.setVisibility(View.GONE);play.setVisibility(View.GONE);
            MediaController controller=new MediaController(this);
            player.setMediaController(controller);
            player.setOnErrorListener((mp,what,extra)->{
                if(player==activePlayer){
                    stopPlayback();
                    image.setVisibility(View.VISIBLE);play.setVisibility(View.VISIBLE);
                    toast("无法播放，请检查文件是否完整及手机是否支持此编码");
                }
                return true;
            });
            player.setOnCompletionListener(mp->{
                if(player==activePlayer){
                    stopPlayback();
                    image.setVisibility(View.VISIBLE);play.setVisibility(View.VISIBLE);
                }
            });
            player.setVideoURI(item.uri);
            player.start();
        });
        image.detector=new GestureDetector(this,pager);
        image.setOnClickListener(v->{
            if(p.video()){play.performClick();return;}
            int visible=bar.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE;
            bar.setVisibility(visible);desc.setVisibility(visible);arrows.setVisibility(visible);
        });
        click(prev,()->pager.show(pager.pos-1));click(next,()->pager.show(pager.pos+1));
        click(choose,()->{toggle(shown.get(pager.pos));pager.mark();});
        dialog.setContentView(body);dialog.setOnDismissListener(d->{stopPlayback();image.setTag(null);});
        dialog.show();pager.show(start);
    }
    void confirm(){
        if(chosen.isEmpty() || job!=null)return;
        List<Photo> batch=new ArrayList<>(chosen);
        HashSet<Photo> absent=new HashSet<>(batch);
        absent.removeAll(shown);int hidden=absent.size();
        long bytes=0;
        for(Photo p:batch)bytes+=Math.max(0,p.size);
        String msg="将复制到 "+(videos?VideoFiles.DEST:PhotoFiles.DEST)+"，保留源文件。已有文件也可能重复保存。";
        if(bytes>0)msg+="\n预计占用 "+Formatter.formatShortFileSize(this,bytes);
        if(hidden>0)msg+="\n包含其他筛选条件下选中的 "+hidden+" "+unit()+kind()+"。";
        new AlertDialog.Builder(this).setTitle("保存 "+batch.size()+" "+unit()+kind()+"？")
                .setMessage(msg).setNegativeButton("取消",null)
                .setPositiveButton("保存副本",(d,i)->save(batch)).show();
    }
    void save(List<Photo> batch){
        saving=true;
        CancellationSignal current=job=new CancellationSignal();
        TextView progress=progressScreen("保存副本");
        images.getQueue().clear();
        work.execute(()->{
            List<Photo> done=new ArrayList<>();
            for(int i=0;i<batch.size()&&!current.isCanceled();i++){
                int index=i+1;
                runOnUiThread(()->progress.setText(getString(R.string.save_count,index,batch.size())));
                Photo p=batch.get(i);
                try{library.save(p,current);done.add(p);}
                catch(IOException|RuntimeException e){ /* Leave unsaved items checked for retry. */ }
            }
            runOnUiThread(()->{
                if(job!=current)return;
                job=null;saving=false;chosen.removeAll(done);
                results();
                int missed=batch.size()-done.size();
                String msg=done.isEmpty()?"":"请在相册「拾光找回」或 "+(videos?VideoFiles.DEST:PhotoFiles.DEST)+" 中查看。";
                if(missed>0)msg+="\n仍有 "+missed+" "+unit()+"未保存，已保留勾选。请检查空间、权限和文件是否完整。";
                notice("已保存 "+done.size()+" "+unit(),msg.trim());
            });
        });
    }

    @Override public void onBackPressed(){
        if(job!=null)stop();
        else if(report!=null)home();
        else super.onBackPressed();
    }
    void stopPlayback(){
        VideoView player=activePlayer;
        activePlayer=null;
        if(player==null)return;
        player.stopPlayback();
        player.setMediaController(null);
        if(player.getParent() instanceof ViewGroup)((ViewGroup)player.getParent()).removeView(player);
    }
    @Override protected void onPause(){
        if(activePlayer!=null)activePlayer.pause();
        super.onPause();
    }
    @Override protected void onDestroy(){
        stopPlayback();
        if(job!=null)job.cancel();
        job=null;
        dismissTransition();
        images.shutdownNow();work.shutdownNow();cache.evictAll();
        super.onDestroy();
    }
}
