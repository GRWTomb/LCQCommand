package com.lcq.command;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;

/** 悬浮窗主体：顶部标题栏 + 指令查询 / 指令仓库。 */
public class PanelView extends FrameLayout {
    public final LinearLayout header;
    private final FrameLayout content;
    private final LookupView lookup;
    private RepoView repo;
    private final TextView title;
    private final FrameLayout navIcon;
    private final Runnable onClose;

    public PanelView(Context c, Runnable onClose) {
        super(c);
        this.onClose = onClose;
        setBackground(Ui.cool(c, 20));
        setClipToOutline(true);
        Drawable bg = Ui.image(Store.bgFile(c));
        if (bg != null) {
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(bg); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setAlpha(0.28f);
            addView(iv, new LayoutParams(-1, -1));
        }
        LinearLayout root = Ui.column(c);
        root.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 10));
        header = Ui.row(c);
        title = Ui.text(c, "指令查询", 16, Ui.TEXT);
        navIcon = new FrameLayout(c);
        CubeView cube = new CubeView(c);
        SearchIconView search = new SearchIconView(c);
        navIcon.addView(cube, new FrameLayout.LayoutParams(-1, -1));
        Ui.press(cube, this::showRepo);
        Ui.press(search, this::showLookup);
        TextView close = Ui.text(c, "✕", 18, Ui.SUB);
        close.setGravity(Gravity.CENTER);
        Ui.press(close, onClose);
        header.addView(title, Ui.weight());
        header.addView(navIcon, Ui.lp(Ui.dp(c, 40), Ui.dp(c, 40)));
        header.addView(close, Ui.lp(Ui.dp(c, 36), Ui.dp(c, 40)));
        root.addView(header, Ui.lp(-1, -2));
        content = new FrameLayout(c);
        lookup = new LookupView(c);
        content.addView(lookup);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        addView(root, new LayoutParams(-1, -1));
    }

    private void swap(View v, String name, boolean inRepo) {
        content.removeAllViews();
        content.addView(v, new LayoutParams(-1, -1));
        Ui.enter(v, 0);
        title.setText(name);
        navIcon.removeAllViews();
        View icon = inRepo ? new SearchIconView(getContext()) : new CubeView(getContext());
        navIcon.addView(icon, new FrameLayout.LayoutParams(-1, -1));
        Ui.press(icon, inRepo ? this::showLookup : this::showRepo);
    }

    private void showRepo() {
        if (repo == null) repo = new RepoView(getContext());
        swap(repo, "仓库", true);
    }

    private void showLookup() { lookup.randomizeHint(); swap(lookup, "指令查询", false); }

    public void back() {
        if (title.getText().toString().equals("仓库")) { if (!repo.goBack()) showLookup(); }
        else onClose.run();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) back();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
