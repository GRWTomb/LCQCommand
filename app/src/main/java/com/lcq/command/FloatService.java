package com.lcq.command;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.os.*;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.*;
import android.view.animation.*;
import android.widget.*;

/** 前台服务：管理悬浮图标和悬浮面板。 */
public class FloatService extends Service {
    public static boolean running;
    private WindowManager wm;
    private Context ui;
    private ImageView bubble;
    private PanelView panel;
    private WindowManager.LayoutParams bubbleLp, panelLp;
    private boolean open;
    private long lastAnimTime;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        ui = new ContextThemeWrapper(this, android.R.style.Theme_Material_Light_NoActionBar);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        removeAll();
        panel = null;
        showBubble();
        running = true;
        return START_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("float", "悬浮窗", NotificationManager.IMPORTANCE_LOW));
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "float")
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle("LLSCommand 悬浮窗运行中")
                .setContentText("点击返回应用")
                .setContentIntent(pi).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
    }

    private WindowManager.LayoutParams params(int w, int h, int flags) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.windowAnimations = 0; // 禁用窗口默认动画，改用属性动画，避免闪烁
        return p;
    }

    private void showBubble() {
        if (bubble == null) {
            bubble = new ImageView(ui);
            bubble.setScaleType(ImageView.ScaleType.CENTER_CROP);
            bubble.setBackground(Ui.round(ui, 0xFFFFFFFF, 16));
            bubble.setClipToOutline(true);
            Ui.setIcon(bubble);
            int s = Ui.dp(ui, Store.bubbleSize(ui));
            bubbleLp = params(s, s, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            bubbleLp.x = Store.sp(ui).getInt("bx", 0);
            bubbleLp.y = Store.sp(ui).getInt("by", Ui.dp(ui, 120));
            drag(bubble, bubble, bubbleLp, this::togglePanel);
        }
        clamp(bubbleLp);
        bubble.setAlpha(0f); bubble.setScaleX(0.6f); bubble.setScaleY(0.6f);
        wm.addView(bubble, bubbleLp);
        bubble.animate()
                .alpha(Store.opacity(ui) / 100f)
                .scaleX(1f).scaleY(1f)
                .setDuration(300)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    private void togglePanel() {
        if (open) {
            closePanel();
        } else {
            openPanel();
        }
    }

    private void openPanel() {
        if (open) return;
        if (panel == null) {
            panel = new PanelView(ui, this::closePanel);
            panelLp = params(0, 0, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            panelLp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
            panelLp.x = bubbleLp.x; panelLp.y = Ui.dp(ui, 24);
            drag(panel.header, panel, panelLp, null);
        }
        size();
        panel.randomizeTips();
        open = true;
        panel.setAlpha(0f); panel.setScaleX(0.92f); panel.setScaleY(0.92f);
        panel.setPivotX(Ui.dp(ui, 24)); panel.setPivotY(0);
        wm.addView(panel, panelLp);
        // 气泡始终在面板最上层，不改变气泡位置
        wm.removeViewImmediate(bubble);
        wm.addView(bubble, bubbleLp);
        panel.animate()
                .alpha(Store.opacity(ui) / 100f)
                .scaleX(1f).scaleY(1f)
                .setDuration(260)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    /** 把气泡移到面板旁边，确保不被面板遮挡。 */
    private void repositionBubbleBesidePanel() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        int bubbleSize = Ui.dp(ui, Store.bubbleSize(ui));
        int margin = Ui.dp(ui, 8);
        int panelRight = panelLp.x + panelLp.width;
        int panelBottom = panelLp.y + panelLp.height;

        int newX = panelRight + margin;
        int newY = panelLp.y;
        if (newX + bubbleSize > m.widthPixels - margin) {
            newX = panelLp.x - bubbleSize - margin;
            newY = panelLp.y;
        }
        if (newX < 0) {
            newX = panelLp.x;
            newY = panelBottom + margin;
        }
        if (newY + bubbleSize > m.heightPixels - margin) {
            newY = m.heightPixels - bubbleSize - margin;
        }
        if (newX < 0) newX = 0;
        if (newY < 0) newY = 0;

        bubbleLp.x = newX;
        bubbleLp.y = newY;
        wm.updateViewLayout(bubble, bubbleLp);
        Store.sp(ui).edit().putInt("bx", newX).putInt("by", newY).apply();
    }

    private void closePanel() {
        if (!open) return;
        open = false;
        panel.randomizeTips();
        panel.animate()
                .alpha(0f).scaleX(0.92f).scaleY(0.92f)
                .setDuration(220)
                .setInterpolator(new AccelerateInterpolator(1.4f))
                .withEndAction(() -> {
                    if (!open) { // 再次检查，防止动画执行期间又被打开
                        wm.removeView(panel);
                    }
                })
                .start();
    }

    private void size() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        panelLp.width = Math.min(Ui.dp(ui, Store.panelWidth(ui)), m.widthPixels - Ui.dp(ui, 12));
        panelLp.height = Math.min(Ui.dp(ui, Store.panelHeight(ui)), (int) (m.heightPixels * 0.88f));
        clamp(panelLp);
    }

    private void clamp(WindowManager.LayoutParams p) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        p.x = Math.max(0, Math.min(p.x, m.widthPixels - p.width));
        p.y = Math.max(0, Math.min(p.y, m.heightPixels - p.height));
    }

    private void drag(View handle, View window, WindowManager.LayoutParams p, Runnable click) {
        final float[] d = new float[4];
        final boolean[] moved = {false};
        final int slop = ViewConfiguration.get(ui).getScaledTouchSlop();
        handle.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    d[0] = e.getRawX(); d[1] = e.getRawY(); d[2] = p.x; d[3] = p.y; moved[0] = false;
                    lastAnimTime = SystemClock.uptimeMillis();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float mx = e.getRawX() - d[0], my = e.getRawY() - d[1];
                    if (Math.abs(mx) > slop || Math.abs(my) > slop) moved[0] = true;
                    if (moved[0] && window.isAttachedToWindow()) {
                        p.x = (int) (d[2] + mx); p.y = (int) (d[3] + my); clamp(p);
                        wm.updateViewLayout(window, p);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved[0] && click != null) click.run();
                    else if (window == bubble) Store.sp(ui).edit().putInt("bx", p.x).putInt("by", p.y).apply();
                    return true;
                default:
                    return false;
            }
        });
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (bubble != null && !open) { clamp(bubbleLp); wm.updateViewLayout(bubble, bubbleLp); }
        if (open) { size(); wm.updateViewLayout(panel, panelLp); }
    }

    private void removeAll() {
        if (open) wm.removeViewImmediate(panel);
        else if (bubble != null) wm.removeViewImmediate(bubble);
        bubble = null; open = false;
    }

    @Override public void onDestroy() {
        if (wm != null) removeAll();
        running = false;
        super.onDestroy();
    }
}
