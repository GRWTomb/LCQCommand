package com.lcq.command;

import java.util.*;

/** 指令解析与补全引擎。纯 Java，不依赖 Android。 */
public class Cmd {
    public static class Sug {
        public final String label, desc, insert;
        public final boolean space; // 插入后是否自动加空格
        public final int from;      // 替换起点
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
    private final Map<String, List<List<Param>>> syntax = new HashMap<>();
    private final Map<String, List<String[]>> dict = new HashMap<>();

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
            out.add(new SyntaxPart("输入指令根", 1));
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
            for (Map.Entry<String, String> e : names.entrySet()) {
                if (e.getKey().toLowerCase(Locale.ROOT).startsWith(q.toLowerCase(Locale.ROOT))
                        || (!q.isEmpty() && initials(e.getKey()).startsWith(q.toLowerCase(Locale.ROOT)))
                        || (!q.isEmpty() && e.getValue().contains(q)))
                    r.list.add(new Sug(e.getKey(), e.getValue(), lead + e.getKey(), true, from));
            }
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
            suggest(p, cur, r);
            return p.optional && cur.s.isEmpty();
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

    private void opt(Result r, Tok cur, String id, String desc) {
        if (id.startsWith(cur.s) || (!cur.s.isEmpty() && (desc.contains(cur.s) || id.contains(cur.s))))
            r.list.add(new Sug(id, desc, id, true, cur.start));
    }

    private void suggest(Param p, Tok cur, Result r) {
        String tip = (p.optional ? "（可选）" : "") + p.name;
        if (!p.literal) r.hint = "请填写：" + tip;
        switch (p.type) {
            case "lit": opt(r, cur, p.name, "子命令"); if (r.hint.isEmpty()) r.hint = "请选择子命令或参数"; break;
            case "sel": selector(p, cur, r); break;
            case "enum":
                for (String o : p.arg.split(",")) { String[] x = o.split("="); opt(r, cur, x[0], x.length > 1 ? x[1] : p.name); }
                break;
            case "bool": opt(r, cur, "true", "是"); opt(r, cur, "false", "否"); break;
            case "item": case "block": case "entity": case "effect": case "enchant": case "sound": case "particle":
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

    private void jsonProgress(Tok cur, Result r) {
        String s = cur.s;
        int at = cur.start + s.length();
        if (s.isEmpty()) {
            r.hint = "输入 { 开始逐层填写物品组件";
            r.list.add(new Sug("{", "开始 JSON 组件对象", "{", false, at));
            return;
        }
        if (s.equals("{")) {
            r.hint = "选择组件名称（也可以继续手动输入）";
            r.list.add(new Sug("minecraft:keep_on_death", "死亡时保留物品", "\"minecraft:keep_on_death\":", false, at));
            r.list.add(new Sug("minecraft:item_lock", "锁定物品", "\"minecraft:item_lock\":", false, at));
            r.list.add(new Sug("minecraft:can_place_on", "允许放置在指定方块上", "\"minecraft:can_place_on\":", false, at));
            r.list.add(new Sug("minecraft:can_destroy", "允许破坏指定方块", "\"minecraft:can_destroy\":", false, at));
            r.list.add(new Sug("}", "结束组件对象", "}", false, at));
            return;
        }
        if (s.endsWith("\":")) {
            if (s.contains("keep_on_death")) {
                r.hint = "继续输入 keep_on_death 的组件对象";
                r.list.add(new Sug("{", "开始组件对象", "{", false, at));
            } else if (s.contains("item_lock")) {
                r.hint = "继续输入 item_lock 的组件对象";
                r.list.add(new Sug("{", "开始锁定设置", "{", false, at));
            } else if (s.contains("can_place_on") || s.contains("can_destroy")) {
                r.hint = "继续输入方块限制对象";
                r.list.add(new Sug("{", "开始方块限制", "{", false, at));
            }
            return;
        }
        if (s.endsWith("{") && s.contains("item_lock")) {
            r.hint = "选择锁定模式";
            r.list.add(new Sug("mode", "锁定模式", "\"mode\":", false, at));
            r.list.add(new Sug("}", "结束对象", "}", false, at));
            return;
        }
        if (s.endsWith("\"mode\":")) {
            r.hint = "选择锁定方式";
            r.list.add(new Sug("lock_in_inventory", "锁定在物品栏", "\"lock_in_inventory\"", false, at));
            r.list.add(new Sug("lock_in_slot", "锁定在当前格子", "\"lock_in_slot\"", false, at));
            return;
        }
        if (s.endsWith("{") && (s.contains("can_place_on") || s.contains("can_destroy"))) {
            r.hint = "选择 blocks 列表";
            r.list.add(new Sug("blocks", "方块 ID 列表", "\"blocks\":", false, at));
            r.list.add(new Sug("}", "结束对象", "}", false, at));
            return;
        }
        if (s.endsWith("\"blocks\":")) {
            r.hint = "输入 [ 开始方块 ID 列表";
            r.list.add(new Sug("[", "开始数组", "[", false, at));
            return;
        }
        if (s.endsWith("[")) {
            r.hint = "输入方块 ID；也可以直接手动输入";
            List<String[]> blocks = dict.get("block");
            if (blocks != null) {
                List<String[]> sorted = new ArrayList<>(blocks);
                sorted.sort(Comparator.comparing(x -> x[0]));
                for (String[] block : sorted) {
                    r.list.add(new Sug(block[1], block[0], "\"" + block[0] + "\"", false, at));
                }
            }
            r.list.add(new Sug("]", "结束方块列表", "]", false, at));
            return;
        }
        if (s.endsWith("\"lock_in_inventory\"") || s.endsWith("\"lock_in_slot\"")) {
            r.hint = "结束 item_lock 对象";
            r.list.add(new Sug("}", "结束 item_lock", "}", false, at));
            return;
        }
        if (s.contains("keep_on_death") && s.endsWith("{")) {
            r.hint = "结束 keep_on_death 对象";
            r.list.add(new Sug("}", "结束组件对象", "}", false, at));
            return;
        }
        if (s.contains("\"blocks\":[") && s.endsWith("\"")) {
            r.hint = "方块 ID 已输入；继续添加或结束数组";
            r.list.add(new Sug("]", "结束方块列表", "]", false, at));
            r.list.add(new Sug(",", "添加另一个方块", ",", false, at));
            return;
        }
        if (s.endsWith("]") && s.contains("\"blocks\":[")) {
            r.hint = "结束方块限制对象";
            r.list.add(new Sug("}", "结束组件对象", "}", false, at));
            return;
        }
        if (s.endsWith("}")) {
            r.hint = "组件已填写；可输入逗号添加下一个组件，或结束";
            r.list.add(new Sug(",", "添加下一个组件", ",", false, at));
            r.list.add(new Sug("}", "结束 JSON 对象", "}", false, at));
        }
    }

    private void json(Result r, Tok cur, String v, String d) { r.list.add(new Sug(d, v, v, true, cur.start)); }

    private void typed(Result r, Tok cur, String d) {
        if (!cur.s.isEmpty()) r.list.add(new Sug(cur.s, d, cur.s, true, cur.start));
    }

    private void search(String kind, String q, int from, boolean space, Result r) {
        List<String[]> l = dict.get(kind);
        if (l == null) return;
        String k = q.toLowerCase().replace("minecraft:", "");
        List<Sug> later = new ArrayList<>();
        List<String[]> primary = new ArrayList<>(), initials = new ArrayList<>(), laterRows = new ArrayList<>();
        for (String[] e : l) {
            String id = e[0].toLowerCase(Locale.ROOT);
            String abbr = initials(e[0]);
            if (id.startsWith(k) || e[1].startsWith(q)) primary.add(e);
            else if (!k.isEmpty() && abbr.startsWith(k)) initials.add(e);
            else if (id.contains(k) || e[1].contains(q)) laterRows.add(e);
        }
        Comparator<String[]> byId = Comparator.comparing(a -> a[0].toLowerCase(Locale.ROOT));
        primary.sort(byId); initials.sort(byId); laterRows.sort(byId);
        String namespace = q.toLowerCase(Locale.ROOT).startsWith("minecraft:") ? "minecraft:" : "";
        for (String[] e : primary) r.list.add(new Sug(e[1], e[0], namespace + e[0], space, from));
        for (String[] e : initials) r.list.add(new Sug(e[1], e[0] + " · 首字母匹配", namespace + e[0], space, from));
        for (String[] e : laterRows) r.list.add(new Sug(e[1], e[0], namespace + e[0], space, from));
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
}
