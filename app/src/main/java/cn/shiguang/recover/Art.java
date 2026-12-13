package cn.shiguang.recover;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class Art extends View {
    static final int BACK = 5, NEXT = 6, SHIELD = 7, CHECK = 8, INFO = 9, DONE = 10;
    private final int kind, ink;
    private boolean checked;
    void setChecked(boolean value) { checked = value; invalidate(); }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path question=new Path();
    public Art(Context context) { this(context,INFO,0xff007aff); }
    Art(Context context, int kind, int ink) {
        super(context);
        this.kind = kind;
        this.ink = ink;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }
    private Paint fill(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        return p;
    }
    private Paint line(float w) {
        p.setStyle(Paint.Style.STROKE);
        p.setColor(ink);
        p.setStrokeWidth(w);
        return p;
    }
    private Path path(float... v) {
        Path a = new Path();
        a.moveTo(v[0], v[1]);
        for (int i = 2; i < v.length; i+=2) a.lineTo(v[i],v[i+1]);
        return a;
    }
    @Override protected void onDraw(Canvas c) {
        int size = 24;
        float s = (float)Math.min(getWidth(),getHeight())/size;
        c.translate((getWidth()-size*s)/2,(getHeight()-size*s)/2);
        c.scale(s,s);
        switch (kind) {
            case Library.LOCAL:
                c.drawRoundRect(2,3,20,20,3,3,line(1.6f));
                c.drawPath(path(3,16,8,10,15,19,3,19),fill(ink));
                c.drawCircle(14,8,1.8f,fill(ink));
                c.drawCircle(16.5f,16.5f,5,fill(0xff1685ff));
                c.drawCircle(16.5f,16.5f,3.6f,line(1.6f));
                c.drawLine(19,19,22,22,line(1.9f));
                break;
            case Library.WECHAT:
                bubble(c,10,9,8,0xff15b64b,false);
                bubble(c,16,15,6.6f,0xff15b64b,true);
                break;
            case Library.QQ:
                c.drawOval(5,18,12,21.5f,fill(0xffffb21d));
                c.drawOval(12,18,19,21.5f,fill(0xffffb21d));
                c.drawOval(5,2,19,20.5f,fill(Color.BLACK));
                c.drawOval(7,8,17,20,fill(Color.WHITE));
                c.drawOval(3.5f,11,6.5f,18,fill(Color.BLACK));
                c.drawOval(17.5f,11,20.5f,18,fill(Color.BLACK));
                c.drawOval(9,4,11.5f,8,fill(Color.WHITE));
                c.drawOval(12.5f,4,15,8,fill(Color.WHITE));
                c.drawCircle(10.6f,6.1f,.7f,fill(Color.BLACK));
                c.drawCircle(13.4f,6.1f,.7f,fill(Color.BLACK));
                c.drawOval(7.5f,7.5f,16.5f,10,fill(0xffffb21d));
                c.drawRoundRect(5,10.2f,19,12.6f,1,1,fill(0xffed2528));
                c.drawRoundRect(7,11,9,16,1,1,fill(0xffed2528));
                break;
            case Library.FOLDER:
                c.drawRoundRect(2,5,22,20,2,2,fill(ink));
                c.drawRoundRect(2,3.5f,10,9,1.7f,1.7f,fill(ink));
                c.drawRoundRect(3,7,21,8.4f,.7f,.7f,fill(0xffffa519));
                break;
            case BACK: c.drawPath(path(15,5,8,12,15,19),line(2));break;
            case NEXT: c.drawPath(path(9,6,15,12,9,18),line(2));break;
            case SHIELD:
                Path shield=path(12,1,21,4,21,11);
                shield.quadTo(21,19,12,23);
                shield.quadTo(3,19,3,11);
                shield.lineTo(3,4);shield.close();
                c.drawPath(shield,fill(ink));
                line(2);p.setColor(Color.WHITE);
                c.drawPath(path(7,11,11,15,17,8),p);
                break;
            case DONE:
                c.drawCircle(12,12,10,line(1.5f));
                c.drawPath(path(7,12,10,15,17,8),line(1.8f));break;
            case CHECK: if (checked) c.drawPath(path(6,12,10,16,18,8),line(2.3f));break;
            case INFO:
                c.drawCircle(12,12,9,line(1.7f));
                question.reset();
                question.moveTo(9.4f,9);
                question.cubicTo(10,5.5f,15.2f,6.2f,14.8f,9.3f);
                question.cubicTo(14.6f,11.6f,12,11,12,13.6f);
                c.drawPath(question,line(1.7f));
                c.drawCircle(12,16.6f,1,fill(ink));break;
        }
    }
    void bubble(Canvas c,float x,float y,float r,int color,boolean right){
        c.drawOval(x-r-.55f,y-r*.83f-.55f,x+r+.55f,y+r*.83f+.55f,fill(color));
        c.drawOval(x-r,y-r*.83f,x+r,y+r*.83f,fill(Color.WHITE));
        float d=right?1:-1;
        c.drawPath(path(x+d*r*.6f,y+2,x+d*r*.7f,y+r*.95f,x,y+4),fill(Color.WHITE));
        c.drawCircle(x-r*.32f,y-.7f,.9f,fill(color));
        c.drawCircle(x+r*.32f,y-.7f,.9f,fill(color));
    }
}
