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
    private TextView tabHome, tabMore, status;
    private CheckButton check;
    private Runnable back;
    private boolean waiting;
    private ValueAnimator gradient;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        root.setFitsSystemWindows(true);
        final GradientDrawable bg = Ui.cool(this, 0);
        root.setBackground(bg);
        gradient = ValueAnimator.ofObject(new ArgbEvaluator(), 0xFFE3F0FF, 0xFFE2F7F6, 0xFFEEEBFF);
        gradient.setDuration(7000);
        gradient.setRepeatCount(ValueAnimator.INFINITE);
        gradient.setRepeatMode(ValueAnimator.REVERSE);
        gradient.addUpdateListener(a -> bg.setColors(new int[]{0xFFFFFFFF, 0xFFF8FBFF, (Integer) a.getAnimatedValue()}));
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout nav = Ui.row(this);
        nav.setBackgroundColor(0xE6FFFFFF);
        tabHome = tab("主页", this::showHome);
        tabMore = tab("更多", this::showMore);
        nav.addView(tabHome, Ui.weight()); nav.addView(tabMore, Ui.weight());
        root.addView(nav, Ui.lp(-1, -2));
        setContentView(root);
        showHome();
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

    private TextView tab(String s, Runnable r) {
        TextView t = Ui.text(this, s, 15, Ui.SUB);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 16));
        Ui.press(t, r);
        return t;
    }

    private void page(View v, boolean home, Runnable onBack) {
        back = onBack;
        content.removeAllViews();
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
        Ui.enter(v, 0);
        tabHome.setTextColor(home ? Ui.ACCENT : Ui.SUB);
        tabMore.setTextColor(home ? Ui.SUB : Ui.ACCENT);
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
        l.addView(Ui.text(this, "LLSCommand", 28, Ui.TEXT), Ui.margins(this, -2, -2, 0, 24, 0, 4));
        l.addView(Ui.text(this, "我的世界基岩版指令助手", 14, Ui.SUB));
        check = new CheckButton(this);
        Ui.press(check, () -> enable(!FloatService.running));
        l.addView(check, new LinearLayout.LayoutParams(-1, Ui.dp(this, 220)));
        status = Ui.text(this, "", 15, Ui.TEXT);
        l.addView(status, Ui.lp(-2, -2));
        l.addView(Ui.button(this, "在应用内使用指令查询与仓库", false, this::showTool), Ui.margins(this, -1, -2, 0, 40, 0, 0));
        page(scroll(l), true, null);
        sync();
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

    private View option(String title, String sub, Runnable r) {
        return option(title, sub, r, -1);
    }

    /** title 前加一个小图标（resId 为 -1 时不显示），整行可点击跳转。 */
    private View option(String title, String sub, Runnable r, int iconRes) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBackground(Ui.round(this, 0xF2FFFFFF, 18));
        int p = Ui.dp(this, 16);
        l.setPadding(p, p, p, p);
        if (iconRes >= 0) {
            ImageView iv = new ImageView(this);
            iv.setImageResource(iconRes);
            iv.setColorFilter(0xFF00ACC1);
            l.addView(iv, Ui.margins(this, -2, -2, 8, 0, 0, 0));
        }
        LinearLayout txt = Ui.column(this);
        txt.addView(Ui.text(this, title, 17, Ui.TEXT));
        txt.addView(Ui.text(this, sub, 13, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
        l.addView(txt, Ui.weight());
        Ui.press(l, r);
        return l;
    }

    private void showMore() {
        LinearLayout l = body();
        View[] v = {
                option("设置", "悬浮窗大小、透明度、自定义图片和动图", this::showSettings),
                option("赞助支持", "独立开发者，希望有能力的朋友可以赞助支持，感谢您的每一份鼓励", this::showDonate),
                option("加入我们的 QQ 交流群", "群号 " + QQ, this::joinGroup, android.R.drawable.ic_menu_myplaces)};
        for (int i = 0; i < v.length; i++) {
            l.addView(v[i], Ui.margins(this, -1, -2, 0, 0, 0, 14));
            Ui.enter(v[i], i * 70);
        }
        page(scroll(l), false, this::showHome);
    }

    private void joinGroup() {
        Ui.copy(this, QQ, "群号已复制：" + QQ);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "mqqapi://card/show_pslcard?src_type=internal&version=1&uin=" + QQ + "&card_type=group&source=qrcode")));
        } catch (ActivityNotFoundException e) { Ui.toast(this, "未能打开 QQ，请手动搜索群号"); }
    }

    private void showDonate() {
        LinearLayout l = body();
        l.addView(Ui.button(this, "‹ 返回", false, this::showMore), Ui.lp(-2, -2));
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
        page(scroll(l), false, this::showMore);
    }

    /** 赞赏码长按悬浮窗菜单：保存图片 / 跳转微信扫一扫。 */
    private void showDonateMenu() {
        LinearLayout menu = Ui.column(this);
        menu.setBackground(Ui.round(this, 0xFFFFFFFF, 16));
        menu.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));

        TextView save = menuItem("保存到本机", false);
        TextView scan = menuItem("跳转微信扫一扫", false);
        TextView cancel = menuItem("取消", true);
        menu.addView(save, Ui.lp(-1, Ui.dp(this, 48)));
        menu.addView(scan, Ui.margins(this, -1, Ui.dp(this, 48), 0, 8, 0, 0));
        menu.addView(cancel, Ui.margins(this, -1, Ui.dp(this, 48), 0, 8, 0, 0));

        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Light_Dialog_MinWidth);
        d.setContentView(menu);
        d.setCancelable(true);
        d.setCanceledOnTouchOutside(true);

        save.setOnClickListener(v -> { d.dismiss(); saveDonateImage(); });
        scan.setOnClickListener(v -> { d.dismiss(); openWeChatScan(); });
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

    /** 长按后尝试打开微信扫一扫。 */
    private void openWeChatScan() {
        try {
            // 微信扫一扫通用深链
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("weixin://scanqrcode")));
        } catch (Exception e) {
            Ui.toast(this, "未检测到微信或无法打开扫一扫，请先安装微信");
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
        l.addView(Ui.button(this, "‹ 返回", false, this::showMore), Ui.lp(-2, -2));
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
        page(scroll(l), false, this::showMore);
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
