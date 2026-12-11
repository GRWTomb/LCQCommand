package com.lcq.command;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

/**
 * 开场动画（约 4.4 秒，点击可跳过）。
 * L / L / S 竖着排列 → 上面的 L 长成 LCQ，下面的 S 长成 SRX，
 * 中间的 L 先长成 Love，再收拢成一颗画出来的爱心 → 整体淡出，露出主页。
 */
public class SplashView extends View {
    private static final int EXIT = 3900, TOTAL = 4400;
    private static final PathInterpolator EASE = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path heart = new Path(), part = new Path();
    private final PathMeasure measure;
    private final float heartLen;
    private GradientDrawable bg;
    private ValueAnimator anim;
    private Runnable onExit, onEnd;
    private boolean exitFired;
    private float ms;

    public SplashView(Context c) {
        super(c);
        setContentDescription("LCQ Love SRX");
        setClickable(true); // 拦截触摸，避免点穿到主页
        setOnClickListener(v -> skip());
        // 爱心曲线：从顶部凹口出发，顺时针一圈
        for (int i = 0; i <= 90; i++) {
            double t = Math.PI * 2 * i / 90;
            float x = (float) (16 * Math.pow(Math.sin(t), 3));
            float y = (float) (13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t));
            float px = x / 16f, py = -(y + 2.5f) / 16f;
            if (i == 0) heart.moveTo(px, py); else heart.lineTo(px, py);
        }
        heart.close();
        measure = new PathMeasure(heart, false);
        heartLen = measure.getLength();
    }

    /** onExit：开始淡出时回调（可在此让主页入场）；onEnd：动画结束时回调（可在此移除本视图）。 */
    public void play(Runnable onExit, Runnable onEnd) {
        this.onExit = onExit; this.onEnd = onEnd;
        anim = ValueAnimator.ofFloat(0f, TOTAL);
        anim.setDuration(TOTAL);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            ms = (Float) a.getAnimatedValue();
            if (ms >= EXIT && !exitFired) fireExit();
            invalidate();
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (SplashView.this.anim == null) return; // 已被取消
                fireExit();
                if (SplashView.this.onEnd != null) SplashView.this.onEnd.run();
            }
        });
        anim.start();
    }

    private void fireExit() {
        if (exitFired) return;
        exitFired = true;
        if (onExit != null) onExit.run();
    }

    private void skip() {
        if (anim != null && anim.isRunning() && ms < EXIT) anim.setCurrentPlayTime(EXIT);
    }

    @Override protected void onDetachedFromWindow() {
        if (anim != null) { ValueAnimator a = anim; anim = null; a.removeAllUpdateListeners(); a.cancel(); }
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        bg = Ui.cool(getContext(), 0);
        bg.setBounds(0, 0, w, h);
    }

    /** 把毫秒区间映射成 0..1 并套上缓动。 */
    private float seg(float start, float dur) {
        float v = (ms - start) / dur;
        return EASE.getInterpolation(Math.max(0f, Math.min(1f, v)));
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb(
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** 画一行：首字母始终在，其余字母按顺序长出来，整行随之重新居中。 */
    private void row(Canvas c, String full, float y, float start, float g, float fade) {
        float w = p.measureText(full), w0 = p.measureText(full.substring(0, 1));
        float cx = getWidth() / 2f, x0 = cx - w / 2f;
        float e = seg(start, 600);
        float rise = Ui.dp(getContext(), 14);
        p.setColor(Ui.TEXT);
        p.setAlpha(Math.round(255 * g * fade));
        c.drawText(full.substring(0, 1), (cx - w0 / 2f) + (x0 - (cx - w0 / 2f)) * e, y, p);
        for (int j = 1; j < full.length(); j++) {
            float pj = seg(start + 150 + (j - 1) * 130, 480);
            if (pj <= 0f) continue;
            p.setColor(mix(Ui.ACCENT, Ui.TEXT, pj));
            p.setAlpha(Math.round(255 * g * fade * pj));
            c.drawText(full.substring(j, j + 1), x0 + p.measureText(full.substring(0, j)), y + rise * (1 - pj), p);
        }
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || bg == null) return;
        Context ctx = getContext();
        float g = 1f - seg(EXIT, TOTAL - EXIT);         // 整体淡出
        bg.setAlpha(Math.round(255 * g));
        bg.draw(c);
        if (g <= 0f) return;

        float cx = w / 2f, size = Ui.dp(ctx, 46), gap = Ui.dp(ctx, 66);
        float midY = h * 0.45f + size * 0.36f;
        float appear = seg(100, 700);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        p.setLetterSpacing(0.06f);
        p.setTextSize(size);
        float dy = Ui.dp(ctx, 10) * (1 - appear), sp = 0.8f + 0.2f * appear; // 三行由收拢到展开

        // 第一行 L → LCQ
        row(c, "LCQ", midY - gap * sp + dy, 1000, g, appear);
        // 第三行 S → SRX
        row(c, "SRX", midY + gap * sp + dy, 1150, g, appear);
        // 第二行 L → Love → 爱心
        float o = seg(2300, 500);
        if (o < 1f) {
            c.save();
            float sc = 1f - 0.3f * o;
            c.scale(sc, sc, cx, midY - size * 0.36f);
            row(c, "Love", midY + dy, 1450, g, appear * (1 - o));
            c.restore();
        }
        float dr = seg(2400, 700), fl = seg(2950, 350);
        if (dr > 0f) {
            float hs = Ui.dp(ctx, 17);
            float beat = ms > 3300 ? 1f + 0.09f * (float) Math.max(0, Math.sin((ms - 3300) / 150.0)) : 1f;
            c.save();
            c.translate(cx, midY - size * 0.34f);
            c.scale(hs * beat, hs * beat);
            if (fl > 0f) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.DANGER);
                p.setAlpha(Math.round(255 * g * fl));
                c.drawPath(heart, p);
            }
            part.reset();
            measure.getSegment(0, heartLen * dr, part, true);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(1.8f / (hs * beat));   // 缩放后保持约 1.8px 线宽
            p.setColor(Ui.DANGER);
            p.setAlpha(Math.round(255 * g * Math.min(1f, dr * 3f)));
            c.drawPath(part, p);
            c.restore();
        }
        p.setLetterSpacing(0f);
    }
}
