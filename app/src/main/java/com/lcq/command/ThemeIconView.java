package com.lcq.command;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** 简笔画主题图标：太阳、月亮、齿轮。 */
public class ThemeIconView extends View {
    private final Paint p = new Paint(3);
    private int mode;
    private float rotation;
    private boolean chosen;
    public ThemeIconView(Context c, int mode) { super(c); this.mode=mode; setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
    public void setMode(int m) { mode=m; invalidate(); }
    public void setChosen(boolean v) { chosen=v; invalidate(); }
    public void setRotationProgress(float v) { rotation=v; invalidate(); }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float cx=getWidth()/2f, cy=getHeight()/2f, r=Math.min(getWidth(),getHeight())*.25f;
        if (chosen) { p.setStyle(Paint.Style.FILL); p.setColor(Ui.dark(getContext()) ? 0xFF344765 : 0xFFEAF1FE); c.drawRoundRect(2,2,getWidth()-2,getHeight()-2,Ui.dp(getContext(),12),Ui.dp(getContext(),12),p); }
        p.setColor(chosen ? Ui.ACCENT : (Ui.dark(getContext()) ? 0xFFE5ECFA : 0xFF52647F));
        p.setStrokeWidth(Ui.dp(getContext(),1.8f)); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.STROKE);
        c.save(); c.rotate(rotation,cx,cy);
        if(mode==0) {
            c.drawCircle(cx,cy,r*.62f,p);
            for(int i=0;i<8;i++){ double a=Math.PI*i/4; float x1=cx+(float)Math.cos(a)*r*.95f, y1=cy+(float)Math.sin(a)*r*.95f; float x2=cx+(float)Math.cos(a)*r*1.28f, y2=cy+(float)Math.sin(a)*r*1.28f; c.drawLine(x1,y1,x2,y2,p); }
        } else if(mode==1) {
            Path path=new Path(); path.moveTo(cx+r*.72f,cy-r*.9f); path.cubicTo(cx-r*.25f,cy-r*.85f,cx-r*.55f,cy+r*.55f,cx+r*.62f,cy+r*.82f); path.cubicTo(cx-r*.55f,cy+r*1.15f,cx-r*1.15f,cy+r*.1f,cx-r*.55f,cy-r*.65f); path.cubicTo(cx-r*.15f,cy-r*1.05f,cx+r*.3f,cy-r*1.1f,cx+r*.72f,cy-r*.9f); c.drawPath(path,p);
        } else {
            for(int i=0;i<8;i++){ c.save(); c.rotate(i*45,cx,cy); c.drawRoundRect(cx-r*.24f,cy-r*1.22f,cx+r*.24f,cy-r*.78f,r*.12f,r*.12f,p); c.restore(); }
            c.drawCircle(cx,cy,r*.82f,p); c.drawCircle(cx,cy,r*.3f,p);
        }
        c.restore();
    }
}
