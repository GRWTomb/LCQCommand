package com.lcq.command;

import android.content.Context;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** 指令查询：边输入边给出下一步可选项。 */
public class LookupView extends LinearLayout {
    private static Cmd engine;
    private final EditText input;
    private final TextView hint;
    private final TextView syntax;
    private final List<Cmd.Sug> items = new ArrayList<>();
    private final BaseAdapter adapter;
    private final ListView list;

    static Cmd engine(Context c) {
        if (engine == null) {
            Cmd e = new Cmd();
            e.loadCommands(asset(c, "commands.txt")); e.loadDict(asset(c, "dict.txt"));
            engine = e;
        }
        return engine;
    }

    private static String asset(Context c, String name) {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public LookupView(Context c) {
        super(c);
        setOrientation(VERTICAL);
        syntax = Ui.text(c, "", 13, Ui.TEXT);
        syntax.setPadding(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 4), Ui.dp(c, 4));
        syntax.setMaxLines(3);
        hint = Ui.text(c, "", 12, Ui.ACCENT);
        hint.setPadding(Ui.dp(c, 4), Ui.dp(c, 4), 0, Ui.dp(c, 4));

        input = new EditText(c);
        input.setHint("输入指令或中文搜索");
        input.setTextSize(14); input.setTextColor(Ui.TEXT); input.setHintTextColor(Ui.SUB);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setBackground(Ui.round(c, 0xFFFFFFFF, 12));
        input.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));

        LinearLayout bar = Ui.row(c);
        bar.addView(input, Ui.weight());
        bar.addView(Ui.button(c, "复制", true, () -> {
            String s = input.getText().toString();
            if (s.isEmpty()) Ui.toast(c, "还没有输入指令"); else Ui.copy(c, s, "指令已复制");
        }), Ui.margins(c, -2, -2, 6, 0, 0, 0));

        LinearLayout tools = Ui.row(c);
        tools.addView(Ui.button(c, "清空", false, () -> set("", 0)), Ui.weight());
        tools.addView(Ui.button(c, "退一格", false, () -> {
            int at = cursor();
            if (at > 0) { String s = input.getText().toString(); set(s.substring(0, at - 1) + s.substring(at), at - 1); }
        }), weightGap(c));
        tools.addView(Ui.button(c, "空格", false, () -> insert(" ")), weightGap(c));
        tools.addView(Ui.button(c, "粘贴", false, () -> insert(Ui.paste(c))), weightGap(c));

        list = new ListView(c);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.LINE));
        list.setDividerHeight(1);
        adapter = new BaseAdapter() {
            public int getCount() { return items.size(); }
            public Object getItem(int i) { return items.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout v = (LinearLayout) old;
                if (v == null) {
                    v = Ui.column(c);
                    v.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
                    v.addView(Ui.text(c, "", 15, Ui.TEXT));
                    v.addView(Ui.text(c, "", 12, Ui.SUB));
                }
                ((TextView) v.getChildAt(0)).setText(items.get(i).label);
                ((TextView) v.getChildAt(1)).setText(items.get(i).desc);
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            String s = input.getText().toString();
            int at = cursor();
            String head = Cmd.apply(s.substring(0, at), items.get(i));
            String tail = s.substring(at);
            set(head + tail, head.length());
        });

        addView(syntax, Ui.lp(-1, -2));
        addView(hint, Ui.lp(-1, -2));
        addView(list, new LayoutParams(-1, 0, 1f));
        addView(tools, Ui.margins(c, -1, -2, 0, 6, 0, 6));
        addView(bar, Ui.lp(-1, -2));

        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            public void onTextChanged(CharSequence s, int a, int b, int d) {}
            public void afterTextChanged(Editable s) { input.post(() -> refresh()); }
        });
        input.setOnClickListener(v -> refresh());
        refresh();
    }

    private static LayoutParams weightGap(Context c) {
        LayoutParams p = Ui.weight(); p.leftMargin = Ui.dp(c, 6); return p;
    }

    private int cursor() {
        int at = input.getSelectionEnd();
        return at < 0 ? input.length() : at;
    }

    private void insert(String s) {
        String t = input.getText().toString(); int at = cursor();
        set(t.substring(0, at) + s + t.substring(at), at + s.length());
    }

    private void set(String s, int at) {
        input.setText(s);
        input.setSelection(Math.min(at, input.length()));
        refresh();
    }

    private void refresh() {
        String current = input.getText().toString().substring(0, cursor());
        Cmd.Result r = engine(getContext()).complete(current);
        android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder();
        int[] colors = {0xFF2E9B62, 0xFFC84B4B, 0xFF328DC2};
        for (Cmd.SyntaxPart part : engine(getContext()).syntaxProgress(current)) {
            int start = line.length();
            line.append(part.text);
            line.setSpan(new android.text.style.ForegroundColorSpan(colors[Math.max(0, Math.min(2, part.state))]),
                    start, line.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        syntax.setText(line);
        hint.setText(r.hint);
        items.clear(); items.addAll(r.list);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
    }
}
