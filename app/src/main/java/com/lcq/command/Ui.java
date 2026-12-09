package com.lcq.command;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.io.File;

/** 通用界面工具。 */
public class Ui {
    public static int TEXT = 0xFF24324A, SUB = 0xFF7A879E, ACCENT = 0xFF5B8DEF, LINE = 0xFFE3EAF6, DANGER = 0xFFE0637A;
    public static int BG = 0xFFFFFFFF, CARD = 0xFFFFFFFF, FIELD = 0xFFFFFFFF, SOFT = 0xFFEAF1FE;
    public static final String PREF_THEME = "theme_mode"; // 0浅色 1深色 2跟随系统
    public static int themeMode(Context c) { return Store.sp(c).getInt(PREF_THEME, 0); }
    public static boolean dark(Context c) {
        int mode = themeMode(c);
        if (mode == 1) return true;
        if (mode == 2) return (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        return false;
    }
    public static void applyTheme(Context c) {
        if (dark(c)) {
            TEXT=0xFFE8EDF7; SUB=0xFF9AA8BD; ACCENT=0xFF82A9FF; LINE=0xFF344155; DANGER=0xFFFF8296;
            BG=0xFF151B26; CARD=0xFF202938; FIELD=0xFF293548; SOFT=0xFF2B3B55;
        } else {
            TEXT=0xFF24324A; SUB=0xFF7A879E; ACCENT=0xFF5B8DEF; LINE=0xFFE3EAF6; DANGER=0xFFE0637A;
            BG=0xFFFFFFFF; CARD=0xFFFFFFFF; FIELD=0xFFFFFFFF; SOFT=0xFFEAF1FE;
        }
    }

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    public static GradientDrawable round(Context c, int color, float radius) {
        applyTheme(c);
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(c, radius));
        return d;
    }

    /** 白色到浅冷色的渐变。 */
    public static GradientDrawable cool(Context c, float radius) {
        int[] colors = dark(c) ? new int[]{0xFF151B26, 0xFF1C2737, 0xFF202C3D}
                : new int[]{0xFFFFFFFF, 0xFFF1F6FF, 0xFFE6F4FA};
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    public static TextView text(Context c, String s, float size, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        return t;
    }

    public static TextView button(Context c, String s, boolean primary, final Runnable action) {
        TextView t = text(c, s, 14, primary ? Color.WHITE : ACCENT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        t.setBackground(round(c, primary ? ACCENT : SOFT, 12));
        press(t, action);
        return t;
    }

    /** 点击时的缩放动效。 */
    public static void press(View v, final Runnable action) {
        if (action == null) return;
        v.setClickable(true);
        v.setOnTouchListener((view, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            return false;
        });
        v.setOnClickListener(x -> action.run());
    }

    public static void enter(View v, int delay) {
        v.setAlpha(0f); v.setTranslationY(dp(v.getContext(), 14));
        v.animate().alpha(1f).translationY(0).setStartDelay(delay).setDuration(280).start();
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    public static LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -2, 1f); }

    public static LinearLayout.LayoutParams margins(Context c, int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    public static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    public static void copy(Context c, String s, String tip) {
        copySilent(c, s);
        toast(c, tip);
    }

    /** 仅复制到剪贴板，不弹系统 Toast；适用于已有应用内提示的界面。 */
    public static void copySilent(Context c, String s) {
        ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        m.setPrimaryClip(ClipData.newPlainText("LLSCommand", s));
    }

    public static String paste(Context c) {
        ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData d = m.getPrimaryClip();
        if (d == null || d.getItemCount() == 0) return "";
        CharSequence s = d.getItemAt(0).coerceToText(c);
        return s == null ? "" : s.toString();
    }

    /** 读取图片，GIF / 动态 WebP 会自动播放。失败返回 null。 */
    public static Drawable image(File f) {
        if (!f.exists()) return null;
        try {
            Drawable d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(f), (decoder, info, src) -> {
                int max = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                if (max > 1080) decoder.setTargetSampleSize((max + 1079) / 1080);
            });
            if (d instanceof AnimatedImageDrawable) {
                ((AnimatedImageDrawable) d).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                ((AnimatedImageDrawable) d).start();
            }
            return d;
        } catch (Exception e) { return null; }
    }

    public static void setIcon(ImageView v) {
        Drawable d = image(Store.iconFile(v.getContext()));
        if (d != null) v.setImageDrawable(d); else v.setImageResource(R.drawable.icon);
    }
}
