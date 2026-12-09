package com.lcq.command;

import android.content.Context;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.URLEncoder;
import java.util.*;

/** 指令查询：边输入边给出下一步可选项。 */
public class LookupView extends LinearLayout {
    private static Cmd engine;
    private static Runnable dataHook; // 联网数据到达后刷新当前界面
    private Runnable myHook;
    private boolean iconNotifyQueued;
    private final EditText input;
    private final TextView hint;
    private final TextView syntax;
    private final TextView errorLine;
    private int errStart = -1, errEnd = -1;
    /** 输入框里标红出错文字用的 span，刷新时先清掉旧的。 */
    private static final class ErrSpan extends android.text.style.ForegroundColorSpan {
        ErrSpan() { super(0xFFD0453F); }
    }
    private final List<Cmd.Sug> items = new ArrayList<>();
    private final BaseAdapter adapter;
    private final ListView list;

    static Cmd engine(Context c) {
        if (engine == null) {
            Cmd e = new Cmd();
            e.loadCommands(asset(c, "commands.txt")); e.loadDict(asset(c, "dict.txt"));
            engine = e;
            Online.start(c, e, new Runnable() {
                public void run() { Runnable h = dataHook; if (h != null) h.run(); }
            });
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
        Icons.warm(c);
        setOrientation(VERTICAL);
        syntax = Ui.text(c, "", 13, Ui.TEXT);
        syntax.setPadding(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 4), Ui.dp(c, 4));
        syntax.setMaxLines(3);
        errorLine = Ui.text(c, "", 13, 0xFFB5473F);
        errorLine.setPadding(Ui.dp(c, 4), Ui.dp(c, 2), Ui.dp(c, 4), Ui.dp(c, 2));
        errorLine.setVisibility(View.GONE);
        errorLine.setOnClickListener(v -> {
            if (errStart < 0) return;
            EditText in = this.input;
            in.requestFocus();
            int len = in.length();
            in.setSelection(Math.min(errStart, len), Math.min(Math.max(errEnd, errStart), len));
        });
        hint = Ui.text(c, "", 12, Ui.ACCENT);
        hint.setPadding(Ui.dp(c, 4), Ui.dp(c, 4), 0, Ui.dp(c, 4));

        input = new EditText(c);
        input.setHint(Tips.next());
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
        tools.addView(Ui.button(c, "退一项", false, () -> {
            int at = cursor();
            if (at > 0) {
                String s = input.getText().toString();
                String before = s.substring(0, at);
                // 找到光标前最后一个非空格字符
                int end = before.length() - 1;
                while (end >= 0 && before.charAt(end) == ' ') end--;
                if (end < 0) {
                    // 光标前全是空格：只退一个字符
                    set(s.substring(0, at - 1) + s.substring(at), at - 1);
                    return;
                }
                // 向前找单词起始位置，但不跳过前面的空格（保留空格）
                int wordStart = end;
                while (wordStart > 0 && before.charAt(wordStart - 1) != ' ') wordStart--;
                String newS = s.substring(0, wordStart) + s.substring(at);
                set(newS, wordStart);
            }
        }), weightGap(c));
        tools.addView(Ui.button(c, "空格", false, () -> insert(" ")), weightGap(c));
        tools.addView(Ui.button(c, "粘贴", false, () -> insert(Ui.paste(c))), weightGap(c));

        list = new ListView(c);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.LINE));
        list.setDividerHeight(1);
        list.setSelector(android.R.color.transparent); // 取消点击条目时的渐变变黑
        list.setCacheColorHint(0);
        adapter = new BaseAdapter() {
            public int getCount() { return items.size(); }
            public Object getItem(int i) { return items.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout v = (LinearLayout) old;
                if (v == null) {
                    v = new LinearLayout(c);
                    v.setOrientation(LinearLayout.HORIZONTAL);
                    v.setGravity(Gravity.CENTER_VERTICAL);
                    v.setPadding(Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6));
                    ImageView iv = new ImageView(c);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    v.addView(iv, Ui.margins(c, Ui.dp(c, 36), Ui.dp(c, 36), 0, 0, 10, 0));
                    LinearLayout col = Ui.column(c);
                    col.addView(Ui.text(c, "", 15, Ui.TEXT));
                    col.addView(Ui.text(c, "", 12, Ui.SUB));
                    v.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                }
                Cmd.Sug s = items.get(i);
                ImageView iv = (ImageView) v.getChildAt(0);
                LinearLayout col = (LinearLayout) v.getChildAt(1);
                ((TextView) col.getChildAt(0)).setText(s.label);
                ((TextView) col.getChildAt(1)).setText(s.desc);
                if (s.icon == null) {
                    iv.setVisibility(View.GONE);
                } else {
                    iv.setVisibility(View.VISIBLE);
                    iv.clearColorFilter();
                    iv.setTag(s.icon);
                    final ImageView target = iv;
                    android.graphics.Bitmap bm = Icons.get(c, s.icon, new Runnable() {
                        public void run() { iconLoaded(); }
                    });
                    if (bm != null) {
                        setIcon(target, bm);
                    } else {
                        iv.setVisibility(View.GONE);
                    }
                }
                // 声音试听按钮：只有 sound 类型的条目才显示
                View oldListen = v.findViewById(0x7f010001);
                if (oldListen != null) v.removeView(oldListen);
                if (s.sound != null) {
                    TextView listen = new TextView(c);
                    listen.setId(0x7f010001);
                    listen.setText("▶");
                    listen.setTextSize(14);
                    listen.setTextColor(0xFF5B8DEF);
                    listen.setGravity(Gravity.CENTER);
                    listen.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4));
                    listen.setBackground(Ui.round(c, 0xFFEAF1FE, 8));
                    Ui.press(listen, () -> playSound(c, s.sound));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                    lp.leftMargin = Ui.dp(c, 8);
                    v.addView(listen, lp);
                }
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
        addView(errorLine, Ui.lp(-1, -2));
        addView(hint, Ui.lp(-1, -2));
        addView(list, new LayoutParams(-1, 0, 1f));
        addView(tools, Ui.margins(c, -1, -2, 0, 6, 0, 6));
        addView(bar, Ui.lp(-1, -2));

        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            public void onTextChanged(CharSequence s, int a, int b, int d) {}
            public void afterTextChanged(Editable s) {
                input.post(() -> { randomizeHint(); refresh(); });
            }
        });
        input.setOnClickListener(v -> refresh());
        myHook = new Runnable() { public void run() { refresh(); } };
        dataHook = myHook;
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (dataHook == myHook) dataHook = null;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        dataHook = myHook;
    }

    /** 图标下载完成：合并短时间内的多次通知，避免列表频繁刷新。 */
    private void iconLoaded() {
        if (iconNotifyQueued) return;
        iconNotifyQueued = true;
        postDelayed(new Runnable() {
            public void run() { iconNotifyQueued = false; adapter.notifyDataSetChanged(); }
        }, 120);
    }

    /** 把位图贴到 ImageView 上，像素图标放大时保持锐利。 */
    private void setIcon(ImageView iv, android.graphics.Bitmap bm) {
        android.graphics.drawable.BitmapDrawable d =
                new android.graphics.drawable.BitmapDrawable(getContext().getResources(), bm);
        d.setFilterBitmap(false);
        iv.setImageDrawable(d);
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
        randomizeHint();
        refresh();
    }

    /** 每次展示悬浮窗时换一条提示语。 */
    void randomizeHint() { input.setHint(Tips.next()); }

    /** 播放声音：优先 CHelper 音频 URL，下载到缓存后播放（下载在后台线程，不阻塞 UI）。 */
    private void playSound(Context c, String soundId) {
        Context app = c.getApplicationContext();
        String fileName = soundId.replace(':', '_') + ".ogg";
        File dir = new File(app.getCacheDir(), "sounds");
        File f = new File(dir, fileName);
        if (!f.exists()) {
            Ui.toast(c, "正在下载声音：" + soundId);
            new Thread(() -> {
                try {
                    String url = Icons.soundUrl(app, soundId);
                    if (url == null) { MAIN_POST(c, () -> Ui.toast(c, "没有该声音的音频地址：" + soundId)); return; }
                    Online.Net.Res res = Online.Net.get(url, 4 * 1024 * 1024);
                    byte[] data = res.data;
                    if (data == null) { MAIN_POST(c, () -> Ui.toast(c, "声音文件下载失败：" + soundId)); return; }
                    if (!dir.exists()) dir.mkdirs();
                    java.io.FileOutputStream out = new java.io.FileOutputStream(f);
                    try { out.write(data); } finally { out.close(); }
                    MAIN_POST(c, () -> playSoundFile(c, f.getAbsolutePath(), soundId));
                } catch (Exception e) {
                    MAIN_POST(c, () -> Ui.toast(c, "播放失败：" + e.getMessage()));
                }
            }, "LCQ-sound").start();
            return;
        }
        playSoundFile(c, f.getAbsolutePath(), soundId);
    }

    private static void MAIN_POST(Context c, Runnable r) {
        new android.os.Handler(c.getMainLooper()).post(r);
    }

    private static void playSoundFile(Context c, String path, String soundId) {
        android.media.MediaPlayer mp = new android.media.MediaPlayer();
        try {
            mp.setDataSource(path);
            mp.prepare();
            mp.start();
            Ui.toast(c, "正在试听：" + soundId);
        } catch (Exception e) {
            Ui.toast(c, "播放失败：" + e.getMessage());
        }
    }

    /** 错误检查结果：下面一行红字「原因 · 点此定位」，同时把输入框里出错的文字标红。 */
    private void showError(List<Lint.Err> errs) {
        android.text.Editable ed = input.getText();
        for (ErrSpan old : ed.getSpans(0, ed.length(), ErrSpan.class)) ed.removeSpan(old);
        if (errs.isEmpty() || ed.length() == 0) {
            errStart = errEnd = -1;
            errorLine.setVisibility(View.GONE);
            return;
        }
        Lint.Err e = errs.get(0);
        errStart = Math.min(e.start, ed.length());
        errEnd = Math.min(Math.max(e.end, errStart), ed.length());
        errorLine.setText(e.msg + " · 点此定位");
        errorLine.setVisibility(View.VISIBLE);
        if (errEnd > errStart) ed.setSpan(new ErrSpan(), errStart, errEnd, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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
        showError(engine(getContext()).lint(input.getText().toString()));
        hint.setText(r.hint);
        items.clear(); items.addAll(r.list);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
    }
}
