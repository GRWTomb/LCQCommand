package com.lcq.command;

import android.Manifest;
import android.animation.*;
import android.app.Activity;
import android.app.Dialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;

public class MainActivity extends Activity {
    private static final String QQ = "1136450248";
    private static final int PICK_ICON = 1, PICK_BG = 2;
    private FrameLayout content;
    private TextView status;
    private CheckButton check;
    private Runnable back;
    private boolean waiting;
    private ValueAnimator gradient;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.applyTheme(this);
        LinearLayout root = Ui.column(this);
        root.setFitsSystemWindows(true);
        final GradientDrawable bg = Ui.cool(this, 0);
        root.setBackground(bg);
        gradient = ValueAnimator.ofObject(new ArgbEvaluator(), 0xFFE3F0FF, 0xFFE2F7F6, 0xFFEEEBFF);
        gradient.setDuration(7000);
        gradient.setRepeatCount(ValueAnimator.INFINITE);
        gradient.setRepeatMode(ValueAnimator.REVERSE);
        gradient.addUpdateListener(a -> { if (!Ui.dark(this)) bg.setColors(new int[]{0xFFFFFFFF, 0xFFF8FBFF, (Integer) a.getAnimatedValue()}); });
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        // 已移除底部“更多”导航，主页作为唯一主页面。
        // 外层容器：主页在下，开场动画盖在上面（仅冷启动播放，旋转/换主题重建时不再播放）
        final FrameLayout host = new FrameLayout(this);
        host.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(host);
        showHome();
        if (state == null) {
            final SplashView splash = new SplashView(this);
            host.addView(splash, new FrameLayout.LayoutParams(-1, -1));
            // 开始淡出时重新进入主页，让主页的入场动画在淡出过程中可见
            splash.play(this::showHome, () -> host.removeView(splash));
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
    }

    @Override protected void onResume() {
        super.onResume();
        gradient.start();
        if (waiting) {
            waiting = false;
            if (Settings.canDrawOverlays(this)) enable(true); else Ui.toast(this, "未授予悬浮窗权限");
        }
        sync();
    }

    @Override protected void onPause() { gradient.cancel(); super.onPause(); }

    @Override public void onBackPressed() {
        if (back != null) back.run(); else super.onBackPressed();
    }


    private void page(View v, boolean home, Runnable onBack) {
        back = onBack;
        content.removeAllViews();
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
        Ui.enter(v, 0);

    }

    private LinearLayout body() {
        LinearLayout l = Ui.column(this);
        int p = Ui.dp(this, 22);
        l.setPadding(p, p, p, p);
        return l;
    }

    private ScrollView scroll(View v) {
        ScrollView s = new ScrollView(this); s.setFillViewport(true); s.addView(v); return s;
    }

    private void showHome() {
        LinearLayout l = body();
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        top.addView(themeChoice(0), Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42)));
        top.addView(themeChoice(1), Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42)));
        top.addView(themeChoice(2), Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42)));
        l.addView(top, Ui.lp(-1, Ui.dp(this, 46)));
        l.addView(Ui.text(this, "LLSCommand", 28, Ui.TEXT), Ui.margins(this, -2, -2, 0, 8, 0, 4));
        check = new CheckButton(this);
        Ui.press(check, () -> enable(!FloatService.running));
        l.addView(check, new LinearLayout.LayoutParams(-1, Ui.dp(this, 220)));
        status = Ui.text(this, "", 15, Ui.TEXT);
        l.addView(status, Ui.lp(-2, -2));
        l.addView(Ui.button(this, "在应用内使用指令查询与仓库", false, this::showTool), Ui.margins(this, -1, -2, 0, 40, 0, 0));
        TextView note = Ui.text(this, "本软件不会自动更新，加入交流群可获取最新版", 13, Ui.SUB);
        note.setGravity(Gravity.CENTER);
        l.addView(note, Ui.margins(this, -2, -2, 0, 18, 0, 12));
        View[] homeOptions = {
                option("设置", "悬浮窗大小、透明度、自定义图片和动图", this::showSettings),
                option("赞助支持", "独立开发者，希望有能力的朋友可以赞助支持，感谢您的每一份鼓励", this::showDonate),
                option("加入交流群", "软件无法自动更新，请加入交流群获取最新版", this::joinGroup)};
        for (int i = 0; i < homeOptions.length; i++) {
            l.addView(homeOptions[i], Ui.margins(this, -1, -2, 0, 0, 0, 12));
            Ui.enter(homeOptions[i], i * 60);
        }
        page(scroll(l), true, null);
        sync();
    }

    private View themeChoice(int mode) {
        ThemeIconView icon = new ThemeIconView(this, mode);
        icon.setChosen(Store.sp(this).getInt(Ui.PREF_THEME, 0) == mode);
        icon.setContentDescription(mode == 0 ? "浅色模式" : mode == 1 ? "深色模式" : "跟随主题");
        icon.setOnClickListener(v -> {
            int old = Store.sp(this).getInt(Ui.PREF_THEME, 0);
            if (old == mode) return;
            icon.animate().scaleX(0.72f).scaleY(0.72f).rotationBy(mode == 2 ? 180f : 90f).setDuration(140)
                    .withEndAction(() -> {
                        Store.sp(this).edit().putInt(Ui.PREF_THEME, mode).apply();
                        Ui.applyTheme(this);
                        icon.setScaleX(1f); icon.setScaleY(1f); icon.setRotation(0f);
                        recreateForTheme();
                    }).start();
        });
        return icon;
    }

    private void recreateForTheme() {
        // 先淡出再重建主页，悬浮窗服务同步重启以应用同一套配色。
        if (content != null) content.animate().alpha(0f).setDuration(120).withEndAction(() -> {
            if (FloatService.running) {
                stopService(new Intent(this, FloatService.class));
                startForegroundService(new Intent(this, FloatService.class));
            }
            recreate();
        }).start();
    }

    private void sync() {
        if (check == null) return;
        check.setChecked(FloatService.running);
        status.setText(FloatService.running ? "悬浮窗已启用" : "点击勾选，启用悬浮窗");
    }

    private void enable(boolean on) {
        Intent i = new Intent(this, FloatService.class);
        if (on) {
            if (!Settings.canDrawOverlays(this)) {
                waiting = true;
                Ui.toast(this, "请允许 LLSCommand 显示在其他应用上层");
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                return;
            }
            startForegroundService(i);
        } else stopService(i);
        FloatService.running = on;
        sync();
    }

    private void showTool() {
        final PanelView p = new PanelView(this, this::showHome);
        FrameLayout f = new FrameLayout(this);
        int m = Ui.dp(this, 10);
        f.setPadding(m, m, m, m);
        f.addView(p, new FrameLayout.LayoutParams(-1, -1));
        page(f, true, p::back);
    }

    /** title 前加一个小图标（resId 为 -1 时不显示），整行可点击跳转。 */
    private View option(String title, String sub, Runnable r) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBackground(Ui.round(this, Ui.CARD, 18));
        int p = Ui.dp(this, 16);
        l.setPadding(p, p, p, p);
        LinearLayout txt = Ui.column(this);
        txt.addView(Ui.text(this, title, 17, Ui.TEXT));
        txt.addView(Ui.text(this, sub, 13, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
        l.addView(txt, Ui.weight());
        Ui.press(l, r);
        return l;
    }


    private void joinGroup() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "mqqapi://card/show_pslcard?src_type=internal&version=1&uin=" + QQ + "&card_type=group&source=qrcode")));
        } catch (ActivityNotFoundException e) { Ui.toast(this, "未能打开 QQ，请检查是否已安装 QQ"); }
    }

    private void showDonate() {
        LinearLayout l = body();
        l.addView(Ui.button(this, "‹ 返回", false, this::showHome), Ui.lp(-2, -2));
        l.addView(Ui.text(this, "感谢您的支持！赞助完全自愿，不赞助也可以使用全部功能。", 14, Ui.TEXT), Ui.margins(this, -1, -2, 0, 14, 0, 14));
        ImageView qr = new ImageView(this);
        qr.setAdjustViewBounds(true);
        qr.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        qr.setImageResource(R.drawable.donate);
        qr.setClickable(true);
        qr.setLongClickable(true);
        // 点击放大预览，可保存
        qr.setOnClickListener(v -> showDonateZoom());
        // 长按弹出悬浮窗菜单：保存到本机 或 跳转微信扫一扫（放大/不放大均可长按）
        qr.setOnLongClickListener(v -> {
            showDonateMenu();
            return true;
        });
        l.addView(qr, Ui.lp(-1, -2));
        page(scroll(l), false, this::showHome);
    }

    /** 赞赏码长按悬浮窗菜单：只保留保存到本机。 */
    private void showDonateMenu() {
        LinearLayout menu = Ui.column(this);
        menu.setBackground(Ui.round(this, Ui.FIELD, 16));
        menu.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));

        TextView save = menuItem("保存到本机", false);
        TextView cancel = menuItem("取消", true);
        menu.addView(save, Ui.lp(-1, Ui.dp(this, 48)));
        menu.addView(cancel, Ui.margins(this, -1, Ui.dp(this, 48), 0, 8, 0, 0));

        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Light_Dialog_MinWidth);
        d.setContentView(menu);
        d.setCancelable(true);
        d.setCanceledOnTouchOutside(true);

        save.setOnClickListener(v -> { d.dismiss(); saveDonateImage(); });
        cancel.setOnClickListener(v -> d.dismiss());
        d.show();
    }

    private TextView menuItem(String label, boolean danger) {
        TextView item = Ui.text(this, label, 15, danger ? Ui.DANGER : Ui.TEXT);
        item.setGravity(Gravity.CENTER);
        item.setBackground(Ui.round(this, danger ? 0xFFF7E1E7 : 0xFFF7F8FA, 10));
        item.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        return item;
    }

    /** 放大预览赞助码，并提供保存按钮。 */
    private void showDonateZoom() {
        Dialog d = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF000000);
        ImageView big = new ImageView(this);
        big.setAdjustViewBounds(true);
        big.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        big.setImageResource(R.drawable.donate);
        root.addView(big, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView save = Ui.button(this, "保存图片", true, () -> saveDonateImage());
        TextView close = Ui.button(this, "关闭", false, d::dismiss);
        LinearLayout bar = Ui.row(this);
        bar.addView(save, Ui.weight());
        bar.addView(close, Ui.weight());
        root.addView(bar, Ui.margins(this, -1, -2, 24, 24, 24, 24));
        d.setContentView(root);
        d.show();
    }

    /** 将赞助图片保存到系统相册。 */
    private void saveDonateImage() {
        try {
            Bitmap b = BitmapFactory.decodeResource(getResources(), R.drawable.donate);
            String title = "LLSCommand赞助码_" + System.currentTimeMillis() + ".jpg";
            MediaStore.Images.Media.insertImage(getContentResolver(), b, title, "LLSCommand 赞助二维码");
            Ui.toast(this, "已保存到相册");
        } catch (Exception e) {
            Ui.toast(this, "保存失败：" + e.getMessage());
        }
    }

    private void slider(LinearLayout l, String name, String key, int min, int max, int now, String unit) {
        TextView t = Ui.text(this, name + "：" + now + unit, 14, Ui.TEXT);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min); s.setProgress(now - min);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                t.setText(name + "：" + (v + min) + unit);
                if (user) Store.sp(MainActivity.this).edit().putInt(key, v + min).apply();
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) { apply(); }
        });
        l.addView(t, Ui.margins(this, -1, -2, 0, 18, 0, 4));
        l.addView(s, Ui.lp(-1, -2));
    }

    private void showSettings() {
        LinearLayout l = body();
        l.addView(Ui.button(this, "‹ 返回", false, this::showHome), Ui.lp(-2, -2));
        slider(l, "悬浮图标大小", "bubble", 32, 120, Store.bubbleSize(this), "dp");
        slider(l, "窗口宽度", "width", 260, 600, Store.panelWidth(this), "dp");
        slider(l, "窗口高度", "height", 260, 700, Store.panelHeight(this), "dp");
        slider(l, "不透明度", "opacity", 25, 100, Store.opacity(this), "%");
        l.addView(Ui.text(this, "悬浮图标（支持图片、GIF、动态 WebP）", 14, Ui.TEXT), Ui.margins(this, -1, -2, 0, 24, 0, 8));
        ImageView preview = new ImageView(this);
        Ui.setIcon(preview);
        l.addView(preview, Ui.lp(Ui.dp(this, 80), Ui.dp(this, 80)));
        imageButtons(l, "上传图标", PICK_ICON, Store.iconFile(this));
        l.addView(Ui.text(this, "悬浮窗背景图（支持动图）", 14, Ui.TEXT), Ui.margins(this, -1, -2, 0, 20, 0, 0));
        imageButtons(l, "上传背景", PICK_BG, Store.bgFile(this));
        page(scroll(l), false, this::showHome);
    }

    private void imageButtons(LinearLayout l, String name, int code, File f) {
        LinearLayout r = Ui.row(this);
        r.addView(Ui.button(this, name, true, () -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, code);
        }), Ui.weight());
        LinearLayout.LayoutParams p = Ui.weight(); p.leftMargin = Ui.dp(this, 8);
        r.addView(Ui.button(this, "恢复默认", false, () -> {
            if (f.exists() && !f.delete()) Ui.toast(this, "恢复失败");
            else { apply(); showSettings(); }
        }), p);
        l.addView(r, Ui.margins(this, -1, -2, 0, 10, 0, 0));
    }

    /** 设置改变后重建悬浮窗。 */
    private void apply() {
        if (FloatService.running) startForegroundService(new Intent(this, FloatService.class));
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        File target = code == PICK_ICON ? Store.iconFile(this) : Store.bgFile(this);
        File temp = new File(getCacheDir(), "pick");
        try (InputStream in = getContentResolver().openInputStream(data.getData());
             OutputStream out = new FileOutputStream(temp)) {
            byte[] b = new byte[8192]; int n; long total = 0;
            while ((n = in.read(b)) > 0) {
                if ((total += n) > 20L * 1024 * 1024) throw new IOException("图片超过 20MB");
                out.write(b, 0, n);
            }
        } catch (Exception e) { Ui.toast(this, "读取图片失败：" + e.getMessage()); return; }
        if (Ui.image(temp) == null || !temp.renameTo(target)) { Ui.toast(this, "无法使用这张图片"); return; }
        apply(); showSettings(); Ui.toast(this, "已更换");
    }
}
