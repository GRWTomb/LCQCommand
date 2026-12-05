package com.lcq.command;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** 简笔画立方体（指令仓库入口）。 */
public class CubeView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public CubeView(Context c) {
        super(c);
        p.setStyle(Paint.Style.STROKE); p.setColor(Ui.ACCENT);
        p.setStrokeWidth(Ui.dp(c, 1.7f)); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("指令仓库");
    }
    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), s = Math.min(w, h) * 0.34f, x = w / 2, y = h / 2;
        float dx = s * 0.9f, dy = s * 0.5f;
        Path q = new Path();
        q.moveTo(x, y - s); q.lineTo(x + dx, y - dy); q.lineTo(x + dx, y + dy);
        q.lineTo(x, y + s); q.lineTo(x - dx, y + dy); q.lineTo(x - dx, y - dy); q.close();
        q.moveTo(x - dx, y - dy); q.lineTo(x, y); q.lineTo(x + dx, y - dy);
        q.moveTo(x, y); q.lineTo(x, y + s);
        c.drawPath(q, p);
    }
}
