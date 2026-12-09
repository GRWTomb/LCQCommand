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

    private int opW = 0;
    /** 编辑（多选）模式 */
    private boolean editing = false;
    private final Set<Share.Group> selected = new HashSet<>();

    // ---- 拖拽排序状态 ----
    /** 正在拖拽的栏目 */
    private Share.Group dragGroup = null;
    /** 正在被拖的那一行 */
    private SwipeRow dragRow = null;
    /** 同时只允许一行滑开，跟 QQ 一样。 */
    private static SwipeRow openRow = null;
    /** 列表容器（所有条目都在里面，用来算命中位置） */
    private LinearLayout listBox = null;
    private ScrollView listScroll = null;
    /** 当前列表的显示顺序（置顶在前），与 listBox 的子视图一一对应 */
    private List<Share.Group> display = new ArrayList<>();
    /** 拖拽开始时每一行的“槽位”顶部 / 高度（含外边距），拖拽过程中不变 */
    private float[] slotTop, slotH, curShift;
    private int dragFrom = -1, dragTo = -1, segLo = 0, segHi = 0;
    private float downRawY, lastRawY;
    private int scrollAtStart;

    /** 关闭所有已滑开的行（点击空白处/悬浮窗隐藏时调用）。 */
    public void closeAllOpen() { resetSwipe(); }

    /** 全局复位左滑状态：悬浮窗隐藏、切换页面、点击空白处都调它。 */
    public static void resetSwipe() {
        SwipeRow r = openRow;
        openRow = null;
        if (r != null) r.close();
    }

    private void beginDrag(Share.Group g, SwipeRow row, float rawY) {
        if (listBox == null || listScroll == null) return;
        int n = listBox.getChildCount();
        if (n != display.size()) return;
        dragGroup = g;
        dragRow = row;
        dragFrom = dragTo = display.indexOf(g);
        downRawY = lastRawY = rawY;
        scrollAtStart = listScroll.getScrollY();
        slotTop = new float[n]; slotH = new float[n]; curShift = new float[n];
        for (int i = 0; i < n; i++) {
            View v = listBox.getChildAt(i);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            slotTop[i] = v.getTop() - lp.topMargin;
            slotH[i] = v.getHeight() + lp.topMargin + lp.bottomMargin;
        }
        // 置顶和非置顶不互相穿插：只在同一分组内排序
        segLo = segHi = dragFrom;
        while (segLo > 0 && display.get(segLo - 1).pinned == g.pinned) segLo--;
        while (segHi < n - 1 && display.get(segHi + 1).pinned == g.pinned) segHi++;
        // 拖拽期间放开裁剪，卡片可以盖到相邻行上；强制收起左滑，四个按钮不会出现
        listBox.setClipChildren(false);
        listBox.setClipToPadding(false);
        closeAllOpen();
        removeCallbacks(autoScroll);
        postOnAnimation(autoScroll);
    }

    /** 手指移动：被拖的卡片跟手，其他栏目实时“挤开”让位。 */
    private void moveDrag(float rawY) {
        if (dragGroup == null) return;
        lastRawY = rawY;
        updateDrag();
    }

    private void updateDrag() {
        if (dragGroup == null || dragRow == null) return;
        float dy = lastRawY - downRawY + (listScroll.getScrollY() - scrollAtStart);
        float minT = slotTop[segLo] - slotTop[dragFrom];
        float maxT = slotTop[segHi] + slotH[segHi] - slotH[dragFrom] - slotTop[dragFrom];
        dy = Math.max(minT, Math.min(maxT, dy));
        dragRow.card().setTranslationY(dy);

        // 用被拖卡片的上/下边缘判断：拖到最顶/最底时一定能命中首/尾位置（行高不同也一样）
        float topEdge = slotTop[dragFrom] + dy, bottomEdge = topEdge + slotH[dragFrom];
        int to = dragFrom;
        for (int j = dragFrom + 1; j <= segHi; j++)
            if (bottomEdge > slotTop[j] + slotH[j] / 2f) to = j;
        for (int j = dragFrom - 1; j >= segLo; j--)
            if (topEdge < slotTop[j] + slotH[j] / 2f) to = j;
        if (to == dragTo) return;
        dragTo = to;
        for (int j = segLo; j <= segHi; j++) {
            if (j == dragFrom) continue;
            float shift = 0;
            if (dragFrom < dragTo && j > dragFrom && j <= dragTo) shift = -slotH[dragFrom];
            else if (dragFrom > dragTo && j >= dragTo && j < dragFrom) shift = slotH[dragFrom];
            if (shift != curShift[j]) {
                curShift[j] = shift;
                listBox.getChildAt(j).animate().translationY(shift).setDuration(160)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
        }
    }

    /** 靠近列表上下边缘时自动滚动，方便拖到很远的位置。 */
    private final Runnable autoScroll = new Runnable() {
        @Override public void run() {
            if (dragGroup == null || listScroll == null) return;
            int[] loc = new int[2];
            listScroll.getLocationOnScreen(loc);
            float top = loc[1], bottom = top + listScroll.getHeight();
            float edge = Ui.dp(c, 60), max = Ui.dp(c, 9);
            float v = 0;
            if (lastRawY < top + edge) v = -max * Math.min(1f, (top + edge - lastRawY) / edge);
            else if (lastRawY > bottom - edge) v = max * Math.min(1f, (lastRawY - (bottom - edge)) / edge);
            if (v != 0) {
                int before = listScroll.getScrollY();
                listScroll.scrollBy(0, Math.round(v));
                if (listScroll.getScrollY() != before) updateDrag();
            }
            postOnAnimation(this);
        }
    };

    /**
     * 松手：被拖的卡片直接吸附到最终槽位（其他行此时已经就位），
     * 吸附结束后在同一帧里把数据和视图顺序一起换好、清掉所有位移 —— 画面上没有任何跳变/刷新。
     */
    private void endDrag() {
        if (dragGroup == null || dragRow == null) return;
        removeCallbacks(autoScroll);
        final SwipeRow row = dragRow;
        final int from = dragFrom, to = dragTo;
        float off = 0;
        if (to > from) for (int j = from + 1; j <= to; j++) off += slotH[j];
        else if (to < from) for (int j = to; j < from; j++) off -= slotH[j];
        final boolean[] done = {false};
        final Runnable finish = () -> {
            if (done[0]) return;
            done[0] = true;
            finishDrag(row, from, to);
        };
        row.card().animate().translationY(off).scaleX(1f).scaleY(1f).setDuration(100)
                .withEndAction(finish).start();
        postDelayed(finish, 220);   // 保险：动画被打断时也要落地
    }

    private void finishDrag(SwipeRow row, int from, int to) {
        Share.Group g = dragGroup;
        dragGroup = null;
        dragRow = null;
        if (listBox == null || g == null) return;
        if (from != to && from >= 0 && to >= 0 && from < display.size() && to < display.size()) {
            List<Share.Group> d = new ArrayList<>(display);
            d.remove(from);
            d.add(to, g);
            // 只重排同一分组的成员，其余栏目在 groups 里的位置不动
            List<Integer> slots = new ArrayList<>();
            for (int i = 0; i < groups.size(); i++) if (groups.get(i).pinned == g.pinned) slots.add(i);
            List<Share.Group> seg = new ArrayList<>();
            for (Share.Group x : d) if (x.pinned == g.pinned) seg.add(x);
            if (slots.size() == seg.size())
                for (int i = 0; i < slots.size(); i++) groups.set(slots.get(i), seg.get(i));
            display = d;
            commit();
        }
        // 同一帧：清位移 + 调整视图顺序，布局结果与吸附位置完全一致
        for (int i = 0; i < listBox.getChildCount(); i++) {
            View v = listBox.getChildAt(i);
            v.animate().cancel();
            v.setTranslationY(0);
        }
        row.resetAfterDrag();
        if (from != to && listBox.indexOfChild(row) == from) {
            listBox.removeViewAt(from);
            listBox.addView(row, to);
        }
        listBox.setClipChildren(false);
        dragFrom = dragTo = -1;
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

    private void page(View v, Runnable onBack) { page(v, onBack, true); }

    // ---- 应用内提示（悬浮窗在后台时系统 Toast 会被拦截，所以自己画） ----
    private TextView tipView;
    private final Runnable tipHide = () -> {
        if (tipView != null) {
            final TextView t = tipView;
            tipView = null;
            t.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                if (t.getParent() == RepoView.this) removeView(t);
            }).start();
        }
    };

    private void notice(String msg) {
        removeCallbacks(tipHide);
        if (tipView != null && tipView.getParent() == this) removeView(tipView);
        TextView t = Ui.text(c, msg, 13, 0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 16), Ui.dp(c, 9), Ui.dp(c, 16), Ui.dp(c, 9));
        t.setBackground(Ui.round(c, 0xE6303A4F, 18));
        t.setElevation(Ui.dp(c, 12));
        tipView = t;
        addView(t, tipLp());
        t.setAlpha(0f);
        t.animate().alpha(1f).setDuration(150).start();
        postDelayed(tipHide, 1800);
    }

    private LayoutParams tipLp() {
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.setMargins(Ui.dp(c, 16), 0, Ui.dp(c, 16), Ui.dp(c, 76));
        return lp;
    }

    private void copyNotice(String text, String tip) {
        // RepoView 自己会显示悬浮提示，因此这里只复制，不再额外弹系统 Toast。
        Ui.copySilent(c, text);
        notice(tip);
    }

    private void page(View v, Runnable onBack, boolean animate) {
        back = onBack;
        removeAllViews();
        if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        addView(v, new LayoutParams(-1, -1));
        if (tipView != null) addView(tipView, tipLp());   // 切页时提示不丢
        if (!animate) return;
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
            private float x0, y0;
            private boolean horizontal;
            private final int touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
            /** 横向为主的手势（左滑）不让 ScrollView 拦截，否则带一点竖向抖动就会让左滑没反应。 */
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = e.getX(); y0 = e.getY(); horizontal = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!horizontal) {
                            float dx = Math.abs(e.getX() - x0), dy = Math.abs(e.getY() - y0);
                            if (dx > touchSlop / 2f && dx > dy) horizontal = true;
                        }
                        if (horizontal) return false;
                        break;
                }
                return super.onInterceptTouchEvent(e);
            }
            @Override public boolean onTouchEvent(MotionEvent e) {
                // 只有点到空白处（没被任何行/按钮消费）才收起左滑
                if (e.getActionMasked() == MotionEvent.ACTION_UP) closeAllOpen();
                return super.onTouchEvent(e);
            }
        };
        s.setClipChildren(false);
        s.setClipToPadding(false);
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
        l.setBackground(Ui.round(c, Ui.FIELD, 12));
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
        t.setBackground(Ui.round(c, Ui.SOFT, 8));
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
        ops.setBackground(Ui.round(c, Ui.CARD, 12));
        int btnW = opW / 4;
        ops.setLayoutParams(new FrameLayout.LayoutParams(opW, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END));
        ops.setTranslationX(0);
        ops.setVisibility(View.INVISIBLE);   // 只有左滑时才显示四个按钮

        addOp(ops, opBtn(g.pinned ? "取消" : "置顶", Ui.TEXT, () -> {
            if (!wrap.isRevealed()) return;      // 没露出就不响应，防止误触
            g.pinned = !g.pinned; commit(); showList(false);
        }), btnW);
        addOp(ops, opBtn("编辑", Ui.ACCENT, () -> {
            if (!wrap.isRevealed()) return;
            edit(g);
        }), btnW);
        addOp(ops, opBtn("分享", 0xFF00ACC1, () -> {
            if (!wrap.isRevealed()) return;
            Share.Group one = new Share.Group(g.name);
            one.pinned = g.pinned; one.intro = g.intro;
            one.tags.addAll(g.tags); one.cmds.addAll(g.cmds);
            copyNotice(Share.encode(one), "「" + g.name + "」分享码已复制");
        }), btnW);
        addOp(ops, opBtn("删除", Ui.DANGER, () -> {
            if (!wrap.isRevealed()) return;
            confirmDelete(g);
        }), btnW);
        wrap.addView(ops);

        // 上层卡片
        final LinearLayout card = card();
        if (editing) card.setPadding(Ui.dp(c, 34), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        if (g.pinned) {
            card.setBackground(Ui.round(c, Ui.CARD, 12));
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
        wrap.bind(card, ops, opW);

        // 轻点进详情 / 多选中勾选；长按不动一会进多选；长按后拖动排序
        wrap.setCallbacks(
                () -> {
                    if (editing) toggleSelect(g);
                    else showDetail(g);
                },
                () -> {
                    if (!editing) {
                        editing = true;
                        selected.clear();
                        selected.add(g);
                        showList(false);
                    }
                },
                (row, y) -> beginDrag(g, row, y),
                y -> moveDrag(y),
                () -> endDrag());

        if (editing) {
            CheckMark mark = new CheckMark(c, selected.contains(g));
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

    /** 拖拽开始时回传自己和手指屏幕 Y。 */
    private interface DragStart { void run(SwipeRow row, float rawY); }

    /** 拖拽移动时回传手指屏幕 Y。 */
    private interface DragMove { void run(float y); }

    /**
     * 单行容器。
     *  DOWN 一律由本行接管；横向位移一超过很小的阈值就立刻跟手左滑（不等待、不被 ScrollView 抢走）。
     *  长按 → 卡片放大（表示选中，可拖动）；放大后手指不动一会 → 直接进入多选（不用松手）；
     *  放大后手指移动 → 拖拽排序（其他栏目实时挤开）。
     *  四个操作按钮只在左滑时可见：静止、拖拽、多选时一律隐藏。
     */
    private static class SwipeRow extends FrameLayout {
        private View card;
        private View ops;
        private int limit;
        private float downX, downY, lastX;
        private boolean swiping, armed, moved, tapped, selectFired;
        private boolean swipeOn = true;
        private final int slop, swipeSlop;
        private VelocityTracker vt;

        private Runnable onTap, onLongSelect, onDragEnd;
        private DragStart onDragStart;
        private DragMove onDragMove;
        private final Handler handler = new Handler(Looper.getMainLooper());

        /** 长按成立：卡片放大，提示“已选中”。 */
        private final Runnable arm = new Runnable() {
            public void run() {
                if (swiping || moved || card == null) return;
                armed = true;
                selectFired = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                pop(true);
                handler.postDelayed(select, 450);
            }
        };
        /** 放大后手指仍然没动：直接进多选，不必松手。 */
        private final Runnable select = new Runnable() {
            public void run() {
                if (!armed || moved || swiping) return;
                selectFired = true;
                if (onLongSelect != null) onLongSelect.run();
            }
        };

        SwipeRow(Context cx) {
            super(cx);
            slop = ViewConfiguration.get(cx).getScaledTouchSlop();
            swipeSlop = Math.max(Ui.dp(cx, 3), slop / 2);
            setClipChildren(true);
            setClipToPadding(true);
        }

        void bind(View card, View ops, int limit) { this.card = card; this.ops = ops; this.limit = limit; }

        View card() { return card; }

        void setCallbacks(Runnable onTap, Runnable onLongSelect,
                          DragStart onDragStart, DragMove onDragMove, Runnable onDragEnd) {
            this.onTap = onTap;
            this.onLongSelect = onLongSelect;
            this.onDragStart = onDragStart;
            this.onDragMove = onDragMove;
            this.onDragEnd = onDragEnd;
        }

        /** 多选模式下关掉左滑，只保留点击勾选和拖拽排序。 */
        void setSwipeEnabled(boolean on) { this.swipeOn = on; }

        boolean isOpen() { return card != null && card.getTranslationX() <= -limit * 0.4f; }

        /** 按钮已经露出足够多，可以点。 */
        boolean isRevealed() { return card != null && card.getTranslationX() <= -limit * 0.2f; }

        private void showOps(boolean show) {
            if (ops != null) ops.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        }

        /** 放大/还原。放大时盖住相邻行并允许超出自身边界。 */
        private void pop(boolean up) {
            if (card == null) return;
            float d = getResources().getDisplayMetrics().density;
            card.animate().scaleX(up ? 1.05f : 1f).scaleY(up ? 1.05f : 1f).setDuration(120).start();
            card.setElevation(up ? d * 10 : 0);
            setTranslationZ(up ? d * 6 : 0);
            setClipChildren(!up);
            setClipToPadding(!up);
        }

        /** 拖拽结束后由外部在同一帧里调用：一切回到静止状态。 */
        void resetAfterDrag() {
            if (card != null) {
                card.animate().cancel();
                card.setTranslationX(0);
                card.setTranslationY(0);
                card.setScaleX(1f);
                card.setScaleY(1f);
                card.setElevation(0);
            }
            showOps(false);
            setTranslationZ(0);
            setClipChildren(true);
            setClipToPadding(true);
        }

        void close() {
            if (card == null) return;
            card.animate().translationX(0).setDuration(140).withEndAction(() -> {
                if (card.getTranslationX() >= 0) showOps(false);
            }).start();
            if (openRow == this) openRow = null;
        }

        /** 滑开时挤掉上一个已滑开的行。 */
        void claimOpen() {
            if (openRow != null && openRow != this) openRow.close();
            openRow = this;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            // 不夺权：让「已滑开时露出的四个按钮」或卡片自己先拿到 DOWN。
            if (card == null) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                // 点别的行时，先把上一个滑开的行收起（同时只允许一行）
                if (openRow != null && openRow != this) { SwipeRow r = openRow; openRow = null; r.close(); }
            }
            return false;
        }

        private void recycle() {
            if (vt != null) { vt.recycle(); vt = null; }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (card == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    card.animate().cancel();     // 上一次的回弹动画会盖掉手指位移，必须先停
                    recycle();
                    vt = VelocityTracker.obtain();
                    vt.addMovement(e);
                    downX = lastX = e.getRawX();
                    downY = e.getRawY();
                    swiping = moved = armed = selectFired = false;
                    tapped = true;
                    handler.removeCallbacks(arm);
                    handler.removeCallbacks(select);
                    handler.postDelayed(arm, 380);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (vt != null) vt.addMovement(e);
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) tapped = false;

                    if (moved) {
                        if (onDragMove != null) onDragMove.run(e.getRawY());
                        return true;
                    }
                    if (swiping) {
                        float nx = Math.max(-limit, Math.min(0, card.getTranslationX() + (e.getRawX() - lastX)));
                        card.setTranslationX(nx);
                        showOps(nx < 0);
                        lastX = e.getRawX();
                        return true;
                    }
                    // 长按已成立 + 移动 → 拖拽排序
                    if (armed) {
                        if (Math.abs(dy) > slop || Math.abs(dx) > slop) {
                            moved = true;
                            handler.removeCallbacks(select);
                            card.animate().cancel();
                            card.setTranslationX(0);
                            showOps(false);
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                            if (onDragStart != null) onDragStart.run(this, downY);
                            if (onDragMove != null) onDragMove.run(e.getRawY());
                        }
                        return true;
                    }
                    // 横向为主 → 立刻左滑（阈值很小，响应即时）
                    if (Math.abs(dx) > swipeSlop && Math.abs(dx) > Math.abs(dy)) {
                        handler.removeCallbacks(arm);
                        if (swipeOn) {
                            swiping = true;
                            card.animate().cancel();
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                            float nx = Math.max(-limit, Math.min(0, card.getTranslationX() + (e.getRawX() - lastX)));
                            card.setTranslationX(nx);
                            showOps(nx < 0);
                            lastX = e.getRawX();
                        }
                        return true;
                    }
                    // 竖直移动但没长按 → 放手让外层 ScrollView 滚
                    if (Math.abs(dy) > slop) {
                        handler.removeCallbacks(arm);
                        return false;
                    }
                    lastX = e.getRawX();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                    handler.removeCallbacks(arm);
                    handler.removeCallbacks(select);
                    float vx = 0;
                    if (vt != null) { vt.addMovement(e); vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); }
                    recycle();
                    if (moved) {
                        // 先复位手势状态，再交给外部收尾（卡片吸附 + 同帧换位）
                        moved = false; armed = false; swiping = false;
                        if (onDragEnd != null) onDragEnd.run();
                        return true;
                    } else if (swiping) {
                        swiping = false;
                        boolean open = card.getTranslationX() < -limit / 2f;
                        if (vx < -800) open = true;          // 快速左甩直接打开
                        else if (vx > 800) open = false;     // 快速右甩直接收起
                        if (!up) open = card.getTranslationX() < -limit / 2f;
                        showOps(true);
                        card.animate().translationX(open ? -limit : 0).setDuration(140).withEndAction(() -> {
                            if (card.getTranslationX() >= 0) showOps(false);
                        }).start();
                        if (open) claimOpen();
                        else if (openRow == this) openRow = null;
                        return true;
                    } else if (armed) {
                        armed = false;
                        if (!selectFired) {
                            pop(false);
                            // 长按后没动、也没等到自动进多选就松手：照样进多选
                            if (up && onLongSelect != null) handler.post(onLongSelect);
                        }
                        return true;
                    } else if (tapped && up) {
                        if (onTap != null) handler.post(onTap);
                        return true;
                    }
                    armed = moved = swiping = tapped = false;
                    return true;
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
        showList(false);
    }

    /** 编辑模式的勾选圆圈。 */
    private static class CheckMark extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final boolean on;
        CheckMark(Context cx, boolean on) { super(cx); this.on = on; }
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

    private void showList() { showList(true); }

    /** animate=false：原地刷新（多选勾选、进出多选、置顶），不做淡入动画并保持滚动位置。 */
    private void showList(boolean animate) {
        final int keepY = (!animate && listScroll != null) ? listScroll.getScrollY() : 0;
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
                editing = false; selected.clear(); showList(false);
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
                        showList(false);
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
        display = sorted;
        for (Share.Group g : sorted) {
            View item = makeGroupItem(g, groups.indexOf(g));
            item.setTag(g);
            listBox.addView(item, Ui.margins(c, -1, -2, 8, 1, 8, 1));
        }
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.addView(listBox);
        body.setPadding(0, 0, 0, Ui.dp(c, editing ? 20 : 88));
        final ScrollView sv = scroll(body);
        listScroll = sv;
        root.addView(sv, new LayoutParams(-1, -1));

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
            showList(false);
        } : null, animate);
        if (keepY > 0) sv.post(() -> sv.scrollTo(0, keepY));
    }

    private void deleteSelected() {
        if (selected.isEmpty()) { notice("请先选择要删除的栏目"); return; }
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
                    small("复制", () -> copyNotice(e.content == null ? "" : e.content, "已复制第 " + (at + 1) + " 条")),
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
        e.setBackground(Ui.round(c, Ui.FIELD, 10));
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
        et.setBackground(Ui.round(c, Ui.FIELD, 10));
        et.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        body.addView(et, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(actions(
                Ui.button(c, "粘贴", false, () -> ce.getText().insert(Math.max(0, ce.getSelectionEnd()), Ui.paste(c))),
                Ui.button(c, "添加标签", false, () -> {
                    String s = et.getText().toString().trim();
                    if (s.isEmpty()) { notice("请先输入标签内容"); return; }
                    if (e.tags.contains(s)) { notice("该标签已存在"); return; }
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
        intro.setBackground(Ui.round(c, Ui.FIELD, 10));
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
        gEt.setBackground(Ui.round(c, Ui.FIELD, 10));
        gEt.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        body.addView(gEt, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        TextView gAdd = Ui.button(c, "添加标签", false, () -> {
            String s = gEt.getText().toString().trim();
            if (s.isEmpty()) { notice("请先输入标签内容"); return; }
            if (tagStore.contains(s)) { notice("该标签已存在"); return; }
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
                    if (cmds.isEmpty()) { notice("请至少填写一条指令"); return; }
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
            if (n.isEmpty()) { notice("请输入栏目名字"); return; }
            Share.Group target = g;
            if (target == null) { target = new Share.Group(n); groups.add(target); }
            target.name = n;
            target.intro = intro.isEmpty() ? null : intro;
            target.tags.clear(); target.tags.addAll(gtags);
            target.cmds.clear(); target.cmds.addAll(entries);
            commit(); notice("已保存"); showList();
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
                    if (g == null) { notice("分享码无效或不完整"); return; }
                    groups.add(g); commit(); notice("已添加：" + g.name); showList();
                })));
        paged("添加栏目", body, this::showList);
    }
}
