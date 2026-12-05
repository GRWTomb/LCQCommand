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
            TextView name = Ui.text(c, (g.pinned ? "📌 " : "") + g.name + "  ·  " + g.cmds.size() + " 条", 15, Ui.TEXT);
            name.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 10));
            card.addView(name, Ui.lp(-1, -2));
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

    /** 长按栏目后显示居中的四项悬浮菜单；点击菜单外部自动关闭。 */
    private void showGroupMenu(Share.Group g) {
        LinearLayout menu = Ui.column(c);
        menu.setBackground(Ui.round(c, 0xFFFFFFFF, 16));
        menu.setElevation(Ui.dp(c, 14));
        menu.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));

        PopupWindow popup = new PopupWindow(menu, Ui.dp(c, 184), -2, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setTouchable(true);
        popup.setElevation(Ui.dp(c, 14));

        TextView pin = menuItem(g.pinned ? "取消置顶" : "置顶", false);
        TextView edit = menuItem("编辑", false);
        TextView share = menuItem("分享", false);
        TextView delete = menuItem("删除", true);
        menu.addView(pin, Ui.lp(-1, Ui.dp(c, 44)));
        menu.addView(edit, Ui.margins(c, -1, Ui.dp(c, 44), 0, 4, 0, 0));
        menu.addView(share, Ui.margins(c, -1, Ui.dp(c, 44), 0, 4, 0, 0));
        menu.addView(delete, Ui.margins(c, -1, Ui.dp(c, 44), 0, 4, 0, 0));

        pin.setOnClickListener(v -> {
            popup.dismiss();
            g.pinned = !g.pinned;
            commit();
            showList();
        });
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

    private void showDetail(Share.Group g) {
        LinearLayout body = Ui.column(c);
        body.addView(titleBar(g.name, this::showList));
        LinearLayout rows = Ui.column(c);
        for (int i = 0; i < g.cmds.size(); i++) {
            final int at = i;
            LinearLayout card = card();
            card.addView(Ui.text(c, (i + 1) + ".  " + g.cmds.get(i), 13, Ui.TEXT));
            card.addView(actions(
                    small("复制", () -> Ui.copy(c, g.cmds.get(at), "已复制第 " + (at + 1) + " 条")),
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
        EditText e = field(g.cmds.get(at), "指令");
        body.addView(e, Ui.margins(c, -1, -2, 0, 10, 0, 10));
        body.addView(actions(
                Ui.button(c, "粘贴", false, () -> e.getText().insert(Math.max(0, e.getSelectionEnd()), Ui.paste(c))),
                Ui.button(c, "保存", true, () -> { g.cmds.set(at, value(e)); commit(); showDetail(g); })));
        page(scroll(body), () -> showDetail(g));
    }

    /** g 为 null 时新建栏目。 */
    private void edit(Share.Group g) {
        LinearLayout body = Ui.column(c);
        LinearLayout screen = Ui.column(c);
        screen.addView(titleBar(g == null ? "新建栏目" : "编辑栏目", this::showList));
        LinearLayout rows = Ui.column(c);
        final List<EditText> fields = new ArrayList<>();
        List<String> start = new ArrayList<>(g == null ? Collections.singletonList("") : g.cmds);
        if (start.isEmpty()) start.add("");
        for (String s : start) addRow(rows, fields, s, fields.size());
        body.addView(rows);
        ScrollView sv = scroll(body);
        screen.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        screen.addView(actions(
                Ui.button(c, "+ 添加一条", false, () -> {
                    addRow(rows, fields, "", fields.size());
                    fields.get(fields.size() - 1).requestFocus();
                    sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
                }),
                Ui.button(c, "确定", true, () -> {
                    List<String> cmds = new ArrayList<>();
                    for (EditText e : fields) if (!value(e).isEmpty()) cmds.add(value(e));
                    if (cmds.isEmpty()) Ui.toast(c, "请至少填写一条指令");
                    else askName(g, cmds, screen);
                })), Ui.margins(c, -1, -2, 0, 6, 0, 0));
        page(screen, this::showList);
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

    private void askName(Share.Group g, List<String> cmds, View editor) {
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
            target.name = n; target.cmds.clear(); target.cmds.addAll(cmds);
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
