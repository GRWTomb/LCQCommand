package com.lcq.command;

import java.util.*;

/** 指令解析与补全引擎。纯 Java，不依赖 Android。 */
public class Cmd {
    public static class Sug {
        public final String label, desc, insert;
        public final boolean space; // 插入后是否自动加空格
        public final int from;      // 替换起点
        public String icon;         // 物品/方块 ID，用于显示图标；没有则为 null
        public String sound;        // 声音 ID，用于试听；没有则为 null
        Sug(String label, String desc, String insert, boolean space, int from) {
            this.label = label; this.desc = desc; this.insert = insert; this.space = space; this.from = from;
        }
    }
    public static class Result {
        public String hint = "";
        public final List<Sug> list = new ArrayList<>();
    }
    public static class SyntaxPart {
        public final String text;
        // 0 = entered (green), 1 = required and missing (red), 2 = optional and missing (blue)
        public final int state;
        SyntaxPart(String text, int state) { this.text = text; this.state = state; }
    }
    static class Tok { final String s; final int start; Tok(String s, int start) { this.s = s; this.start = start; } }
    static class Param {
        String name, type, arg = ""; boolean optional, literal;
    }

    public final Map<String, String> names = new LinkedHashMap<>();

    /** 常见 literal 子命令的中文含义，避免只显示“子命令”四个字。 */
    private static final Map<String, String> LIT_CN = new LinkedHashMap<>();
    static {
        LIT_CN.put("set", "设置");
        LIT_CN.put("clear", "清除");
        LIT_CN.put("fade", "淡出/渐隐");
        LIT_CN.put("add", "添加");
        LIT_CN.put("remove", "移除");
        LIT_CN.put("remove_all", "全部移除");
        LIT_CN.put("list", "列表");
        LIT_CN.put("on_area_loaded", "区域加载时");
        LIT_CN.put("run", "运行指令");
        LIT_CN.put("as", "以…身份");
        LIT_CN.put("at", "在…位置");
        LIT_CN.put("positioned", "定位");
        LIT_CN.put("rotated", "旋转");
        LIT_CN.put("facing", "面向");
        LIT_CN.put("in", "维度");
        LIT_CN.put("align", "对齐轴");
        LIT_CN.put("anchored", "锚点");
        LIT_CN.put("if", "当满足条件");
        LIT_CN.put("unless", "当不满足条件");
        LIT_CN.put("entity", "实体");
        LIT_CN.put("block", "方块");
        LIT_CN.put("score", "记分板");
        LIT_CN.put("blocks", "方块区域");
        LIT_CN.put("start_riding", "开始骑乘");
        LIT_CN.put("stop_riding", "停止骑乘");
        LIT_CN.put("evict_riders", "驱逐骑乘者");
        LIT_CN.put("summon_rider", "召唤骑乘者");
        LIT_CN.put("summon_ride", "召唤坐骑");
        LIT_CN.put("play", "播放");
        LIT_CN.put("queue", "排队");
        LIT_CN.put("stop", "停止");
        LIT_CN.put("volume", "音量");
        LIT_CN.put("save", "保存");
        LIT_CN.put("load", "加载");
        LIT_CN.put("delete", "删除");
        LIT_CN.put("open", "打开");
        LIT_CN.put("change", "更改");
        LIT_CN.put("op", "给予管理员");
        LIT_CN.put("deop", "撤销管理员");
        LIT_CN.put("kick", "踢出玩家");
        LIT_CN.put("query", "查询");
        LIT_CN.put("attach", "附接");
        LIT_CN.put("detach", "分离");
        LIT_CN.put("biome", "生物群系");
        LIT_CN.put("circle", "圆形区域");
        LIT_CN.put("color", "颜色");
        LIT_CN.put("dummy", "占位（不计分）");
        LIT_CN.put("give", "给予分数");
        LIT_CN.put("loot", "战利品");
        LIT_CN.put("matches", "匹配");
        LIT_CN.put("objectives", "记分项");
        LIT_CN.put("operation", "运算");
        LIT_CN.put("players", "玩家");
        LIT_CN.put("pos", "坐标");
        LIT_CN.put("push", "推挤");
        LIT_CN.put("random", "随机");
        LIT_CN.put("replace", "替换");
        LIT_CN.put("reset", "重置");
        LIT_CN.put("rot", "旋转角");
        LIT_CN.put("setdisplay", "设置显示位置");
        LIT_CN.put("shake", "屏幕震动");
        LIT_CN.put("slot.container", "容器槽位");
        LIT_CN.put("spawn", "生成点");
        LIT_CN.put("structure", "结构");
        LIT_CN.put("test", "测试");
        LIT_CN.put("time", "时间");
        LIT_CN.put("times", "次数");
        LIT_CN.put("view", "视角");
    }
    private final Map<String, List<List<Param>>> syntax = new HashMap<>();
    private final Map<String, List<String[]>> dict = new HashMap<>();
    private boolean jsonDone; // 最近一次 JSON 补全是否已经是完整的 JSON

    /** commands.txt: “@名称|说明” 开始一个指令，之后每行一种写法。 */
    public void loadCommands(String text) {
        String cur = null;
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("@@")) {
                String[] p = line.substring(2).split("\\|", 2);
                cur = p[0]; names.put(cur, p[1]); syntax.put(cur, new ArrayList<>());
            } else if (cur != null) {
                List<Param> ps = new ArrayList<>();
                if (!line.equals("-")) for (String w : line.split(" +")) ps.add(param(w));
                syntax.get(cur).add(ps);
            }
        }
        // Keep command suggestions deterministic and alphabetically ordered.
        List<String> sortedNames = new ArrayList<>(names.keySet());
        Collections.sort(sortedNames, String.CASE_INSENSITIVE_ORDER);
        Map<String, String> sorted = new LinkedHashMap<>();
        for (String key : sortedNames) sorted.put(key, names.get(key));
        names.clear();
        names.putAll(sorted);
    }

    private static Param param(String w) {
        Param p = new Param();
        if (w.startsWith("?")) { p.optional = true; w = w.substring(1); }
        if (w.startsWith("<")) {
            String[] x = w.substring(1, w.length() - 1).split(":", 3);
            p.name = x[0]; p.type = x[1]; if (x.length > 2) p.arg = x[2];
        } else { p.literal = true; p.name = w; p.type = "lit"; }
        return p;
    }

    /** dict.txt: “#类别” 开始一类，之后每行 “id=中文名”。 */
    public void loadDict(String text) {
        List<String[]> cur = null;
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#")) { cur = dict.computeIfAbsent(line.substring(1), k -> new ArrayList<>()); continue; }
            int i = line.indexOf('=');
            if (i > 0 && cur != null) cur.add(new String[]{line.substring(0, i), line.substring(i + 1)});
        }
    }

    /** 合并联网获得的条目：已有的 ID 保留原中文名，只追加新 ID。 */
    public synchronized void mergeDict(String kind, Map<String, String> add) {
        List<String[]> l = dict.computeIfAbsent(kind, k -> new ArrayList<>());
        Set<String> have = new HashSet<>();
        for (String[] e : l) have.add(e[0]);
        for (Map.Entry<String, String> e : add.entrySet())
            if (have.add(e.getKey())) l.add(new String[]{e.getKey(), e.getValue()});
    }

    public int count(String kind) { List<String[]> l = dict.get(kind); return l == null ? 0 : l.size(); }

    private static boolean isCoordRun(String s) {
        return s.matches("([~^][-+]?[0-9.]*|[-+]?[0-9.]+)([~^][-+]?[0-9.]*)+");
    }

    /** 返回视频式语法进度：已输入绿色、缺少必填红色、未输入选填蓝色。 */
    public List<SyntaxPart> syntaxProgress(String input) {
        List<SyntaxPart> out = new ArrayList<>();
        String raw = input == null ? "" : input.trim();
        if (raw.startsWith("/")) raw = raw.substring(1);
        if (raw.isEmpty()) {
            return out;
        }
        List<Tok> tokens = tokenize(raw, 0);
        if (tokens.isEmpty()) return out;
        String root = tokens.get(0).s;
        String command = root.toLowerCase(Locale.ROOT);
        List<List<Param>> forms = syntax.get(command);
        if (forms == null) {
            out.add(new SyntaxPart("/" + root, 0));
            out.add(new SyntaxPart("  未收录的指令", 1));
            return out;
        }
        List<Tok> supplied = new ArrayList<>();
        for (int i = 1; i < tokens.size(); i++) {
            Tok t = tokens.get(i);
            if (!t.s.isEmpty()) supplied.add(t);
        }
        List<Param> chosen = forms.get(0);
        int best = -1;
        for (List<Param> form : forms) {
            int score = 0;
            int n = Math.min(form.size(), supplied.size());
            for (int i = 0; i < n; i++) {
                Param p = form.get(i);
                if (p.type.equals("cmd") || p.type.equals("chain") || accepts(p, supplied.get(i).s)) score += 2;
                else if (!p.literal) score++;
            }
            if (score > best) { best = score; chosen = form; }
        }
        out.add(new SyntaxPart("/" + root, 0));
        int suppliedAt = 0;
        for (Param p : chosen) {
            out.add(new SyntaxPart(" ", 0));
            if (suppliedAt < supplied.size()) {
                Tok value = supplied.get(suppliedAt++);
                out.add(new SyntaxPart(value.s, 0));
                if (p.type.equals("pos")) {
                    while (suppliedAt < supplied.size() && suppliedAt < 4 &&
                            (isCoord(supplied.get(suppliedAt).s) || supplied.get(suppliedAt).s.equals("~") || supplied.get(suppliedAt).s.equals("^"))) {
                        out.add(new SyntaxPart(" " + supplied.get(suppliedAt++).s, 0));
                    }
                }
            } else {
                String label = p.optional ? "[" + p.name + "]" : "<" + p.name + ">";
                out.add(new SyntaxPart(label, p.optional ? 2 : 1));
            }
        }
        return out;
    }

    /** 按空格分词；[] {} "" 内的空格不分开；~1~2~3 这类连写坐标会拆开。 */
    static List<Tok> tokenize(String s, int base) {
        List<Tok> out = new ArrayList<>();
        int depth = 0, start = -1; boolean q = false;
        for (int i = 0; i <= s.length(); i++) {
            char c = i < s.length() ? s.charAt(i) : 0;
            boolean end = i == s.length() || (c == ' ' && depth <= 0 && !q);
            if (end) {
                if (start >= 0) add(out, s.substring(start, i), base + start);
                start = -1; continue;
            }
            if (start < 0) start = i;
            if (c == '"' && (i == 0 || s.charAt(i - 1) != '\\')) q = !q;
            else if (!q && (c == '[' || c == '{')) depth++;
            else if (!q && (c == ']' || c == '}')) depth--;
        }
        return out;
    }

    private static void add(List<Tok> out, String t, int at) {
        if (!isCoordRun(t)) { out.add(new Tok(t, at)); return; }
        int from = 0;
        for (int i = 1; i <= t.length(); i++) {
            if (i == t.length() || t.charAt(i) == '~' || t.charAt(i) == '^') {
                out.add(new Tok(t.substring(from, i), at + from)); from = i;
            }
        }
    }

    public Result complete(String input) {
        Result r = new Result();
        int skip = 0;
        while (skip < input.length() && input.charAt(skip) == ' ') skip++;
        if (skip < input.length() && input.charAt(skip) == '/') skip++;
        List<Tok> toks = tokenize(input.substring(skip), skip);
        boolean fresh = toks.isEmpty() || input.endsWith(" ") && endsClean(toks, input);
        if (fresh) toks.add(new Tok("", input.length()));
        command(toks, 0, r, input);
        // 去重
        Set<String> seen = new HashSet<>();
        r.list.removeIf(s -> !seen.add(s.label + "\u0000" + s.insert + "\u0000" + s.from));
        return r;
    }

    private static boolean endsClean(List<Tok> t, String input) {
        Tok last = t.get(t.size() - 1);
        return last.start + last.s.length() < input.length();
    }

    private static String initials(String value) {
        StringBuilder out = new StringBuilder();
        for (String part : value.split("[_\\\\-]")) {
            if (!part.isEmpty()) out.append(Character.toLowerCase(part.charAt(0)));
        }
        return out.toString();
    }

    private void command(List<Tok> t, int i, Result r, String input) {
        Tok head = t.get(i);
        if (i == t.size() - 1) {
            String q = head.s.startsWith("/") ? head.s.substring(1) : head.s;
            int from = head.start + (head.s.startsWith("/") ? 1 : 0);
            String lead = input.substring(0, from).trim().isEmpty() ? "/" : "";
            String ql = q.toLowerCase(Locale.ROOT);
            List<Map.Entry<String, String>> prefix = new ArrayList<>();
            List<Map.Entry<String, String>> abbr = new ArrayList<>();
            List<Map.Entry<String, String>> contains = new ArrayList<>();
            for (Map.Entry<String, String> e : names.entrySet()) {
                String k = e.getKey().toLowerCase(Locale.ROOT);
                if (ql.isEmpty() || k.startsWith(ql)) prefix.add(e);
                else if (!q.isEmpty() && initials(e.getKey()).startsWith(ql)) abbr.add(e);
                else if (!q.isEmpty() && e.getValue().contains(q)) contains.add(e);
            }
            Comparator<Map.Entry<String, String>> byName =
                    Comparator.comparing(x -> x.getKey().toLowerCase(Locale.ROOT));
            prefix.sort(byName); abbr.sort(byName); contains.sort(byName);
            for (Map.Entry<String, String> e : prefix)
                r.list.add(new Sug(dispName(e.getKey()), e.getValue(), lead + e.getKey(), true, from));
            for (Map.Entry<String, String> e : abbr)
                r.list.add(new Sug(dispName(e.getKey()), e.getValue() + " · 首字母匹配", lead + e.getKey(), true, from));
            for (Map.Entry<String, String> e : contains)
                r.list.add(new Sug(dispName(e.getKey()), e.getValue(), lead + e.getKey(), true, from));
            r.hint = "选择或输入指令，支持中文搜索";
            return;
        }
        String name = head.s.startsWith("/") ? head.s.substring(1) : head.s;
        List<List<Param>> forms = syntax.get(name);
        if (forms == null) { r.hint = "未收录的指令：" + name; return; }
        boolean complete = false;
        for (List<Param> f : forms) complete |= match(f, 0, t, i + 1, r, input, name);
        if (r.hint.isEmpty()) r.hint = complete ? "指令已完整，可以复制" : "没有匹配的写法，请检查前面的参数";
    }

    /** 返回 true 表示这种写法能解释已输入的全部内容。 */
    private boolean match(List<Param> f, int pi, List<Tok> t, int ti, Result r, String input, String cmd) {
        int last = t.size() - 1;
        if (pi >= f.size()) return ti >= t.size() || (ti == last && t.get(last).s.isEmpty());
        Param p = f.get(pi);
        if (ti >= t.size()) return p.optional;
        if (p.type.equals("cmd")) { command(t, ti, r, input); return false; }
        if (p.type.equals("rest")) { r.hint = "请填写：" + p.name + "（可包含空格）"; return true; }
        if (p.type.equals("chain")) { command2(t, ti, r, input); return false; }
        if (p.type.equals("pos")) {
            int k = 0;
            while (k < 3 && ti + k < last) { if (!isCoord(t.get(ti + k).s)) return false; k++; }
            if (k < 3) {
                Tok cur = t.get(ti + k);
                if (!cur.s.isEmpty() && !isCoord(cur.s)) return false;
                suggestPos(p, k, cur, r);
                return false;
            }
            return match(f, pi + 1, t, ti + 3, r, input, cmd);
        }
        Tok cur = t.get(ti);
        if (ti == last) {
            jsonDone = false;
            suggest(p, cur, r);
            return (p.optional && cur.s.isEmpty()) || jsonDone;
        }
        if (!accepts(p, cur.s)) return false;
        return match(f, pi + 1, t, ti + 1, r, input, cmd);
    }

    /** execute 的下一段子指令。 */
    private void command2(List<Tok> t, int ti, Result r, String input) {
        for (List<Param> f : syntax.get("execute")) match(f, 0, t, ti, r, input, "execute");
    }

    private static boolean isCoord(String s) { return s.matches("[~^]?[-+]?[0-9]*\\.?[0-9]*") && !s.isEmpty(); }

    private boolean accepts(Param p, String s) {
        switch (p.type) {
            case "lit": return s.equals(p.name);
            case "int": return s.matches("[-+]?[0-9]+");
            case "float": return isCoord(s);
            case "bool": return s.equals("true") || s.equals("false");
            case "enum":
                for (String o : p.arg.split(",")) if (o.split("=")[0].equals(s)) return true;
                return false;
            default: return true;
        }
    }

    private void suggestPos(Param p, int k, Tok cur, Result r) {
        String axis = new String[]{"X", "Y", "Z"}[k];
        r.hint = p.name + " " + axis + " 坐标";
        if (cur.s.isEmpty()) {
            if (k == 0) r.list.add(new Sug("~ ~ ~", "当前位置（一次填入三个坐标）", "~ ~ ~", true, cur.start));
            r.list.add(new Sug("~", "相对坐标", "~", false, cur.start));
            r.list.add(new Sug("^", "朝向坐标", "^", false, cur.start));
        } else {
            // 手动输入的坐标直接生效，不要求点击“确认/下一项”。
            // 只在坐标为空时提供 ~ / ^ 快捷补全。
        }
    }

    private static boolean isAscii(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 127) return false;
        return true;
    }

    /** 英文输入只按开头匹配；中文输入才按名称包含匹配。 */
    private void opt(Result r, Tok cur, String id, String desc) {
        boolean hit = cur.s.isEmpty() || id.startsWith(cur.s)
                || (!isAscii(cur.s) && desc.contains(cur.s));
        if (hit) {
            String cn = LIT_CN.get(id);
            if (cn != null && !cn.isEmpty()) desc = cn;
            r.list.add(new Sug(id, desc, id, true, cur.start));
        }
    }

    /** 字面量的中文含义：先查表，再按“动作+对象”拆词，最后用参数名兜底。 */
    static String litCn(String id) {
        if (id == null || id.isEmpty()) return "";
        String cn = LIT_CN.get(id);
        if (cn != null) return cn;
        cn = LIT_CN.get(id.toLowerCase(java.util.Locale.ROOT));
        if (cn != null) return cn;
        String[] parts = id.split("_");
        if (parts.length > 1) {
            StringBuilder sb = new StringBuilder();
            for (String part : parts) {
                String t = LIT_CN.get(part);
                if (t == null) { sb.setLength(0); break; }
                sb.append(t);
            }
            if (sb.length() > 0) return sb.toString();
        }
        return id;
    }

    private void suggest(Param p, Tok cur, Result r) {
        String tip = (p.optional ? "（可选）" : "") + p.name;
        if (!p.literal) r.hint = "请填写：" + tip;
        switch (p.type) {
            case "lit":
                // 显示这个字面量本身的中文含义；查不到就退回参数名，绝不再出现“子命令”三个字
                opt(r, cur, p.name, litCn(p.name));
                if (r.hint.isEmpty()) r.hint = "请选择：" + litCn(p.name);
                break;
            case "sel": selector(p, cur, r); break;
            case "enum":
                for (String o : p.arg.split(",")) { String[] x = o.split("="); opt(r, cur, x[0], x.length > 1 ? x[1] : p.name); }
                break;
            case "bool": opt(r, cur, "true", "是"); opt(r, cur, "false", "否"); break;
            case "item": case "block": case "entity": case "effect": case "enchant": case "sound": case "particle": case "animation":
                search(p.type, cur.s, cur.start, true, r);
                break;
            case "int": case "float":
                for (String n : (p.arg.isEmpty() ? "1,10,64" : p.arg).split(",")) if (cur.s.isEmpty()) r.list.add(new Sug(n, "常用值", n, true, cur.start));
                break;
            case "json":
                jsonProgress(cur, r);
                break;
            case "state":
                if (cur.s.isEmpty()) r.list.add(new Sug("[]", "方块状态", "[]", true, cur.start));
                break;
            default: break;
        }
    }

    // ---------- JSON 组件：按括号层级逐步解析 ----------
    private static final int E_KEY_OR_END = 0, E_KEY = 1, E_COLON = 2, E_VALUE = 3, E_AFTER = 4, E_VAL_OR_END = 5;
    private static final String[][] COMPONENTS = {
        {"keep_on_death", "死亡时保留物品"}, {"item_lock", "锁定物品"},
        {"can_place_on", "允许放置在指定方块上"}, {"can_destroy", "允许破坏指定方块"}};
    private static final String[][] LOCK_MODES = {
        {"lock_in_inventory", "锁定在物品栏"}, {"lock_in_slot", "锁定在当前格子"}};

    private static class JFrame {
        final char type; final String key; // key：打开这一层时对应的键名
        final Set<String> used = new HashSet<>();
        String pending = ""; int expect;
        JFrame(char type, String key) {
            this.type = type; this.key = key;
            this.expect = type == '{' ? E_KEY_OR_END : E_VAL_OR_END;
        }
        boolean wantsValue() { return expect == E_VALUE || (type == '[' && expect == E_VAL_OR_END); }
    }

    private static String bare(String k) { return k.startsWith("minecraft:") ? k.substring(10) : k; }

    /** 某一层对象里还能填写的键。 */
    private static List<String[]> keysFor(JFrame f, int depth) {
        List<String[]> out = new ArrayList<>();
        if (depth == 1) {
            for (String[] c : COMPONENTS) if (!f.used.contains("minecraft:" + c[0]) && !f.used.contains(c[0])) out.add(new String[]{"minecraft:" + c[0], c[1]});
        } else {
            String comp = bare(f.key);
            String k = null, d = null;
            if (comp.equals("can_place_on") || comp.equals("can_destroy")) { k = "blocks"; d = "方块 ID 列表"; }
            else if (comp.equals("item_lock")) { k = "mode"; d = "锁定模式"; }
            if (k != null && !f.used.contains(k)) out.add(new String[]{k, d});
        }
        return out;
    }

    private void jsonProgress(Tok cur, Result r) {
        String s = cur.s;
        int base = cur.start;
        int at = base + s.length();
        if (s.isEmpty()) {
            r.hint = "输入 { 开始逐层填写物品组件";
            r.list.add(new Sug("{", "开始 JSON 组件对象", "{", false, at));
            return;
        }
        Deque<JFrame> st = new ArrayDeque<>();
        boolean bad = false, done = false;
        int strFrom = -1; StringBuilder str = null; // 未结束的字符串
        for (int i = 0; i < s.length() && !bad; i++) {
            char c = s.charAt(i);
            if (str != null) {
                if (c == '\\' && i + 1 < s.length()) { str.append(s.charAt(++i)); continue; }
                if (c != '"') { str.append(c); continue; }
                String val = str.toString(); str = null; strFrom = -1;
                JFrame top = st.peek();
                if (top == null) { bad = true; break; }
                if (top.type == '{' && (top.expect == E_KEY_OR_END || top.expect == E_KEY)) {
                    top.pending = val; top.used.add(val); top.expect = E_COLON;
                } else if (top.wantsValue()) top.expect = E_AFTER;
                else bad = true;
                continue;
            }
            if (Character.isWhitespace(c)) continue;
            JFrame top = st.peek();
            if (c == '"') { str = new StringBuilder(); strFrom = base + i; continue; }
            if (c == '{' || c == '[') {
                if (top == null) { if (c == '{' && !done && i == 0) st.push(new JFrame('{', "")); else bad = true; }
                else if (top.wantsValue()) st.push(new JFrame(c, top.type == '{' ? top.pending : top.key));
                else bad = true;
                continue;
            }
            if (c == '}' || c == ']') {
                if (top == null || top.type != (c == '}' ? '{' : '[')
                        || !(top.expect == E_AFTER || (top.type == '{' ? top.expect == E_KEY_OR_END : top.expect == E_VAL_OR_END))) { bad = true; continue; }
                st.pop();
                JFrame up = st.peek();
                if (up == null) done = true; else up.expect = E_AFTER;
                continue;
            }
            if (c == ',') {
                if (top == null || top.expect != E_AFTER) { bad = true; continue; }
                top.expect = top.type == '{' ? E_KEY : E_VALUE;
                continue;
            }
            if (c == ':') {
                if (top == null || top.type != '{' || top.expect != E_COLON) { bad = true; continue; }
                top.expect = E_VALUE;
                continue;
            }
            // 数字、true/false 等普通值
            if (top != null && top.wantsValue()) {
                while (i + 1 < s.length() && ",}] \t".indexOf(s.charAt(i + 1)) < 0) i++;
                top.expect = E_AFTER;
            } else bad = true;
        }
        if (bad) { r.hint = "JSON 格式有误：请检查括号、逗号和冒号"; return; }
        if (done && st.isEmpty() && str == null) {
            jsonDone = true;
            r.hint = "组件 JSON 已完整，可以复制";
            return;
        }
        JFrame top = st.peek();
        int depth = st.size();
        if (top == null) { r.hint = "JSON 格式有误：请以 { 开头"; return; }

        // 正在输入一个未结束的字符串：按已输入内容过滤
        if (str != null) {
            String part = str.toString();
            if (top.type == '[' && bare(top.key).equals("blocks") && top.wantsValue()) {
                r.hint = "选择方块 ID（只匹配开头；也可以手动输入）";
                blockChoices(r, part, strFrom);
            } else if (top.type == '{' && (top.expect == E_KEY_OR_END || top.expect == E_KEY)) {
                r.hint = "选择名称";
                for (String[] k : keysFor(top, depth))
                    if (k[0].startsWith(part) || bare(k[0]).startsWith(part))
                        r.list.add(new Sug(k[0], k[1], "\"" + k[0] + "\":", false, strFrom));
            } else if (top.type == '{' && top.wantsValue() && bare(top.pending).equals("mode")) {
                r.hint = "选择锁定方式";
                for (String[] m : LOCK_MODES) if (m[0].startsWith(part)) r.list.add(new Sug(m[0], m[1], "\"" + m[0] + "\"", false, strFrom));
            } else r.hint = "正在输入文字";
            return;
        }

        if (top.type == '[') {
            if (top.wantsValue()) {
                r.hint = "选择方块 ID；也可以直接手动输入";
                blockChoices(r, "", at);
                if (top.expect == E_VAL_OR_END) r.list.add(new Sug("]", "结束方块列表", "]", false, at));
            } else { // E_AFTER
                r.hint = "方块 ID 已输入；继续添加或结束列表";
                r.list.add(new Sug(",", "添加另一个方块", ",", false, at));
                r.list.add(new Sug("]", "结束方块列表", "]", false, at));
            }
            return;
        }
        switch (top.expect) {
            case E_KEY_OR_END: case E_KEY: {
                List<String[]> keys = keysFor(top, depth);
                r.hint = depth == 1 ? "选择组件名称（也可以继续手动输入）" : "选择 " + bare(top.key) + " 的字段";
                for (String[] k : keys) r.list.add(new Sug(k[0], k[1], "\"" + k[0] + "\":", false, at));
                if (top.expect == E_KEY_OR_END) r.list.add(new Sug("}", "结束当前对象", "}", false, at));
                if (keys.isEmpty() && top.expect == E_KEY) r.hint = "没有更多可填写的字段";
                break;
            }
            case E_COLON:
                r.hint = "输入冒号 :";
                r.list.add(new Sug(":", "键值分隔符", ":", false, at));
                break;
            case E_VALUE: {
                String key = bare(top.pending);
                if (key.equals("blocks")) { r.hint = "输入 [ 开始方块 ID 列表"; r.list.add(new Sug("[", "开始数组", "[", false, at)); }
                else if (key.equals("mode")) {
                    r.hint = "选择锁定方式";
                    for (String[] m : LOCK_MODES) r.list.add(new Sug(m[0], m[1], "\"" + m[0] + "\"", false, at));
                } else { r.hint = "输入 { 开始 " + key + " 对象"; r.list.add(new Sug("{", "开始对象", "{", false, at)); }
                break;
            }
            default: { // E_AFTER
                boolean more = !keysFor(top, depth).isEmpty();
                r.hint = "已填写完毕；" + (more ? "可输入逗号添加下一项，或" : "") + "结束当前对象";
                if (more) r.list.add(new Sug(",", "添加下一项", ",", false, at));
                r.list.add(new Sug("}", "结束当前对象", "}", false, at));
            }
        }
    }

    /** 方块 ID 候选：只匹配开头。from 是替换起点（字符串引号处或光标处）。 */
    private void blockChoices(Result r, String part, int from) {
        List<String[]> blocks = dict.get("block");
        if (blocks == null) return;
        String k = part.toLowerCase(Locale.ROOT);
        if (k.startsWith("minecraft:")) k = k.substring(10);
        boolean latin = isAscii(part);
        List<String[]> sorted = new ArrayList<>(blocks);
        sorted.sort(Comparator.comparing(x -> x[0]));
        for (String[] b : sorted) {
            boolean hit = k.isEmpty() || (latin ? b[0].startsWith(k) : b[1].contains(part));
            if (!hit) continue;
            Sug sug = new Sug(b[1], b[0], "\"" + b[0] + "\"", false, from);
            sug.icon = b[0];
            r.list.add(sug);
        }
    }

    private void json(Result r, Tok cur, String v, String d) { r.list.add(new Sug(d, v, v, true, cur.start)); }

    private void typed(Result r, Tok cur, String d) {
        if (!cur.s.isEmpty()) r.list.add(new Sug(cur.s, d, cur.s, true, cur.start));
    }

    /**
     * 英文输入：只列出以输入内容开头的 ID（输入 p 不会再出现 apple）；输入 2 个以上字母时，
     * 也支持单词首字母缩写（如 ds → diamond_sword），但第一个字母必须相同。
     * 中文输入：名称以它开头的排前面，其次是名称里包含它的。
     */
    private void search(String kind, String q, int from, boolean space, Result r) {
        List<String[]> l = dict.get(kind);
        if (l == null) return;
        String k = q.toLowerCase(Locale.ROOT);
        String namespace = "";
        if (k.startsWith("minecraft:")) { namespace = "minecraft:"; k = k.substring(10); }
        boolean latin = isAscii(q);
        // 三档：前缀匹配（最前）→ 中文前缀/首字母 → 仅包含（最后）
        List<String[]> primary = new ArrayList<>(), abbr = new ArrayList<>(), contains = new ArrayList<>();
        synchronized (this) {
            for (String[] e : l) {
                String id = e[0].toLowerCase(Locale.ROOT);
                if (k.isEmpty()) { primary.add(e); continue; }
                if (id.startsWith(k) || (!latin && e[1].startsWith(q))) { primary.add(e); continue; }
                if (!latin && e[1].contains(q)) { contains.add(e); continue; }
                if (latin) {
                    // 英文：只把"包含该片段"的放最后，不再让首字母缩写插到前缀前面
                    int at = id.indexOf(k);
                    if (at > 0) { contains.add(e); continue; }
                    if (k.length() >= 2 && id.charAt(0) == k.charAt(0) && initials(e[0]).startsWith(k)) {
                        contains.add(e);
                    }
                }
            }
        }
        Comparator<String[]> byId = Comparator.comparing(a -> a[0].toLowerCase(Locale.ROOT));
        primary.sort(byId); abbr.sort(byId); contains.sort(byId);
        boolean icons = kind.equals("item") || kind.equals("block") || kind.equals("entity");
        for (String[] e : primary) addSug(r, icons, kind, e[1], e[0], namespace + e[0], space, from, e[0]);
        for (String[] e : abbr) addSug(r, icons, kind, e[1], e[0] + " · 首字母匹配", namespace + e[0], space, from, e[0]);
        for (String[] e : contains) addSug(r, icons, kind, e[1], e[0], namespace + e[0], space, from, e[0]);
    }

    private static void addSug(Result r, boolean icons, String kind, String label, String desc, String insert, boolean space, int from, String id) {
        Sug s = new Sug(label, desc, insert, space, from);
        // air 的贴图是全透明的，给它图标位置只会显示成一块空白，干脆不给图标
        if (icons && !"air".equals(id)) s.icon = id;
        // sound 类型的条目，保留声音 ID 用于试听按钮
        if ("sound".equals(kind)) s.sound = id;
        r.list.add(s);
    }

    private static final String[][] SELECTORS = {
        {"@s", "自己"}, {"@p", "最近的玩家"}, {"@a", "所有玩家"}, {"@r", "随机玩家"}, {"@e", "所有实体"}, {"@initiator", "NPC 对话的玩家"}};
    private static final String[][] KEYS = {
        {"type", "实体类型"}, {"name", "名称"}, {"tag", "标签"}, {"r", "最大半径"}, {"rm", "最小半径"}, {"c", "数量上限"},
        {"m", "游戏模式"}, {"x", "起点X"}, {"y", "起点Y"}, {"z", "起点Z"}, {"dx", "X范围"}, {"dy", "Y范围"}, {"dz", "Z范围"},
        {"l", "最高等级"}, {"lm", "最低等级"}, {"rx", "最大俯仰角"}, {"rxm", "最小俯仰角"}, {"ry", "最大偏航角"}, {"rym", "最小偏航角"},
        {"scores", "记分板分数"}, {"hasitem", "拥有物品"}, {"family", "实体族"}, {"haspermission", "输入权限"}, {"has_property", "实体属性"}};

    private void selector(Param p, Tok cur, Result r) {
        String s = cur.s;
        int open = s.indexOf('[');
        if (open < 0) {
            boolean exact = false;
            for (String[] x : SELECTORS) exact |= x[0].equals(s);
            if (exact) {
                r.hint = "目标选择器已输入；可直接继续输入下一项，也可添加筛选参数";
                r.list.add(new Sug("添加筛选参数 [ ]", "按类型、名称、半径等筛选", "[", false, cur.start + s.length()));
                return;
            }
            for (String[] x : SELECTORS)
                if (x[0].startsWith(s) || x[1].contains(s)) r.list.add(new Sug(x[0], x[1], x[0], false, cur.start));
            return;
        }
        if (s.endsWith("]")) { r.list.add(new Sug("下一项", "确认 " + s, s, true, cur.start)); return; }
        // 找到最后一个顶层参数
        int depth = 0, seg = open + 1;
        for (int i = open + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') depth--;
            else if (c == ',' && depth == 0) seg = i + 1;
        }
        String part = s.substring(seg);
        int eq = part.indexOf('=');
        if (eq < 0) {
            r.hint = "选择选择器参数";
            for (String[] k : KEYS)
                if (k[0].startsWith(part) || (!part.isEmpty() && k[1].contains(part))) {
                    String ins = k[0] + (k[0].equals("scores") || k[0].equals("has_property") ? "={" : "=");
                    r.list.add(new Sug(k[0], k[1], ins, false, cur.start + seg));
                }
            if (part.isEmpty()) r.list.add(new Sug("]", "结束参数", "]", true, cur.start + s.length()));
            return;
        }
        String key = part.substring(0, eq), val = part.substring(eq + 1);
        int vf = cur.start + seg + eq + 1;
        r.hint = "填写参数 " + key + " 的值（开头加 ! 表示排除）";
        if (val.startsWith("!")) { val = val.substring(1); vf++; }
        if (key.equals("type")) search("entity", val, vf, false, r);
        if (key.equals("m")) for (String m : new String[]{"survival=生存", "creative=创造", "adventure=冒险", "spectator=旁观"}) {
            String[] x = m.split("="); if (x[0].startsWith(val) || x[1].contains(val)) r.list.add(new Sug(x[1], x[0], x[0], false, vf));
        }
        if (!val.isEmpty()) {
            r.list.add(0, new Sug("继续添加参数  ,", "当前值 " + val, ",", false, cur.start + s.length()));
            r.list.add(1, new Sug("结束参数  ]", "完成选择器", "]", true, cur.start + s.length()));
        }
    }

    /** 应用一条建议，返回新的输入内容。 */
    public static String apply(String input, Sug s) {
        int from = Math.min(s.from, input.length());
        String head = input.substring(0, from);
        return head + s.insert + (s.space ? " " : "");
    }

    /** 把旧 ID 显示为新中文名，如 horsearmoriron -> iron_horse_armor */
    private static String dispName(String id) {
        return switch (id) {
            case "horsearmoriron" -> "iron_horse_armor";
            case "horsearmordiamond" -> "diamond_horse_armor";
            case "horsearmorgold" -> "golden_horse_armor";
            case "horsearmorleather" -> "leather_horse_armor";
            default -> id;
        };
    }
}
