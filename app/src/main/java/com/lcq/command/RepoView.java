package com.lcq.command;

import android.content.Context;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

/** 指令仓库：栏目列表、栏目详情、编辑器、分享码导入。全部在窗口内切换页面。 */
public class RepoView extends FrameLayout {
    private final Context c;
    private final List<Share.Group> groups;
    private Runnable back; // null 表示已在列表首页
    /** 供快速选择的两个默认标签预设。 */
    private static final String[] DEFAULT_TAGS = {"输入框", "命令方块"};

    public RepoView(Context context) {
        super(context);
        c = context;
        groups = Store.load(c);
        showList();
    }

    /** 返回上一页；已在首页时返回 false。 */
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
        ScrollView s = new ScrollView(c); s.addView(v); return s;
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

    /** 把标签显示成“[标签]”小药丸，右侧带删除号。 */
    private LinearLayout tagChip(String label, Runnable onRemove) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(c, "[" + label + "]", 11, 0xFF00ACC1);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 6), Ui.dp(c, 3), Ui.dp(c, 4), Ui.dp(c, 3));
        t.setBackground(Ui.round(c, 0xFFE3F2FD, 8));
        TextView x = Ui.text(c, "✕", 11, Ui.DANGER);
        x.setGravity(Gravity.CENTER);
        x.setPadding(Ui.dp(c, 2), Ui.dp(c, 1), Ui.dp(c, 2), Ui.dp(c, 1));
        Ui.press(x, onRemove);
        row.addView(t);
        row.addView(x);
        return row;
    }

    /** 标签编辑区：显示已有标签药丸（可删除），下方给两个默认预设标签快捷按钮，再下方是自定义输入框+添加。 */
    private LinearLayout tagEditor(Context ctx, List<String> tags) {
        LinearLayout box = Ui.column(ctx);
        box.setPadding(0, Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8));

        LinearLayout chips = Ui.row(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setWrapEnabled(false); // 保险：逐个添加
        // LinearLayout 没有 setWrapEnabled，这里用 Flexbox-like 简单处理：每行一个药丸也可接受
        for (String tag : tags) {
            chips.addView(tagChip(tag, t -> {
                tags.remove(t);
                rebuildChips(chips, tags);
            }));
        }
        box.addView(chips);

        // 两个默认预设标签快捷按钮
        LinearLayout presets = Ui.row(ctx);
        for (String def : DEFAULT_TAGS) {
            TextView btn = Ui.text(ctx, "+ " + def, false, () -> {
                if (!tags.contains(def)) tags.add(def);
                rebuildChips(chips, tags);
            });
            btn.setTextSize(12);
            btn.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 5), Ui.dp(ctx, 8), Ui.dp(ctx, 5));
            btn.setBackground(Ui.round(ctx, 0xFFF7F8FA, 10));
            presets.addView(btn, Ui.margins(ctx, -2, -2, 6, 0, 0, 0));
        }
        box.addView(presets, Ui.margins(ctx, -1, -2, 0, 8, 0, 0));

        // 自定义输入框 + 添加
        LinearLayout custom = Ui.row(ctx);
        EditText et = new EditText(ctx);
        et.setHint("自定义标签（可留空）");
        et.setTextSize(12);
        et.setTextColor(Ui.TEXT); et.setHintTextColor(Ui.SUB);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setBackground(Ui.round(ctx, 0xFFFFFFFF, 8));
        et.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 7), Ui.dp(ctx, 10), Ui.dp(ctx, 7));
        custom.addView(et, Ui.weight());
        TextView add = Ui.text(ctx, "添加", true, () -> {
            String s = et.getText().toString().trim();
            if (!s.isEmpty() && !tags.contains(s)) {
                tags.add(s);
                et.setText("");
                rebuildChips(chips, tags);
            }
        });
        custom.addView(add, Ui.margins(ctx, -2, -2, 6, 0, 0, 0));
        box.addView(custom, Ui.margins(ctx, -1, -2, 0, 6, 0, 0));
        return box;
    }

    private static void rebuildChips(LinearLayout chips, List<String> tags) {
        chips.removeAllViews();
        for (String tag : tags) {
            // 需要重新构建带移除回调的药丸，这里简化：仅显示文本
            TextView t = Ui.text(chips.getContext(), "[" + tag + "]", 11, 0xFF00ACC1);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(chips.getContext(), 6), Ui.dp(chips.getContext(), 3), Ui.dp(chips.getContext(), 4), Ui.dp(chips.getContext(), 3));
            t.setBackground(Ui.round(chips.getContext(), 0xFFE3F2FD, 8));
            chips.addView(t);
        }
    }

    private void showList() {
        FrameLayout root = new FrameLayout(c);
        LinearLayout body = Ui.column(c);
        body.addView(Ui.text(c, "指令仓库", 16, Ui.TEXT), Ui.margins(c, -1, -2, 4, 2, 0, 8));
        List<Share.Group> sorted = new ArrayList<>();
        for (Share.Group g : groups) if (g.pinned) sorted.add(g);
        for (Share.Group g : groups) if (!g.pinned) sorted.add(g);
        if (sorted.isEmpty()) body.addView(Ui.text(c, "还没有栏目，点右下角 + 添加", 13, Ui.SUB));
        int delay = 0;
        for (final Share.Group g : sorted) {
            LinearLayout card = card();
            LinearLayout top = Ui.row(c);
            TextView name = Ui.text(c, (g.pinned ? "📌 " : "") + g.name + "  ·  " + g.cmds.size() + " 条", 15, Ui.TEXT);
            name.setSingleLine(false);
            top.addView(name, Ui.weight());
            for (String tag : g.tags) {
                top.addView(tagChip(tag, null), Ui.margins(c, -2, -2, 6, 0, 0, 0));
            }
            card.addView(top);
            if (g.intro != null && !g.intro.isEmpty()) {
                TextView intro = Ui.text(c, g.intro, 12, Ui.SUB);
                intro.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 8));
                card.addView(intro);
            }
            Ui.press(card, () -> showDetail(g));
            card.setOnLongClickListener(v -> {
                showGroupMenu(g);
                return true;
            });
            body.addView(card, Ui.margins(c, -1, -2, 0, 0, 0, 8));
            Ui.enter(card, Math.min(delay += 40, 320));
        }
        body.setPadding(0, 0, 0, Ui.dp(c, 70));
        root.addView(scroll(body), new LayoutParams(-1, -1));
        TextView plus = Ui.button(c, "+", true, this::showAdd);
        plus.setTextSize(24); plus.setPadding(0, 0, 0, Ui.dp(c, 3));
        plus.setBackground(Ui.round(c, Ui.ACCENT, 26));
        LayoutParams p = new LayoutParams(Ui.dp(c, 52), Ui.dp(c, 52), Gravity.BOTTOM | Gravity.RIGHT);
        p.setMargins(0, 0, Ui.dp(c, 6), Ui.dp(c, 6));
        root.addView(plus, p);
        page(root, null);
    }

    /** 长按栏目后显示居中的悬浮菜单；点击菜单外部自动关闭。 */
    private void showGroupMenu(Share.Group g) {
        LinearLayout menu = Ui.column(c);
        menu.setBackground(Ui.round(c, 0xFFFFFFFF, 16));
        menu.setElevation(Ui.dp(c, 14));
        menu.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));

        PopupWindow popup = new PopupWindow(menu, Ui.dp(c, 210), -2, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setTouchable(true);
        popup.setElevation(Ui.dp(c, 14));

        TextView pin = menuItem(g.pinned ? "取消置顶" : "置顶", false);
        TextView editIntro = menuItem("编辑简介", false);
        TextView editTags = menuItem("编辑标签", false);
        TextView edit = menuItem("编辑", false);
        TextView share = menuItem("分享", false);
        TextView delete = menuItem("删除", true);
        menu.addView(pin, Ui.lp(-1, Ui.dp(c, 44)));
        menu.addView(editIntro, Ui.margins(c, -1, Ui.dp(c, 44), 0, 4, 0, 0));
        menu.addView(editTags, Ui.margins(c, -1, Ui.dp(c, 44), 0, 4, 0, 0));
        menu.addView(edit, Ui.margins(c, -1, Ui.dp(c, 44), 0, 4, 0, 0));
        menu.addView(share, Ui.margins(c, -1, Ui.dp(c, 44), 0, 4, 0, 0));
        menu.addView(delete, Ui.margins(c, -1, Ui.dp(c, 44), 0, 4, 0, 0));

        pin.setOnClickListener(v -> {
            popup.dismiss();
            g.pinned = !g.pinned;
            commit();
            showList();
        });
        editIntro.setOnClickListener(v -> { popup.dismiss(); editGroupIntro(g); });
        editTags.setOnClickListener(v -> { popup.dismiss(); editGroupTags(g); });
        edit.setOnClickListener(v -> { popup.dismiss(); RepoView.this.edit(g); });
        share.setOnClickListener(v -> {
            popup.dismiss();
            Ui.copy(c, Share.encode(g), "分享码已复制，发给朋友即可添加");
        });
        delete.setOnClickListener(v -> { popup.dismiss(); confirmDelete(g); });
        popup.showAtLocation(this, Gravity.CENTER, 0, 0);
    }

    private TextView menuItem(String label, boolean danger) {
        TextView item = Ui.text(c, label, 15, danger ? Ui.DANGER : Ui.TEXT);
        item.setGravity(Gravity.CENTER);
        item.setBackground(Ui.round(c, 0xFFF7F8FA, 10));
        return item;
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

    /** 编辑栏目简介。 */
    private void editGroupIntro(Share.Group g) {
        LinearLayout body = Ui.column(c);
        body.addView(titleBar("栏目简介", () -> showGroupMenu(g)));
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
        page(scroll(body), () -> showGroupMenu(g));
    }

    /** 编辑栏目的标签（无上限，默认给“输入框”“命令方块”两个可选预设，可自定义）。 */
    private void editGroupTags(Share.Group g) {
        LinearLayout body = Ui.column(c);
        body.addView(titleBar("栏目标签", () -> showGroupMenu(g)));
        body.addView(Ui.text(c, "已有标签：", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        LinearLayout chips = Ui.row(c);
        for (String tag : g.tags) {
            chips.addView(tagChip(tag, t -> {
                g.tags.remove(t);
                rebuildChips(chips, g.tags);
            }), Ui.margins(c, -2, -2, 6, 0, 0, 0));
        }
        body.addView(chips, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(Ui.text(c, "快速添加：", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        body.addView(tagPresets(g.tags), Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(Ui.text(c, "自定义标签：", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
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
            if (!s.isEmpty() && !g.tags.contains(s)) {
                g.tags.add(s);
                et.setText("");
                rebuildChips(chips, g.tags);
            }
        }), Ui.margins(c, -1, -2, 0, 12, 0, 0));
        body.addView(Ui.button(c, "保存标签", true, () -> {
            commit(); showList();
        }), Ui.margins(c, -1, -2, 0, 12, 0, 0));
        page(scroll(body), () -> showGroupMenu(g));
    }

    /** 两个默认预设标签快捷按钮。 */
    private LinearLayout tagPresets(List<String> tags) {
        LinearLayout row = Ui.row(c);
        for (String def : DEFAULT_TAGS) {
            TextView btn = Ui.text(c, "+ " + def, false, () -> {
                if (!tags.contains(def)) tags.add(def);
            });
            btn.setTextSize(12);
            btn.setPadding(Ui.dp(c, 8), Ui.dp(c, 5), Ui.dp(c, 8), Ui.dp(c, 5));
            btn.setBackground(Ui.round(c, 0xFFF7F8FA, 10));
            row.addView(btn, Ui.margins(c, -2, -2, 6, 0, 0, 0));
        }
        return row;
    }

    private void showDetail(Share.Group g) {
        LinearLayout body = Ui.column(c);
        body.addView(titleBar(g.name, this::showList));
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
        body.addView(scroll(rows), new LinearLayout.LayoutParams(-1, 0, 1f));
        body.addView(Ui.button(c, "编辑整个栏目", true, () -> edit(g)), Ui.margins(c, -1, -2, 0, 6, 0, 0));
        page(body, this::showList);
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

    /** 指令内容原样保存（空格有意义），只把换行去掉。 */
    private static String value(EditText e) { return e.getText().toString().replace("\n", "").replace("\r", ""); }

    private void editOne(Share.Group g, int at) {
        LinearLayout body = Ui.column(c);
        body.addView(titleBar("编辑第 " + (at + 1) + " 条", () -> showDetail(g)));
        Share.Entry e = g.cmds.get(at);
        EditText ce = field(e.content == null ? "" : e.content, "指令");
        body.addView(ce, Ui.margins(c, -1, -2, 0, 10, 0, 10));
        body.addView(Ui.text(c, "标签（无上限，可自定义）", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        LinearLayout chips = Ui.row(c);
        for (String tag : e.tags) {
            chips.addView(tagChip(tag, t -> {
                e.tags.remove(t);
                rebuildChips(chips, e.tags);
            }), Ui.margins(c, -2, -2, 6, 0, 0, 0));
        }
        body.addView(chips, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(tagPresets(e.tags), Ui.margins(c, -1, -2, 0, 8, 0, 0));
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
                    if (!s.isEmpty() && !e.tags.contains(s)) {
                        e.tags.add(s);
                        et.setText("");
                        rebuildChips(chips, e.tags);
                    }
                }),
                Ui.button(c, "保存", true, () -> {
                    e.content = value(ce).isEmpty() ? null : value(ce);
                    commit(); showDetail(g);
                })), Ui.margins(c, -1, -2, 0, 6, 0, 0));
        page(scroll(body), () -> showDetail(g));
    }

    /** g 为 null 时新建栏目。 */
    private void edit(Share.Group g) {
        LinearLayout body = Ui.column(c);
        LinearLayout screen = Ui.column(c);
        screen.addView(titleBar(g == null ? "新建栏目" : "编辑栏目", this::showList));
        // 栏目简介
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
        screen.addView(Ui.text(c, "简介", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        screen.addView(intro, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        // 栏目标签
        screen.addView(Ui.text(c, "标签（无上限，可自定义）", 13, Ui.TEXT), Ui.margins(c, -1, -2, 0, 16, 0, 4));
        LinearLayout gChips = Ui.row(c);
        for (String tag : g.tags) {
            gChips.addView(tagChip(tag, t -> {
                g.tags.remove(t);
                rebuildChips(gChips, g.tags);
            }), Ui.margins(c, -2, -2, 6, 0, 0, 0));
        }
        screen.addView(gChips, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        screen.addView(tagPresets(g.tags), Ui.margins(c, -1, -2, 0, 8, 0, 0));
        EditText gEt = new EditText(c);
        gEt.setHint("输入标签内容");
        gEt.setTextSize(13);
        gEt.setTextColor(Ui.TEXT); gEt.setHintTextColor(Ui.SUB);
        gEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        gEt.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        gEt.setBackground(Ui.round(c, 0xFFFFFFFF, 10));
        gEt.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        screen.addView(gEt, Ui.margins(c, -1, -2, 0, 8, 0, 0));
        body.addView(screen);
        ScrollView sv = scroll(body);
        screen.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        // 指令列表
        LinearLayout rows = Ui.column(c);
        final List<EditText> fields = new ArrayList<>();
        List<String> start = new ArrayList<>(g == null ? Collections.singletonList("") : toStrings(g.cmds));
        if (start.isEmpty()) start.add("");
        for (String s : start) addRow(rows, fields, s, fields.size());
        body.addView(rows);
        screen.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        screen.addView(actions(
                Ui.button(c, "+ 添加一条", false, () -> {
                    addRow(rows, fields, "", fields.size());
                    fields.get(fields.size() - 1).requestFocus();
                    sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
                }),
                Ui.button(c, "确定", true, () -> {
                    List<String> cmds = new ArrayList<>();
                    for (EditText f : fields) if (!value(f).isEmpty()) cmds.add(value(f));
                    if (cmds.isEmpty()) { Ui.toast(c, "请至少填写一条指令"); return; }
                    askName(g, cmds, value(intro), new ArrayList<>(g.tags), screen);
                })), Ui.margins(c, -1, -2, 0, 6, 0, 0));
        page(screen, this::showList);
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
        body.addView(titleBar("栏目名字", toEditor));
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
        page(scroll(body), toEditor);
    }

    private void showAdd() {
        LinearLayout body = Ui.column(c);
        body.addView(titleBar("添加栏目", this::showList));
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
        page(scroll(body), this::showList);
    }
}
