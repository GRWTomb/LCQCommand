package com.lcq.command;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.PathInterpolator;

/** 开场动画:LCQ / SRX 淡入 → Love 收缩 → 爱心描边绘制并填充、心跳 → 整体淡出。由 splash-preview.html 移植。 */
public class SplashView extends View {
    private static final long EXIT = 3900, TOTAL = 4400;
    private static final PathInterpolator E = new PathInterpolator(.22f, 1f, .36f, 1f);

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint();
    private final float[][] H = new float[91][2];
    private final float[] seglen = new float[90];
    private float HL;
    private final boolean dark;
    private final int[] TEXT, ACC, DANGER;
    private final int[] gradCols;
    private final float density;
    private long start = -1;
    private Runnable onDone;
    private boolean finished;
    private long ms;

    public SplashView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        dark = Ui.dark(c);
        TEXT = dark ? new int[]{232, 237, 247} : new int[]{36, 50, 74};
        ACC = dark ? new int[]{130, 169, 255} : new int[]{91, 141, 239};
        DANGER = dark ? new int[]{255, 130, 150} : new int[]{224, 99, 122};
        gradCols = dark ? new int[]{0xFF151B26, 0xFF1C2737, 0xFF202C3D} : new int[]{0xFFFFFFFF, 0xFFF1F6FF, 0xFFE6F4FA};
        setClickable(true); // 播放期间拦截触摸
        for (int i = 0; i <= 90; i++) {
            double t = Math.PI * 2 * i / 90;
            double X = 16 * Math.pow(Math.sin(t), 3);
            double Y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t);
            H[i][0] = (float) (X / 16);
            H[i][1] = (float) (-(Y + 2.5) / 16);
        }
        for (int i = 1; i <= 90; i++) {
            seglen[i - 1] = (float) Math.hypot(H[i][0] - H[i - 1][0], H[i][1] - H[i - 1][1]);
            HL += seglen[i - 1];
        }
        p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
    }

    public void play(Runnable done) {
        onDone = done;
        start = SystemClock.uptimeMillis();
        invalidate();
    }

    private float seg(long s, long d) {
        float t = Math.max(0f, Math.min(1f, (ms - s) / (float) d));
        return E.getInterpolation(t);
    }

    private static int mixc(int[] a, int[] b, float t, float alpha) {
        int r = Math.round(a[0] + (b[0] - a[0]) * t), g = Math.round(a[1] + (b[1] - a[1]) * t), bl = Math.round(a[2] + (b[2] - a[2]) * t);
        return Color.argb(Math.round(255 * Math.max(0f, Math.min(1f, alpha))), r, g, bl);
    }

    private static int col(int[] c, float alpha) {
        return Color.argb(Math.round(255 * Math.max(0f, Math.min(1f, alpha))), c[0], c[1], c[2]);
    }

    private void row(Canvas cv, String full, float cx, float y, long st, float fade, float g, float size) {
        float W = p.measureText(full), w0 = p.measureText(full.substring(0, 1)), x0 = cx - W / 2f;
        float e = seg(st, 600), rise = 14f * density;
        p.setColor(col(TEXT, g * fade));
        cv.drawText(full.substring(0, 1), (cx - w0 / 2f) + (x0 - (cx - w0 / 2f)) * e, y, p);
        for (int j = 1; j < full.length(); j++) {
            float pj = seg(st + 150 + (j - 1) * 130L, 480);
            if (pj <= 0) continue;
            p.setColor(mixc(ACC, TEXT, pj, g * fade * pj));
            cv.drawText(full.substring(j, j + 1), x0 + p.measureText(full.substring(0, j)), y + rise * (1 - pj), p);
        }
    }

    @Override protected void onDraw(Canvas cv) {
        if (start < 0 || finished) return;
        ms = Math.min(TOTAL, SystemClock.uptimeMillis() - start);
        float w = getWidth(), h = getHeight();
        float g = 1f - seg(EXIT, TOTAL - EXIT);

        bgPaint.setShader(new LinearGradient(0, 0, w, h, gradCols, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        bgPaint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, g))));
        cv.drawRect(0, 0, w, h, bgPaint);

        if (g > 0) {
            float cx = w / 2f, size = 46f * density, gap = 66f * density;
            float midY = h * .45f + size * .36f, ap = seg(100, 700);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize(size);
            p.setLetterSpacing(0.06f);
            float dy = 10f * density * (1 - ap), sp = .8f + .2f * ap;
            row(cv, "LCQ", cx, midY - gap * sp + dy, 1000, ap, g, size);
            row(cv, "SRX", cx, midY + gap * sp + dy, 1150, ap, g, size);

            float o = seg(2300, 500);
            if (o < 1) {
                cv.save();
                float sc = 1 - .3f * o, py = midY - size * .36f;
                cv.translate(cx, py); cv.scale(sc, sc); cv.translate(-cx, -py);
                row(cv, "Love", cx, midY + dy, 1450, ap * (1 - o), g, size);
                cv.restore();
            }
            p.setLetterSpacing(0f);

            float dr = seg(2400, 700), fl = seg(2950, 350);
            if (dr > 0) {
                float hs = 17f * density;
                float beat = ms > 3300 ? 1f + .09f * Math.max(0f, (float) Math.sin((ms - 3300) / 150.0)) : 1f;
                cv.save();
                cv.translate(cx, midY - size * .34f);
                cv.scale(hs * beat, hs * beat);
                if (fl > 0) {
                    Path fp = new Path();
                    for (int i = 0; i < H.length; i++) { if (i == 0) fp.moveTo(H[i][0], H[i][1]); else fp.lineTo(H[i][0], H[i][1]); }
                    fp.close();
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(col(DANGER, g * fl));
                    cv.drawPath(fp, p);
                }
                Path sp2 = new Path();
                float acc = 0, tgt = HL * dr;
                sp2.moveTo(H[0][0], H[0][1]);
                for (int i = 1; i < H.length; i++) {
                    if (acc + seglen[i - 1] > tgt) {
                        float f = (tgt - acc) / seglen[i - 1];
                        sp2.lineTo(H[i - 1][0] + (H[i][0] - H[i - 1][0]) * f, H[i - 1][1] + (H[i][1] - H[i - 1][1]) * f);
                        break;
                    }
                    sp2.lineTo(H[i][0], H[i][1]);
                    acc += seglen[i - 1];
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.8f * density / (hs * beat));
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(col(DANGER, g * Math.min(1f, dr * 3f)));
                cv.drawPath(sp2, p);
                cv.restore();
            }
        }

        if (ms >= TOTAL) {
            finished = true;
            if (onDone != null) post(onDone);
        } else {
            postInvalidateOnAnimation();
        }
    }
}
