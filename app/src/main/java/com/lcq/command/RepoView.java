package com.lcq.command;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.util.*;

public class RepoView extends FrameLayout {
    private final Context c;
    private final List<Share.Group> groups;
    private Runnable back;
    private static final String[] DEFAULT_TAGS = {"输入框", "命令方块"};
    /** 多选勾选标记视图 ID */
    private static final int MARK_VIEW_ID = android.view.View.generateViewId();

    private int opW = 0;
    /** 编辑（多选）模式 */
    private boolean editing = false;
    private final Set<Share.Group> selected = new HashSet<>();

    // ---- 拖拽排序状态 ----
    /** 正在拖拽的栏目 */
    private Share.Group dragGroup = null;
    /** 正在被拖的那一行 */
    private View dragRow = null;
    /** 同时只允许一行滑开，跟 QQ 一样。 */
    private static SwipeRow openRow = null;
    /** 列表容器（所有条目都在里面，用来算命中位置） */
    private LinearLayout listBox = null;
    /** 拖拽过程中算出的目标下标，松手时才真正移动 */
    private int dragTo = -1;

    /** 关闭所有已滑开的行（点击空白处/悬浮窗隐藏时调用）。 */
    public void closeAllOpen() { resetSwipe(); }

    /** 全局复位左滑状态：悬浮窗隐藏、切换页面、点击空白处都调它。 */
    public static void resetSwipe() {
        SwipeRow r = openRow;
        openRow = null;
        if (r != null) r.close();
    }

    private void beginDrag(Share.Group g, View row) {
        dragGroup = g;
        dragRow = row;
        dragTo = groups.indexOf(g);
        // 拖拽期间放开裁剪，卡片可以盖到相邻行上
        if (listBox != null) {
            listBox.setClipChildren(false);
            listBox.setClipToPadding(false);
        }
        // 拖拽期间强制关闭左滑，避免四个按钮弹出
        closeAllOpen();
        if (row instanceof SwipeRow) ((SwipeRow) row).cancelSwipeImmediately();
    }

    /**
     * 手指移动：按行中心点判断落点，记录目标下标，不动列表视图
     * （在触摸派发中直接 removeView/addView 容易导致崩溃，列表顺序在 endDrag 时再调整）。
     */
    private void moveDrag(float rawY) {
        if (dragGroup == null || listBox == null) return;
        int best = -1;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < listBox.getChildCount(); i++) {
            View row = listBox.getChildAt(i);
            if (row == null || row == dragRow) continue;
            if (!(row.getTag() instanceof Share.Group)) continue;
            int[] loc = new int[2];
            row.getLocationOnScreen(loc);
            float center = loc[1] + row.getHeight() / 2f;
            float d = Math.abs(rawY - center);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        if (best < 0) return;
        Share.Group target = (Share.Group) listBox.getChildAt(best).getTag();
        if (target == null || target == dragGroup) return;
        if (target.pinned != dragGroup.pinned) return;   // 不跨置顶分组
        int to = groups.indexOf(target);
        if (to >= 0) dragTo = to;
    }

    /** 松手：把栏目移动到目标位置并保持列表顺序，延后一帧重建列表。 */
    private void endDrag() {
        if (dragGroup != null && dragTo >= 0) {
            int from = groups.indexOf(dragGroup);
            if (from >= 0 && from != dragTo) {
                groups.remove(from);
                int to = Math.max(0, Math.min(dragTo, groups.size()));
                groups.add(to, dragGroup);
                commit();
            }
        }
        dragGroup = null;
        dragRow = null;
        dragTo = -1;
        if (listBox != null) {
            listBox.setClipChildren(true);
            listBox.setClipToPadding(true);
        }
        // 不能在触摸派发过程中重建列表，延后一帧执行
        post(this::showList);
    }


    public RepoView(Context context) {
        super(context);
        c = context;
        opW = Ui.dp(c, 176);
        groups = Store.load(c);
        showList();
    }

    public boolean goBack() {
        if (back == null) return false;
        back.run(); return true;
    }

    private void page(View v, Runnable onBack) {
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
        ScrollView s = new ScrollView(c) {
            @Override public boolean onTouchEvent(MotionEvent e) {
                // 只有点到空白处（没被任何行/按钮消费）才收起左滑
                if (e.getActionMasked() == MotionEvent.ACTION_UP) closeAllOpen();
                return super.onTouchEvent(e);
            }
        };
        s.setClipChildren(false);
        s.addView(v);
        return s;
    }

    private void paged(String title, View content, Runnable onBack) {
        LinearLayout root = Ui.column(c);
        root.addView(titleBar(title, onBack));
        root.addView(scroll(content), new LinearLayout.LayoutParams(-1, 0, 1f));
        page(root, onBack);
    }

    private LinearLayout card() {
        LinearLayout l = Ui.column(c);
        l.setBackground(Ui.round(c, 0xFFFFFFFF, 12));
        l.setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6));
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


    /** 单个栏目项：紧凑卡片 + 左滑露出操作 + 长按进多选 + 轻点进详情。 */
    private View makeGroupItem(final Share.Group g, final int index) {
        final SwipeRow wrap = new SwipeRow(c);

        // 底层操作条（右对齐，被上层卡片盖住；卡片左移时露出）
        final LinearLayout ops = new LinearLayout(c);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        ops.setGravity(Gravity.CENTER_VERTICAL);
        ops.setBackground(Ui.round(c, 0xFFF0F3F8, 12));
        int btnW = opW / 4;
        ops.setLayoutParams(new FrameLayout.LayoutParams(opW, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END));
        ops.setTranslationX(0);

        addOp(ops, opBtn(g.pinned ? "取消" : "置顶", Ui.TEXT, () -> {
            if (!wrap.isOpen()) return;          // 没滑开就不响应，防止卡片边缘误触
            g.pinned = !g.pinned; commit(); showList();
        }), btnW);
        addOp(ops, opBtn("编辑", Ui.ACCENT, () -> {
            if (!wrap.isOpen()) return;
            edit(g);
        }), btnW);
        addOp(ops, opBtn("分享", 0xFF00ACC1, () -> {
            if (!wrap.isOpen()) return;
            Share.Group one = new Share.Group(g.name);
            one.pinned = g.pinned; one.intro = g.intro;
            one.tags.addAll(g.tags); one.cmds.addAll(g.cmds);
            Ui.copy(c, Share.encode(one), "「" + g.name + "」分享码已复制，发给朋友即可添加");
        }), btnW);
        addOp(ops, opBtn("删除", Ui.DANGER, () -> {
            if (!wrap.isOpen()) return;
            confirmDelete(g);
        }), btnW);
        wrap.addView(ops);

        // 上层卡片
        final LinearLayout card = card();
        if (editing) card.setPadding(Ui.dp(c, 34), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        if (g.pinned) {
            card.setBackground(Ui.round(c, 0xFFF5F9FF, 12));
            View bar = new View(c);
            bar.setBackgroundColor(Ui.ACCENT);
            card.addView(bar, 0, new LinearLayout.LayoutParams(Ui.dp(c, 3), -1));
        }

        LinearLayout top = Ui.row(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        if (g.pinned) {
            TextView pinMark = Ui.text(c, "📌", 11, Ui.ACCENT);
            pinMark.setPadding(0, 0, Ui.dp(c, 4), 0);
            top.addView(pinMark);
        }
        TextView name = Ui.text(c, g.name, 14, Ui.TEXT);
        name.setSingleLine(true);
        top.addView(name, Ui.weight());
        top.addView(Ui.text(c, g.cmds.size() + " 条", 11, Ui.SUB));
        card.addView(top);

        if (!g.tags.isEmpty()) {
            LinearLayout tagLine = Ui.row(c);
            int show = Math.min(3, g.tags.size());
            for (int i = 0; i < show; i++)
                tagLine.addView(tagChip(g.tags.get(i), null), Ui.margins(c, -2, -2, 0, 0, 5, 0));
            if (g.tags.size() > show) tagLine.addView(Ui.text(c, "+" + (g.tags.size() - show), 10, Ui.SUB));
            card.addView(tagLine, Ui.margins(c, -1, -2, 0, 4, 0, 0));
        }

        card.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        // 已滑开时点卡片本体 → 只收起，不触发详情
        card.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && wrap.isOpen()) {
                wrap.close();
                openRow = null;
                return true;
            }
            return false;
        });
        wrap.addView(card);
        wrap.bind(card, opW);

        // 轻点进详情 / 多选中勾选；长按松手进多选；长按拖动排序
        wrap.setCallbacks(
                () -> {
                    if (editing) toggleSelect(g);
                    else showDetail(g);
                },
                () -> {
                    if (!editing) {
                        enterMultiSelect(g);
                    }
                },
                row -> beginDrag(g, row),
                y -> moveDrag(y),
                () -> endDrag());

        if (editing) {
            CheckMark mark = new CheckMark(c, selected.contains(g));
            mark.setId(MARK_VIEW_ID);
            FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22),
                    Gravity.LEFT | Gravity.CENTER_VERTICAL);
            mlp.setMargins(Ui.dp(c, 6), 0, 0, 0);
            mark.setLayoutParams(mlp);
            wrap.addView(mark);
            wrap.setSwipeEnabled(false);   // 多选模式关掉左滑，只保留点击勾选和拖拽
        }

        // 行间距压到 2dp，卡片更紧凑
        FrameLayout.LayoutParams wrapLp = new FrameLayout.LayoutParams(-1, -2);
        wrapLp.setMargins(Ui.dp(c, 8), Ui.dp(c, 1), Ui.dp(c, 8), Ui.dp(c, 1));
        wrap.setLayoutParams(wrapLp);
        return wrap;
    }

    /** 拖拽开始时回传自己，便于记录偏移。 */
    private interface DragStart { void run(SwipeRow row); }

    /** 拖拽移动时回传手指屏幕 Y。 */
    private interface DragMove { void run(float y); }

    /**
     * 单行容器。
     *  未滑开：DOWN 直接拦截，触摸全归本行，不给下层按钮误触机会。
     *  已滑开：DOWN 不拦截，交给露出的按钮（点卡片区域则收起）。
     *  长按松手 → 多选；长按后移动 → 拖拽排序；横滑 → 露出按钮。
     */
    private static class SwipeRow extends FrameLayout {
        private View card;
        private View opsBar;
        private int limit;
        private float downX, downY, lastX;
        private boolean swiping, armed, moved, tapped;
        private boolean swipeOn = true;
        private int slop;

        private Runnable onTap, onLongSelect, onDragEnd;
        private DragStart onDragStart;
        private DragMove onDragMove;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Runnable arm = new Runnable() {
            public void run() {
                if (swiping || moved || card == null) return;
                armed = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                // 长按触发：卡片稍微放大，表示已选中，便于用户感知
                card.animate().scaleX(1.03f).scaleY(1.03f).setDuration(100).start();
                card.setElevation(getResources().getDisplayMetrics().density * 6);
            }
        };

        SwipeRow(Context cx) {
            super(cx);
            slop = ViewConfiguration.get(cx).getScaledTouchSlop();
            setClipChildren(true);
            setClipToPadding(true);
        }

        void bind(View card, int limit) { this.card = card; this.limit = limit; }

        void setCallbacks(Runnable onTap, Runnable onLongSelect,
                          DragStart onDragStart, DragMove onDragMove, Runnable onDragEnd) {
            this.onTap = onTap;
            this.onLongSelect = onLongSelect;
            this.onDragStart = onDragStart;
            this.onDragMove = onDragMove;
            this.onDragEnd = onDragEnd;
        }

        /** 多选模式下关掉左滑，只保留拖拽排序。 */
        void setSwipeEnabled(boolean on) { this.swipeOn = on; }

        boolean isOpen() { return card != null && card.getTranslationX() <= -limit * 0.4f; }

        void close() {
            if (card == null) return;
            card.animate().translationX(0).setDuration(140).start();
            if (openRow == this) openRow = null;
        }

        /** 立即取消左滑（不带动画），拖拽开始时调用，避免四个按钮弹出。 */
        void cancelSwipeImmediately() {
            if (card == null) return;
            card.setTranslationX(0);
            if (openRow == this) openRow = null;
        }

        /** 滑开时挤掉上一个已滑开的行。 */
        void claimOpen() {
            if (openRow != null && openRow != this) openRow.close();
            openRow = this;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            // 不夺权：让「已滑开时露出的四个按钮」或卡片自己先拿到 DOWN。
            // 只有真正的左滑/拖拽才在 onTouchEvent 里 requestDisallowIntercept 锁住父容器。
            if (card == null) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                // 点别的行时，先把上一个滑开的行收起（同时只允许一行）
                if (openRow != null && openRow != this) { SwipeRow r = openRow; openRow = null; r.close(); }
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (card == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = lastX = e.getRawX();
                    downY = e.getRawY();
                    swiping = moved = armed = false;
                    tapped = true;
                    handler.removeCallbacks(arm);
                    handler.postDelayed(arm, 420);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) tapped = false;

                    if (moved) {
                        card.setTranslationY(dy);
                        if (onDragMove != null) onDragMove.run(e.getRawY());
                        return true;
                    }
                    // 长按已触发 + 移动 → 拖拽排序（拖拽时彻底关掉左滑，四个按钮不弹出）
                    if (armed && (Math.abs(dy) > slop || Math.abs(dx) > slop)) {
                        moved = true;
                        swiping = false;
                        handler.removeCallbacks(arm);
                        card.setTranslationX(0);
                        setClipChildren(false);
                        setClipToPadding(false);
                        card.animate().scaleX(1.02f).scaleY(1.02f).setDuration(90).start();
                        card.setElevation(getResources().getDisplayMetrics().density * 8);
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        if (onDragStart != null) onDragStart.run(this);
                        card.setTranslationY(dy);
                        if (onDragMove != null) onDragMove.run(e.getRawY());
                        return true;
                    }
                    // 横滑 → 左滑（多选模式下禁用）
                    if (swipeOn && !armed && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        handler.removeCallbacks(arm);
                        swiping = true;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        card.setTranslationX(Math.max(-limit, Math.min(0,
                                card.getTranslationX() + (e.getRawX() - lastX))));
                        lastX = e.getRawX();
                        return true;
                    }
                    // 竖直移动但没长按 → 放手让外层 ScrollView 滚
                    if (Math.abs(dy) > slop && !armed) {
                        handler.removeCallbacks(arm);
                        return false;
                    }
                    lastX = e.getRawX();
                    return false;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    handler.removeCallbacks(arm);
                    if (moved) {
                        // 先复位手势状态，再重建列表：避免重建过程中回调又进本分支
                        moved = false;
                        armed = false;
                        swiping = false;
                        card.animate().translationY(0).scaleX(1f).scaleY(1f).setDuration(160).start();
                        card.setElevation(0);
                        setClipChildren(true);
                        setClipToPadding(true);
                        if (onDragEnd != null) onDragEnd.run();
                        return true;
                    } else if (swiping) {
                        boolean open = card.getTranslationX() < -limit / 2f;
                        card.animate().translationX(open ? -limit : 0).setDuration(140).start();
                        if (open) claimOpen();
                        else if (openRow == this) openRow = null;
                        return true;
                    } else if (armed) {
                        armed = false;
                        // 恢复卡片缩放，避免长按放大残留
                        card.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                        card.setElevation(0);
                        // 延后一帧：showList 会移除视图，不能在触摸派发里重建
                        if (onLongSelect != null) handler.post(onLongSelect);
                        return true;
                    } else if (tapped && e.getActionMasked() == MotionEvent.ACTION_UP) {
                        if (onTap != null) handler.post(onTap);
                        return true;
                    }
                    armed = moved = swiping = tapped = false;
                    return false;
                }
            }
            return true;
        }
    }

    private TextView opBtn(String text, int color, Runnable action) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        Ui.press(t, action);
        return t;
    }

    private void addOp(LinearLayout ops, TextView v, int w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, FrameLayout.LayoutParams.MATCH_PARENT, 1f);
        lp.setMargins(Ui.dp(c, 1), Ui.dp(c, 3), Ui.dp(c, 1), Ui.dp(c, 3));
        ops.addView(v, lp);
    }

    private void toggleSelect(Share.Group g) {
        if (selected.contains(g)) selected.remove(g);
        else selected.add(g);
        updateSelectionMarks();
    }

    /** 原位进入多选模式，不刷新整个页面。 */
    private void enterMultiSelect(Share.Group g) {
        editing = true;
        selected.clear();
        selected.add(g);
        updateSelectionMarks();
    }

    /** 只更新勾选状态标记，不重建列表。 */
    private void updateSelectionMarks() {
        if (listBox == null) return;
        for (int i = 0; i < listBox.getChildCount(); i++) {
            View row = listBox.getChildAt(i);
            if (!(row instanceof SwipeRow)) continue;
            SwipeRow wrap = (SwipeRow) row;
            Object tag = row.getTag();
            if (!(tag instanceof Share.Group)) continue;
            Share.Group gg = (Share.Group) tag;
            View mark = wrap.findViewById(MARK_VIEW_ID);
            if (mark == null) {
                mark = new CheckMark(c, selected.contains(gg));
                mark.setId(MARK_VIEW_ID);
                FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22),
                        Gravity.LEFT | Gravity.CENTER_VERTICAL);
                mlp.setMargins(Ui.dp(c, 6), 0, 0, 0);
                wrap.addView(mark);
            }
            ((CheckMark) mark).setChecked(selected.contains(gg));
        }
    }

    /** 编辑模式的勾选圆圈。 */
    private static class CheckMark extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private boolean on;
        CheckMark(Context cx, boolean on) { super(cx); this.on = on; }
        void setChecked(boolean on) { this.on = on; invalidate(); }
        @Override protected void onDraw(android.graphics.Canvas cv) {
            float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) - 2;
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(on ? Ui.ACCENT : 0xFFFFFFFF);
            cv.drawCircle(x, y, r, p);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(2 * getResources().getDisplayMetrics().density);
            p.setColor(on ? Ui.ACCENT : 0xFFC7D3E6);
            cv.drawCircle(x, y, r - 1, p);
            if (on) {
                p.setColor(0xFFFFFFFF);
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                android.graphics.Path path = new android.graphics.Path();
                path.moveTo(x - r * 0.42f, y + r * 0.02f);
                path.lineTo(x - r * 0.08f, y + r * 0.36f);
                path.lineTo(x + r * 0.46f, y - r * 0.32f);
                cv.drawPath(path, p);
            }
        }
    }

    private void showList() {
        openRow = null;   // 列表重建后旧的滑开行已销毁
        FrameLayout root = new FrameLayout(c);
        // 点任意空白处 / 别的行 → 收起已滑开的行（返回 false 不影响子视图点击）
        root.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && openRow != null) {
                SwipeRow r = openRow;
                int[] loc = new int[2];
                r.getLocationOnScreen(loc);
                boolean inside = e.getRawX() >= loc[0] && e.getRawX() <= loc[0] + r.getWidth()
                        && e.getRawY() >= loc[1] && e.getRawY() <= loc[1] + r.getHeight();
                if (!inside) { r.close(); openRow = null; }
            }
            return false;
        });
        LinearLayout body = Ui.column(c);

        if (editing) {
            // 多选模式顶栏：左侧退出（简笔画×）/ 中间计数 / 右侧删除
            LinearLayout bar = Ui.row(c);
            TextView exit = Ui.button(c, "×", true, () -> {
                editing = false; selected.clear(); showList();
            });
            exit.setTextSize(20);
            exit.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4));
            bar.addView(exit);
            TextView count = Ui.text(c, "已选 " + selected.size() + " 个", 13, Ui.SUB);
            count.setGravity(Gravity.CENTER);
            bar.addView(count, Ui.weight());
            TextView all = Ui.button(c,
                    selected.size() == groups.size() ? "取消全选" : "全选", false, () -> {
                        if (selected.size() == groups.size()) selected.clear();
                        else { selected.clear(); selected.addAll(groups); }
                        showList();
                    });
            bar.addView(all, Ui.margins(c, -2, -2, 0, 0, 6, 0));
            TextView del = Ui.button(c, "删除", true, this::deleteSelected);
            del.setBackground(Ui.round(c, Ui.DANGER, 12));
            bar.addView(del);
            body.addView(bar, Ui.margins(c, -1, -2, 0, 0, 0, 8));
        } else {
            LinearLayout bar = Ui.row(c);
            bar.addView(Ui.text(c, "指令仓库", 16, Ui.TEXT), Ui.weight());
            body.addView(bar, Ui.margins(c, -1, -2, 0, 0, 0, 4));
        }

        List<Share.Group> sorted = new ArrayList<>();
        for (Share.Group g : groups) if (g.pinned) sorted.add(g);
        for (Share.Group g : groups) if (!g.pinned) sorted.add(g);

        // 条目容器：拖拽时按它计算命中行
        listBox = Ui.column(c);
        listBox.setClipChildren(false);
        listBox.setClipToPadding(false);

        if (sorted.isEmpty()) {
            listBox.addView(Ui.text(c, "还没有栏目，点右下角 + 添加", 13, Ui.SUB),
                    Ui.margins(c, -1, -2, 0, 20, 0, 0));
        }
        for (Share.Group g : sorted) {
            View item = makeGroupItem(g, groups.indexOf(g));
            item.setTag(g);
            listBox.addView(item);
        }
        body.addView(listBox);
        body.setPadding(0, 0, 0, Ui.dp(c, editing ? 20 : 88));
        root.addView(scroll(body), new LayoutParams(-1, -1));

        if (!editing) {
            TextView plus = Ui.button(c, "+", true, this::showAdd);
            plus.setTextSize(24);
            plus.setPadding(0, 0, 0, Ui.dp(c, 3));
            plus.setBackground(Ui.round(c, Ui.ACCENT, 26));
            LayoutParams p = new LayoutParams(Ui.dp(c, 52), Ui.dp(c, 52), Gravity.BOTTOM | Gravity.RIGHT);
            p.setMargins(0, 0, Ui.dp(c, 12), Ui.dp(c, 12));
            root.addView(plus, p);
        }
        page(root, editing ? () -> {
            editing = false;
            selected.clear();
            showList();
        } : null);
    }

    private void deleteSelected() {
        if (selected.isEmpty()) { Ui.toast(c, "请先选择要删除的栏目"); return; }
        final List<Share.Group> targets = new ArrayList<>(selected);
        LinearLayout body = Ui.column(c);
        body.addView(Ui.text(c, "确定删除选中的 " + targets.size() + " 个栏目吗？删除后无法恢复。",
                14, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 16));
        TextView ok = Ui.button(c, "确认删除", true, () -> {
            groups.removeAll(targets);
            selected.clear();
            editing = false;
            commit();
            showList();
        });
        ok.setBackground(Ui.round(c, Ui.DANGER, 12));
        body.addView(ok, Ui.lp(-1, -2));
        page(body, () -> { editing = true; showList(); });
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
        body.addView(Ui.text(c, "标签", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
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
        body.addView(Ui.text(c, "标签", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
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
                    List<Share.Entry> entries = new ArrayList<>();
                    for (int i = 0; i < fields.size(); i++) {
                        String s = value(fields.get(i));
                        if (s.isEmpty()) continue;
                        Share.Entry e = new Share.Entry(s);
                        List<Share.Entry> old = g == null ? Collections.emptyList() : g.cmds;
                        if (i < old.size()) e.tags.addAll(old.get(i).tags);
                        cmds.add(s);
                        entries.add(e);
                    }
                    if (cmds.isEmpty()) { Ui.toast(c, "请至少填写一条指令"); return; }
                    askName(g, entries, value(intro), new ArrayList<>(tagStore), sv);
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
        TextView del = small("✕", () -> {
            fields.remove(e); rows.removeView(row); number(rows);
        });
        del.setTextColor(Ui.DANGER);
        row.addView(no); row.addView(e, Ui.weight());
        for (TextView b : new TextView[]{paste, del}) row.addView(b, Ui.margins(c, -2, -2, 3, 0, 0, 0));
        paste.setMinWidth(Ui.dp(c, 30)); del.setMinWidth(Ui.dp(c, 30));
        fields.add(at, e);
        rows.addView(row, at, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        number(rows);
    }

    private void number(LinearLayout rows) {
        for (int i = 0; i < rows.getChildCount(); i++)
            ((TextView) ((LinearLayout) rows.getChildAt(i)).getChildAt(0)).setText((i + 1) + ".");
    }

    private void askName(Share.Group g, List<Share.Entry> entries, String intro, List<String> gtags, View editor) {
        Runnable toEditor = () -> page(editor, this::showList);
        LinearLayout body = Ui.column(c);
        EditText name = field(g == null ? "" : g.name, "请输入栏目名字");
        body.addView(name, Ui.margins(c, -1, -2, 0, 16, 0, 12));
        body.addView(Ui.text(c, "共 " + entries.size() + " 条指令", 12, Ui.SUB));
        body.addView(Ui.button(c, "保存到仓库", true, () -> {
            String n = value(name).trim();
            if (n.isEmpty()) { Ui.toast(c, "请输入栏目名字"); return; }
            Share.Group target = g;
            if (target == null) { target = new Share.Group(n); groups.add(target); }
            target.name = n;
            target.intro = intro.isEmpty() ? null : intro;
            target.tags.clear(); target.tags.addAll(gtags);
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
