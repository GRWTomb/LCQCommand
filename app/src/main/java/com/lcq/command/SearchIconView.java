package com.lcq.command;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** 简笔画线条放大镜图标。 */
public class SearchIconView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    public SearchIconView(Context context) {
        super(context);
        setContentDescription("返回指令查询");
        setClickable(true);
        paint.setColor(Ui.TEXT);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.dp(context, 2.2f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float cx = w * 0.43f, cy = h * 0.42f;
        float r = Math.min(w, h) * 0.23f;
        canvas.drawCircle(cx, cy, r, paint);
        canvas.drawLine(cx + r * 0.70f, cy + r * 0.70f,
                w * 0.82f, h * 0.82f, paint);
    }
}
