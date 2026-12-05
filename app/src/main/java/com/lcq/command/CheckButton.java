package com.lcq.command;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** 主页的圆形勾选按钮，带呼吸光圈和画勾动画。 */
public class CheckButton extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float progress, pulse;
    private boolean checked;
    private final ValueAnimator breathe = ValueAnimator.ofFloat(0f, 1f);

    public CheckButton(Context c) {
        super(c);
        breathe.setDuration(1800); breathe.setRepeatCount(ValueAnimator.INFINITE); breathe.setRepeatMode(ValueAnimator.REVERSE);
        breathe.addUpdateListener(a -> { pulse = (float) a.getAnimatedValue(); invalidate(); });
        setContentDescription("启用悬浮窗");
    }

    public boolean isChecked() { return checked; }

    public void setChecked(boolean v) {
        if (checked == v) return;
        checked = v;
        ValueAnimator a = ValueAnimator.ofFloat(progress, v ? 1f : 0f);
        a.setDuration(360);
        a.addUpdateListener(x -> { progress = (float) x.getAnimatedValue(); invalidate(); });
        a.start();
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); breathe.start(); }
    @Override protected void onDetachedFromWindow() { breathe.cancel(); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) * 0.72f;
        p.setStyle(Paint.Style.FILL); p.setColor(Ui.ACCENT);
        p.setAlpha((int) (18 + 22 * (1 - pulse)));
        c.drawCircle(x, y, r * (1.12f + 0.22f * pulse), p);
        p.setColor(Color.WHITE); c.drawCircle(x, y, r, p);
        p.setColor(Ui.ACCENT); p.setAlpha((int) (255 * progress)); c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * 0.11f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(Ui.ACCENT); p.setAlpha(90); c.drawCircle(x, y, r, p);
        p.setColor(progress > 0.5f ? Color.WHITE : 0xFFB5C6E6);
        Path tick = new Path();
        tick.moveTo(x - r * 0.38f, y + r * 0.02f); tick.lineTo(x - r * 0.1f, y + r * 0.3f); tick.lineTo(x + r * 0.42f, y - r * 0.28f);
        c.drawPath(tick, p);
    }
}
