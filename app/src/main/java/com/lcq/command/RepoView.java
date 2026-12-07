package com.lcq.command;

import android.content.Context;
import android.text.InputType;
import android.view.*;
import android.view.animation.*;
import android.os.Handler;
import android.os.Looper;
import android.widget.*;
import java.util.*;

public class RepoView extends FrameLayout {
    private final Context c;
    private final List<Share.Group> groups;
    private Runnable back;
    private static final String[] DEFAULT_TAGS = {"输入框", "命令方块"};

    private View expandedCard = null;
    private float expandedTx = 0f;

    /** 当前处于拖拽排序状态的卡片索引 */
    private int dragIndex = -1;
    private float dragStartY = 0f;
    private View dragView = null;

    public RepoView(Context context) {
        super(context);
        c = context;
        groups = Store.load(c);
        showList();
    }

    public boolean goBack() {
        if (back == null) return false;
        back.run(); return true;
    }

    private void page(View v, Runnable onBack) {
        collapseExpanded();
        cancelDrag();
        back = onBack;
        removeAllViews();
        if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        addView(v, new LayoutParams(-1, -1));
        v.setAlpha(0f); v.setTranslationX(Ui.dp(c, 24));
        v.animate().alpha(1f).translationX(0).setDuration(220).start();
    }

    private void commit() { Store.save(c, groups); }

    private LinearLayout titleBar(String title, Runnable onBack) {
        LinearLayout bar = Ui.row(c);
        bar.addView(Ui.button(c, "‹ 返回", false, onBack));
        TextView t = Ui.text(c, title, 15, Ui.TEXT);
        t.setSingleLine(true); t.setPadding(Ui.dp(c, 10), 0, 0, 0);
        bar.addView(t, Ui.weight());
        return bar;
    }

    private ScrollView scroll(View v) {
        ScrollView s = new ScrollView(c); s.addView(v); return s;
    }

    private void paged(String title, View content, Runnable onBack) {
        LinearLayout root = Ui.column(c);
        root.addView(titleBar(title, onBack));
        root.addView(scroll(content), new LinearLayout.LayoutParams(-1, 0, 1f));
        page(root, onBack);
    }

    private LinearLayout card() {
        LinearLayout l = Ui.column(c);
        l.setBackground(Ui.round(c, 0xFFFFFFFF, 14));
        l.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        return l;
    }

    private LinearLayout actions(View... views) {
        LinearLayout l = Ui.row(c);
        for (View v : views) {
            LinearLayout.LayoutParams p = Ui.weight(); p.setMargins(Ui.dp(c, 2), 0, Ui.dp(c, 2), 0);
            l.addView(v, p);
        }
        return l;
    }

    private TextView small(String s, Runnable r) {
        TextView t = Ui.button(c, s, false, r);
        t.setTextSize(12); t.setPadding(0, Ui.dp(c, 7), 0, Ui.dp(c, 7));
        return t;
    }

    private LinearLayout tagChip(String label, Runnable onRemove) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(c, "[" + label + "]", 11, 0xFF00ACC1);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 6), Ui.dp(c, 3), Ui.dp(c, 4), Ui.dp(c, 3));
        t.setBackground(Ui.round(c, 0xFFE3F2FD, 8));
        row.addView(t);
        if (onRemove != null) {
            TextView x = Ui.text(c, "✕", 11, Ui.DANGER);
            x.setGravity(Gravity.CENTER);
            x.setPadding(Ui.dp(c, 3), Ui.dp(c, 1), Ui.dp(c, 3), Ui.dp(c, 1));
            Ui.press(x, onRemove);
            row.addView(x);
        }
        return row;
    }

    private LinearLayout tagEditor(Context ctx, List<String> tags) {
        LinearLayout box = Ui.column(ctx);
        box.setPadding(0, Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8));
        LinearLayout chips = Ui.row(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        box.addView(chips);
        rebuildChips(chips, tags);
        LinearLayout custom = Ui.row(ctx);
        EditText et = new EditText(ctx);
        et.setHint("输入标签内容（不填则不加）");
        et.setTextSize(12);
        et.setTextColor(Ui.TEXT); et.setHintTextColor(Ui.SUB);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setBackground(Ui.round(ctx, 0xFFFFFFFF, 8));
        et.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 7), Ui.dp(ctx, 10), Ui.dp(ctx, 7));
        custom.addView(et, Ui.weight());
        TextView add = Ui.button(ctx, "添加", true, () -> {
            String s = et.getText().toString().trim();
            if (s.isEmpty()) { Ui.toast(ctx, "请先输入标签内容"); return; }
            if (tags.contains(s)) { Ui.toast(ctx, "该标签已存在"); return; }
            tags.add(s);
            et.setText("");
            rebuildChips(chips, tags);
        });
        custom.addView(add, Ui.margins(ctx, -2, -2, 6, 0, 0, 0));
        box.addView(custom, Ui.margins(ctx, -1, -2, 0, 6, 0, 0));
        return box;
    }

    private LinearLayout defaultTagRow(Context ctx, List<String> tags, LinearLayout chips) {
        LinearLayout row = Ui.row(ctx);
        for (String def : DEFAULT_TAGS) {
            TextView btn = Ui.button(ctx, def, false, () -> {
                if (tags.contains(def)) { Ui.toast(ctx, "「" + def + "」已经加过了"); return; }
                tags.add(def);
                rebuildChips(chips, tags);
            });
            btn.setTextSize(12);
            btn.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 6), Ui.dp(ctx, 12), Ui.dp(ctx, 6));
            row.addView(btn, Ui.margins(ctx, -2, -2, 0, 0, 8, 0));
        }
        return row;
    }

    private void rebuildChips(LinearLayout chips, List<String> tags) {
        chips.removeAllViews();
        for (String tag : new ArrayList<>(tags)) {
            chips.addView(tagChip(tag, () -> {
                tags.remove(tag);
                rebuildChips(chips, tags);
            }), Ui.margins(c, -2, -2, 6, 0, 0, 0));
        }
    }

    private String displayName(String name) {
        String alias = Icons.ID_ALIAS.get(name);
        return alias != null ? alias : name;
    }

    private void collapseExpanded() {
        if (expandedCard != null) {
            expandedCard.animate().translationX(expandedTx).setDuration(150).start();
            expandedCard = null;
            expandedTx = 0f;
        }
    }

    private void cancelDrag() {
        dragIndex = -1;
        dragView = null;
    }

    /** 左滑栏目项：底层操作条 + 上层内容卡片，向左滑露出操作。 */
    private View makeGroupItem(final Share.Group g, final int index) {
        final int opW = Ui.dp(c, 160);
        final int cardH = Ui.dp(c, 100);

        FrameLayout wrap = new FrameLayout(c);
        wrap.setClipChildren(false);
        wrap.setLayoutParams(new LayoutParams(-1, cardH + Ui.dp(c, 16)));

        // 底层操作条（右侧，初始被卡片遮住）
        LinearLayout ops = new LinearLayout(c);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        ops.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        ops.setBackground(Ui.round(c, 0xFFFFFFFF, 14));
        FrameLayout.LayoutParams opsLp = new FrameLayout.LayoutParams(opW, cardH, Gravity.END);
        opsLp.setMargins(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
        ops.setLayoutParams(opsLp);
        ops.setTranslationX(opW); // 初始在卡片右侧，被卡片遮住

        // 各操作按钮宽度相等
        final int btnW = opW / 4;

        TextView pin = new TextView(c);
        pin.setText(g.pinned ? "取消置顶" : "置顶");
        pin.setTextSize(12); pin.setTextColor(Ui.TEXT);
        pin.setGravity(Gravity.CENTER);
        pin.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
        pin.setBackground(Ui.round(c, 0xFFF7F8FA, 10));
        Ui.press(pin, () -> {
            collapseExpanded();
            g.pinned = !g.pinned;
            commit();
            showList();
        });
        pin.setLayoutParams(new LinearLayout.LayoutParams(btnW, -1));

        TextView moveUp = new TextView(c);
        moveUp.setText("↑");
        moveUp.setTextSize(16); moveUp.setTextColor(Ui.TEXT);
        moveUp.setGravity(Gravity.CENTER);
        moveUp.setPadding(0, 0, 0, 0);
        moveUp.setBackground(Ui.round(c, 0xFFF7F8FA, 10));
        Ui.press(moveUp, () -> {
            collapseExpanded();
            if (index > 0) {
                Collections.swap(groups, index, index - 1);
                commit();
                showList();
            }
        });
        moveUp.setLayoutParams(new LinearLayout.LayoutParams(btnW, -1));

        TextView moveDown = new TextView(c);
        moveDown.setText("↓");
        moveDown.setTextSize(16); moveDown.setTextColor(Ui.TEXT);
        moveDown.setGravity(Gravity.CENTER);
        moveDown.setPadding(0, 0, 0, 0);
        moveDown.setBackground(Ui.round(c, 0xFFF7F8FA, 10));
        Ui.press(moveDown, () -> {
            collapseExpanded();
            if (index < groups.size() - 1) {
                Collections.swap(groups, index, index + 1);
                commit();
                showList();
            }
        });
        moveDown.setLayoutParams(new LinearLayout.LayoutParams(btnW, -1));

        TextView shareItem = new TextView(c);
        shareItem.setText("分享");
        shareItem.setTextSize(13); shareItem.setTextColor(0xFF00ACC1);
        shareItem.setGravity(Gravity.CENTER);
        shareItem.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
        shareItem.setBackground(Ui.round(c, 0xFFF7F8FA, 10));
        Ui.press(shareItem, () -> {
            collapseExpanded();
            Ui.copy(c, Share.encode(g), g.name + " 分享码已复制，发给朋友即可添加");
        });
        shareItem.setLayoutParams(new LinearLayout.LayoutParams(btnW, -1));

        TextView deleteItem = new TextView(c);
        deleteItem.setText("删除");
        deleteItem.setTextSize(13); deleteItem.setTextColor(Ui.DANGER);
        deleteItem.setGravity(Gravity.CENTER);
        deleteItem.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
        deleteItem.setBackground(Ui.round(c, 0xFFF7F8FA, 10));
        Ui.press(deleteItem, () -> {
            collapseExpanded();
            confirmDelete(g);
        });
        deleteItem.setLayoutParams(new LinearLayout.LayoutParams(btnW, -1));

        ops.addView(pin);
        ops.addView(moveUp);
        ops.addView(moveDown);
        ops.addView(shareItem);
        ops.addView(deleteItem);
        wrap.addView(ops);

        // 上层内容卡片
        LinearLayout card = card();
        // 置顶时背景稍深，左侧加置顶标记
        if (g.pinned) {
            card.setBackground(Ui.round(c, 0xFFF1F6FF, 14));
            View pinBar = new View(c);
            pinBar.setBackgroundColor(Ui.ACCENT);
            LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(Ui.dp(c, 4), -1);
            card.addView(pinBar, 0, pinLp);
        }

        LinearLayout top = Ui.row(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        // 图标占位（小正方形，固定大小）
        ImageView icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, 32), Ui.dp(c, 32)));
        top.addView(icon, Ui.margins(c, 0, 0, Ui.dp(c, 10), 0, 0, 0));
        // 名称
        TextView name = Ui.text(c, (g.pinned ? "📌 " : "") + displayName(g.name) + "  ·  " + g.cmds.size() + " 条", 15, Ui.TEXT);
        name.setSingleLine(false);
        top.addView(name, Ui.weight());
        card.addView(top);
        if (g.intro != null && !g.intro.isEmpty()) {
            TextView intro = Ui.text(c, g.intro, 12, Ui.SUB);
            intro.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 8));
            card.addView(intro);
        }

        // 标签（最多显示前 3 个）
        if (!g.tags.isEmpty()) {
            LinearLayout tagLine = Ui.row(c);
            int showTags = Math.min(3, g.tags.size());
            for (int ti = 0; ti < showTags; ti++) {
                tagLine.addView(tagChip(g.tags.get(ti), null), Ui.margins(c, 0, Ui.dp(c, 6), 0, 0, 0, 0));
            }
            card.addView(tagLine, Ui.margins(c, 0, Ui.dp(c, 8), 0, 0, 0, 0));
        }

        card.setLayoutParams(new FrameLayout.LayoutParams(-1, cardH));
        card.setTranslationX(0f);

        final float[] startX = {0};
        final float[] startY = {0};
        final boolean[] dragMode = {false};   // 已进入拖拽排序
        final boolean[] hSlide = {false};     // 左滑中
        final boolean[] vSlide = {false};     // 竖直滑动中（拖拽）
        final Handler longPressHandler = new Handler(Looper.getMainLooper());
        final Runnable longPressAction = new Runnable() {
            public void run() {
                dragMode[0] = true;
                dragView = card;
                card.setBackground(Ui.round(c, 0xFFE3F2FD, 14));
                Ui.toast(c, "拖拽调整位置，松开完成");
            }
        };
        card.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX[0] = e.getRawX();
                    startY[0] = e.getRawY();
                    dragMode[0] = false;
                    hSlide[0] = false;
                    vSlide[0] = false;
                    collapseExpanded();
                    // 500ms 后判定长按拖拽
                    longPressHandler.postDelayed(longPressAction, 500);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float dx = Math.abs(e.getRawX() - startX[0]);
                    float dy = Math.abs(e.getRawY() - startY[0]);
                    if (!dragMode[0] && !hSlide[0] && !vSlide[0]) {
                        if (dx > Ui.dp(c, 12) && dx > dy * 1.5f) {
                            hSlide[0] = true; // 水平左滑优先
                        } else if (dy > Ui.dp(c, 12) && dy > dx * 1.5f) {
                            vSlide[0] = true; // 竖直拖拽
                        }
                    }
                    if (dragMode[0] && dragView != null) {
                        // 已长按，竖直拖拽卡片
                        float ddy = e.getRawY() - startY[0];
                        dragView.setTranslationY(ddy);
                        return true;
                    }
                    if (hSlide[0]) {
                        float hdx = e.getRawX() - startX[0];
                        if (hdx < 0) {
                            v.setTranslationX(Math.max(-opW, hdx));
                            return true;
                        }
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    longPressHandler.removeCallbacks(longPressAction);
                    if (dragMode[0] && dragView != null) {
                        // 结束拖拽，检查是否与相邻卡片交换位置
                        float endY = dragView.getTranslationY();
                        int newIndex = index;
                        if (endY < -cardH / 2f && index > 0) newIndex = index - 1;
                        else if (endY > cardH / 2f && index < groups.size() - 1) newIndex = index + 1;
                        if (newIndex != index) {
                            Share.Group moved = groups.remove(index);
                            groups.add(newIndex, moved);
                            commit();
                        }
                        dragView.animate().translationY(0).setDuration(150).start();
                        dragView.setBackground(Ui.round(c, g.pinned ? 0xFFF1F6FF : 0xFFFFFFFF, 14));
                        dragMode[0] = false;
                        dragIndex = -1;
                        dragView = null;
                        showList();
                        return true;
                    }
                    if (hSlide[0]) {
                        float endX = v.getTranslationX();
                        if (endX < -opW / 3f) {
                            v.animate().translationX(-opW).setDuration(150).start();
                            expandedCard = v;
                            expandedTx = -opW;
                        } else {
                            v.animate().translationX(0).setDuration(150).start();
                        }
                        hSlide[0] = false;
                        return true;
                    }
                    // 无滑动，视为点击
                    if (Math.abs(e.getRawX() - startX[0]) < Ui.dp(c, 10)
                            && Math.abs(e.getRawY() - startY[0]) < Ui.dp(c, 10)) {
                        collapseExpanded();
                        showDetail(g);
                    }
                    return false;
            }
            return false;
        });

        wrap.addView(card);
        return wrap;
    }

    private void showList() {
        collapseExpanded();
        cancelDrag();
        FrameLayout root = new FrameLayout(c);
        LinearLayout body = Ui.column(c);
        body.addView(Ui.text(c, "指令仓库", 16, Ui.TEXT), Ui.margins(c, -1, -2, 4, 2, 0, 8));
        List<Share.Group> sorted = new ArrayList<>();
        for (Share.Group g : groups) if (g.pinned) sorted.add(g);
        for (Share.Group g : groups) if (!g.pinned) sorted.add(g);
        if (sorted.isEmpty()) body.addView(Ui.text(c, "还没有栏目，点右下角 + 添加", 13, Ui.SUB));
        for (int i = 0; i < sorted.size(); i++) {
            final Share.Group g = sorted.get(i);
            // 找到 g 在原始 groups 中的索引
            int index = groups.indexOf(g);
            View item = makeGroupItem(g, index);
            body.addView(item, Ui.margins(c, -1, -2, 0, 0, 0, 12));
        }
        body.setPadding(0, 0, 0, Ui.dp(c, 90));
        root.addView(scroll(body), new LayoutParams(-1, -1));
        TextView plus = Ui.button(c, "+", true, this::showAdd);
        plus.setTextSize(24); plus.setPadding(0, 0, 0, Ui.dp(c, 3));
        plus.setBackground(Ui.round(c, Ui.ACCENT, 26));
        LayoutParams p = new LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56), Gravity.BOTTOM | Gravity.RIGHT);
        p.setMargins(0, 0, Ui.dp(c, 8), Ui.dp(c, 8));
        root.addView(plus, p);
        page(root, null);
    }

    private void confirmDelete(Share.Group g) {
        LinearLayout body = Ui.column(c);
        body.addView(titleBar("删除栏目", this::showList));
        body.addView(Ui.text(c, "确定删除“" + g.name + "”吗？删除后无法恢复。", 14, Ui.TEXT), Ui.margins(c, -1, -2, 4, 20, 4, 20));
        TextView ok = Ui.button(c, "确认删除", true, () -> { groups.remove(g); commit(); showList(); });
        ok.setBackground(Ui.round(c, Ui.DANGER, 12));
        body.addView(ok, Ui.lp(-1, -2));
        page(body, this::showList);
    }

    private void editGroupIntro(Share.Group g) {
        LinearLayout body = Ui.column(c);
        EditText e = new EditText(c);
        e.setText(g.intro == null ? "" : g.intro);
        e.setHint("一句话描述这个栏目的用途");
        e.setTextSize(13);
        e.setTextColor(Ui.TEXT); e.setHintTextColor(Ui.SUB);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setBackground(Ui.round(c, 0xFFFFFFFF, 10));
        e.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        e.setMinLines(3);
        body.addView(e, Ui.margins(c, -1, -2, 0, 16, 0, 10));
        body.addView(Ui.button(c, "保存简介", true, () -> {
            g.intro = value(e).isEmpty() ? null : value(e);
            commit(); showList();
        }), Ui.margins(c, -1, -2, 0, 12, 0, 0));
        paged("栏目简介", body, this::showList);
    }

    private void editGroupTags(Share.Group g) {
        LinearLayout body = Ui.column(c);
        body.addView(Ui.text(c, "已有标签（点 ✕ 删除）：", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        LinearLayout chips = Ui.row(c);
        rebuildChips(chips, g.tags);
        body.addView(chips, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(Ui.text(c, "添加标签：", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        body.addView(defaultTagRow(c, g.tags, chips), Ui.margins(c, -1, -2, 0, 4, 0, 6));
        EditText et = new EditText(c);
        et.setHint("输入标签内容");
        et.setTextSize(13);
        et.setTextColor(Ui.TEXT); et.setHintTextColor(Ui.SUB);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setBackground(Ui.round(c, 0xFFFFFFFF, 10));
        et.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        body.addView(et, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(Ui.button(c, "添加标签", true, () -> {
            String s = et.getText().toString().trim();
            if (s.isEmpty()) { Ui.toast(c, "请先输入标签内容"); return; }
            if (g.tags.contains(s)) { Ui.toast(c, "该标签已存在"); return; }
            g.tags.add(s);
            et.setText("");
            rebuildChips(chips, g.tags);
        }), Ui.margins(c, -1, -2, 0, 12, 0, 0));
        body.addView(Ui.button(c, "保存标签", true, () -> {
            commit(); showList();
        }), Ui.margins(c, -1, -2, 0, 12, 0, 0));
        paged("栏目标签", body, this::showList);
    }

    private void showDetail(Share.Group g) {
        LinearLayout body = Ui.column(c);
        if (g.intro != null && !g.intro.isEmpty()) {
            TextView intro = Ui.text(c, g.intro, 13, Ui.SUB);
            intro.setPadding(0, 0, 0, Ui.dp(c, 10));
            body.addView(intro);
        }
        if (!g.tags.isEmpty()) {
            LinearLayout tagLine = Ui.row(c);
            for (String tag : g.tags) {
                tagLine.addView(tagChip(tag, null), Ui.margins(c, -2, -2, 6, 0, 0, 0));
            }
            body.addView(tagLine, Ui.margins(c, -1, -2, 0, 0, 0, 10));
        }
        LinearLayout rows = Ui.column(c);
        for (int i = 0; i < g.cmds.size(); i++) {
            final int at = i;
            Share.Entry e = g.cmds.get(i);
            LinearLayout card = card();
            LinearLayout head = Ui.row(c);
            TextView no = Ui.text(c, (i + 1) + ".  ", 13, Ui.ACCENT);
            no.setMinWidth(Ui.dp(c, 26));
            head.addView(no);
            TextView content = Ui.text(c, e.content == null ? "" : e.content, 13, Ui.TEXT);
            content.setSingleLine(false);
            head.addView(content, Ui.weight());
            for (String tag : e.tags) {
                head.addView(tagChip(tag, null), Ui.margins(c, -2, -2, 6, 0, 0, 0));
            }
            card.addView(head);
            card.addView(actions(
                    small("复制", () -> Ui.copy(c, e.content == null ? "" : e.content, "已复制第 " + (at + 1) + " 条")),
                    small("编辑", () -> editOne(g, at))), Ui.margins(c, -1, -2, 0, 6, 0, 0));
            rows.addView(card, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        }
        body.addView(rows);
        body.addView(Ui.button(c, "编辑整个栏目", true, () -> edit(g)), Ui.margins(c, -1, -2, 0, 6, 0, 0));
        paged(g.name, body, this::showList);
    }

    private EditText field(String value, String tip) {
        EditText e = new EditText(c);
        e.setText(value); e.setHint(tip); e.setTextSize(13);
        e.setTextColor(Ui.TEXT); e.setHintTextColor(Ui.SUB);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setBackground(Ui.round(c, 0xFFFFFFFF, 10));
        e.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        return e;
    }

    private static String value(EditText e) { return e.getText().toString().replace("\n", "").replace("\r", ""); }

    private void editOne(Share.Group g, int at) {
        LinearLayout body = Ui.column(c);
        Share.Entry e = g.cmds.get(at);
        EditText ce = field(e.content == null ? "" : e.content, "指令");
        body.addView(ce, Ui.margins(c, -1, -2, 0, 10, 0, 10));
        body.addView(Ui.text(c, "标签（无上限，可自定义，点 ✕ 删除）", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        LinearLayout chips = Ui.row(c);
        rebuildChips(chips, e.tags);
        body.addView(chips, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(defaultTagRow(c, e.tags, chips), Ui.margins(c, -1, -2, 0, 4, 0, 6));
        EditText et = new EditText(c);
        et.setHint("输入标签内容");
        et.setTextSize(13);
        et.setTextColor(Ui.TEXT); et.setHintTextColor(Ui.SUB);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setBackground(Ui.round(c, 0xFFFFFFFF, 10));
        et.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        body.addView(et, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(actions(
                Ui.button(c, "粘贴", false, () -> ce.getText().insert(Math.max(0, ce.getSelectionEnd()), Ui.paste(c))),
                Ui.button(c, "添加标签", false, () -> {
                    String s = et.getText().toString().trim();
                    if (s.isEmpty()) { Ui.toast(c, "请先输入标签内容"); return; }
                    if (e.tags.contains(s)) { Ui.toast(c, "该标签已存在"); return; }
                    e.tags.add(s);
                    et.setText("");
                    rebuildChips(chips, e.tags);
                }),
                Ui.button(c, "保存", true, () -> {
                    e.content = value(ce).isEmpty() ? null : value(ce);
                    commit(); showDetail(g);
                })), Ui.margins(c, -1, -2, 0, 6, 0, 0));
        paged("编辑第 " + (at + 1) + " 条", body, () -> showDetail(g));
    }

    private void edit(Share.Group g) {
        LinearLayout root = Ui.column(c);
        root.addView(titleBar(g == null ? "新建栏目" : "编辑栏目", this::showList));

        LinearLayout body = Ui.column(c);
        EditText intro = new EditText(c);
        intro.setText(g == null ? "" : (g.intro == null ? "" : g.intro));
        intro.setHint("栏目简介（一句话描述用途）");
        intro.setTextSize(13);
        intro.setTextColor(Ui.TEXT); intro.setHintTextColor(Ui.SUB);
        intro.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        intro.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        intro.setBackground(Ui.round(c, 0xFFFFFFFF, 10));
        intro.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        intro.setMinLines(2);
        body.addView(Ui.text(c, "简介", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        body.addView(intro, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(Ui.text(c, "标签（无上限，可自定义，点 ✕ 删除）", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        LinearLayout gChips = Ui.row(c);
        if (g != null) rebuildChips(gChips, g.tags);
        body.addView(gChips, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        final List<String> tagStore = (g == null) ? new ArrayList<>() : g.tags;
        body.addView(defaultTagRow(c, tagStore, gChips), Ui.margins(c, -1, -2, 0, 4, 0, 6));
        EditText gEt = new EditText(c);
        gEt.setHint("输入标签内容");
        gEt.setTextSize(13);
        gEt.setTextColor(Ui.TEXT); gEt.setHintTextColor(Ui.SUB);
        gEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        gEt.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        gEt.setBackground(Ui.round(c, 0xFFFFFFFF, 10));
        gEt.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        body.addView(gEt, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        TextView gAdd = Ui.button(c, "添加标签", false, () -> {
            String s = gEt.getText().toString().trim();
            if (s.isEmpty()) { Ui.toast(c, "请先输入标签内容"); return; }
            if (tagStore.contains(s)) { Ui.toast(c, "该标签已存在"); return; }
            tagStore.add(s);
            gEt.setText("");
            rebuildChips(gChips, tagStore);
        });
        body.addView(gAdd, Ui.margins(c, -1, -2, 0, 6, 0, 0));
        body.addView(Ui.text(c, "指令内容", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        LinearLayout rows = Ui.column(c);
        final List<EditText> fields = new ArrayList<>();
        List<String> start = new ArrayList<>(g == null ? Collections.singletonList("") : toStrings(g.cmds));
        if (start.isEmpty()) start.add("");
        for (String s : start) addRow(rows, fields, s, fields.size());
        body.addView(rows);

        final ScrollView sv = scroll(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(actions(
                Ui.button(c, "+ 添加一条", false, () -> {
                    addRow(rows, fields, "", fields.size());
                    fields.get(fields.size() - 1).requestFocus();
                    sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
                }),
                Ui.button(c, g == null ? "确定" : "保存", true, () -> {
                    List<String> cmds = new ArrayList<>();
                    for (EditText f : fields) if (!value(f).isEmpty()) cmds.add(value(f));
                    if (cmds.isEmpty()) { Ui.toast(c, "请至少填写一条指令"); return; }
                    askName(g, cmds, value(intro), new ArrayList<>(tagStore), sv);
                })), Ui.margins(c, -1, -2, 0, 6, 0, 0));
        page(root, this::showList);
    }

    private static List<String> toStrings(List<Share.Entry> entries) {
        List<String> out = new ArrayList<>();
        for (Share.Entry e : entries) out.add(e.content == null ? "" : e.content);
        return out;
    }

    private void addRow(LinearLayout rows, List<EditText> fields, String s, int at) {
        LinearLayout row = Ui.row(c);
        TextView no = Ui.text(c, "", 13, Ui.ACCENT);
        no.setMinWidth(Ui.dp(c, 26));
        EditText e = field(s, "输入一条指令");
        TextView paste = small("贴", () -> e.getText().insert(Math.max(0, e.getSelectionEnd()), Ui.paste(c)));
        TextView up = small("↑", () -> {
            int i = fields.indexOf(e);
            if (i <= 0) return;
            fields.remove(i); fields.add(i - 1, e);
            rows.removeViewAt(i); rows.addView(row, i - 1);
            number(rows);
        });
        TextView del = small("✕", () -> {
            fields.remove(e); rows.removeView(row); number(rows);
        });
        del.setTextColor(Ui.DANGER);
        row.addView(no); row.addView(e, Ui.weight());
        for (TextView b : new TextView[]{paste, up, del}) row.addView(b, Ui.margins(c, -2, -2, 3, 0, 0, 0));
        paste.setMinWidth(Ui.dp(c, 30)); up.setMinWidth(Ui.dp(c, 30)); del.setMinWidth(Ui.dp(c, 30));
        fields.add(at, e);
        rows.addView(row, at, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        number(rows);
    }

    private void number(LinearLayout rows) {
        for (int i = 0; i < rows.getChildCount(); i++)
            ((TextView) ((LinearLayout) rows.getChildAt(i)).getChildAt(0)).setText((i + 1) + ".");
    }

    private void askName(Share.Group g, List<String> cmds, String intro, List<String> gtags, View editor) {
        Runnable toEditor = () -> page(editor, this::showList);
        LinearLayout body = Ui.column(c);
        EditText name = field(g == null ? "" : g.name, "请输入栏目名字");
        body.addView(name, Ui.margins(c, -1, -2, 0, 16, 0, 12));
        body.addView(Ui.text(c, "共 " + cmds.size() + " 条指令", 12, Ui.SUB));
        body.addView(Ui.button(c, "保存到仓库", true, () -> {
            String n = value(name).trim();
            if (n.isEmpty()) { Ui.toast(c, "请输入栏目名字"); return; }
            Share.Group target = g;
            if (target == null) { target = new Share.Group(n); groups.add(target); }
            target.name = n;
            target.intro = intro.isEmpty() ? null : intro;
            target.tags.clear(); target.tags.addAll(gtags);
            List<Share.Entry> entries = new ArrayList<>();
            for (String s : cmds) entries.add(new Share.Entry(s));
            target.cmds.clear(); target.cmds.addAll(entries);
            commit(); Ui.toast(c, "已保存"); showList();
        }), Ui.margins(c, -1, -2, 0, 12, 0, 0));
        paged("栏目名字", body, toEditor);
    }

    private void showAdd() {
        LinearLayout body = Ui.column(c);
        body.addView(Ui.button(c, "自己新建栏目", true, () -> edit(null)), Ui.margins(c, -1, -2, 0, 14, 0, 20));
        body.addView(Ui.text(c, "或使用分享码添加", 13, Ui.SUB));
        EditText code = field("", "在这里粘贴分享码");
        code.setMaxLines(4);
        body.addView(code, Ui.margins(c, -1, -2, 0, 8, 0, 8));
        body.addView(actions(
                Ui.button(c, "从剪贴板粘贴", false, () -> code.setText(Ui.paste(c))),
                Ui.button(c, "添加", true, () -> {
                    Share.Group g = Share.decode(code.getText().toString());
                    if (g == null) { Ui.toast(c, "分享码无效或不完整"); return; }
                    groups.add(g); commit(); Ui.toast(c, "已添加：" + g.name); showList();
                })));
        paged("添加栏目", body, this::showList);
    }
}
