package com.lcq.command;

import java.util.*;
import java.util.regex.Pattern;

/** 指令解析与补全引擎。参考 CHelper 的搜索/补全/引导架构，纯 Java，不依赖 Android。 */
public class Cmd {
    public static class Sug {
        public final String label, desc, insert;
        public final boolean space;
        public final int from;
        public String icon;
        public String sound;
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
        public final int state; // 0=entered(green), 1=required-missing(red), 2=optional-missing(blue)
        SyntaxPart(String text, int state) { this.text = text; this.state = state; }
    }
    static class Tok { final String s; final int start; Tok(String s, int start) { this.s = s; this.start = start; } }
    static class Param {
        String name, type = "", arg = "";
        boolean optional, literal;
    }

    public final Map<String, String> names = new LinkedHashMap<>();
    private static final Map<String, String> LIT_CN = new LinkedHashMap<>();
    static {
        LIT_CN.put("set", "设置"); LIT_CN.put("clear", "清除"); LIT_CN.put("fade", "淡出/渐隐");
        LIT_CN.put("add", "添加"); LIT_CN.put("remove", "移除"); LIT_CN.put("remove_all", "全部移除");
        LIT_CN.put("list", "列表"); LIT_CN.put("on_area_loaded", "区域加载时"); LIT_CN.put("run", "运行指令");
        LIT_CN.put("as", "以…身份"); LIT_CN.put("at", "在…位置"); LIT_CN.put("positioned", "定位");
        LIT_CN.put("rotated", "旋转"); LIT_CN.put("facing", "面向"); LIT_CN.put("in", "维度");
        LIT_CN.put("align", "对齐轴"); LIT_CN.put("anchored", "锚点"); LIT_CN.put("if", "当满足条件");
        LIT_CN.put("unless", "当不满足条件"); LIT_CN.put("entity", "实体"); LIT_CN.put("block", "方块");
        LIT_CN.put("score", "记分板"); LIT_CN.put("blocks", "方块区域"); LIT_CN.put("start_riding", "开始骑乘");
        LIT_CN.put("stop_riding", "停止骑乘"); LIT_CN.put("evict_riders", "驱逐骑乘者"); LIT_CN.put("summon_rider", "召唤骑乘者");
        LIT_CN.put("summon_ride", "召唤坐骑"); LIT_CN.put("play", "播放"); LIT_CN.put("queue", "排队");
        LIT_CN.put("stop", "停止"); LIT_CN.put("volume", "音量"); LIT_CN.put("save", "保存");
        LIT_CN.put("load", "加载"); LIT_CN.put("delete", "删除"); LIT_CN.put("open", "打开");
        LIT_CN.put("change", "更改"); LIT_CN.put("op", "给予管理员"); LIT_CN.put("deop", "撤销管理员");
        LIT_CN.put("kick", "踢出玩家"); LIT_CN.put("query", "查询"); LIT_CN.put("attach", "附接");
        LIT_CN.put("detach", "分离"); LIT_CN.put("biome", "生物群系"); LIT_CN.put("circle", "圆形区域");
        LIT_CN.put("color", "颜色"); LIT_CN.put("dummy", "占位（不计分）"); LIT_CN.put("give", "给予分数");
        LIT_CN.put("loot", "战利品"); LIT_CN.put("matches", "匹配"); LIT_CN.put("objectives", "记分项");
        LIT_CN.put("operation", "运算"); LIT_CN.put("players", "玩家"); LIT_CN.put("pos", "坐标");
        LIT_CN.put("push", "推挤"); LIT_CN.put("random", "随机"); LIT_CN.put("replace", "替换");
        LIT_CN.put("reset", "重置"); LIT_CN.put("rot", "旋转角"); LIT_CN.put("setdisplay", "设置显示位置");
        LIT_CN.put("shake", "屏幕震动"); LIT_CN.put("slot.container", "容器槽位"); LIT_CN.put("spawn", "生成点");
        LIT_CN.put("structure", "结构"); LIT_CN.put("test", "测试"); LIT_CN.put("time", "时间");
        LIT_CN.put("times", "次数"); LIT_CN.put("view", "视角");
    }

    final Map<String, List<List<Param>>> syntax = new HashMap<>();
    final Map<String, List<String[]>> dict = new HashMap<>();

    /** 嵌套对象参数的可用子键：hasitem/scores/has_property 等都走这里。 */
    static final Map<String, List<String[]>> NESTED_SUB_KEYS = new LinkedHashMap<>();
    /** 值是 { } 对象的选择器参数。hasitem 子键固定；scores / has_property / haspermission 的子键是自定义名称。 */
    static final Set<String> OBJ_KEYS = new HashSet<>(Arrays.asList("hasitem", "scores", "has_property", "haspermission"));
    static {
        List<String[]> hasitem = new ArrayList<>();
        hasitem.add(new String[]{"item", "物品 ID"});
        hasitem.add(new String[]{"quantity", "数量"});
        hasitem.add(new String[]{"data", "附加数据值"});
        hasitem.add(new String[]{"location", "检查位置"});
        hasitem.add(new String[]{"slot", "指定槽位"});
        NESTED_SUB_KEYS.put("hasitem", hasitem);
    }

    static final String[] SLOT_IDS = {
        "slot.weapon.mainhand", "slot.weapon.offhand",
        "slot.armor.head", "slot.armor.chest", "slot.armor.legs", "slot.armor.feet",
        "slot.hotbar", "slot.inventory", "slot.enderchest", "slot.saddle"
    };
    private static final String[] SLOT_CN = {
        "惯用手栏", "副手", "头盔", "胸甲", "护腿", "靴子",
        "快捷栏", "物品栏", "末影箱", "马鞍栏"
    };

    static final String[] LOCATION_IDS = {
        "slot.armor", "slot.armor.body", "slot.armor.chest", "slot.armor.feet",
        "slot.armor.head", "slot.armor.legs", "slot.chest", "slot.enderchest",
        "slot.hotbar", "slot.inventory", "slot.saddle", "slot.weapon.mainhand", "slot.weapon.offhand"
    };
    static final String[] LOCATION_CN = {
        "马铠槽", "身体装备栏位", "胸甲", "靴子", "头盔", "护腿", "箱子栏位",
        "玩家末影箱物品栏", "快捷栏", "物品栏", "马鞍槽位", "惯用手栏位", "副手"
    };

    /** JSON 组件逐层可用键。模仿 CHelper 的 JSON 参数引导。 */
    private static final String[][] JSON_COMPONENTS = {
        {"minecraft:can_place_on", "允许放置在指定方块上"},
        {"minecraft:can_destroy", "允许破坏指定方块"},
        {"minecraft:item_lock", "锁定物品"},
        {"minecraft:keep_on_death", "死亡时保留物品"}
    };
    private static final String[][] LOCK_MODES = {
        {"lock_in_inventory", "锁定在物品栏"}, {"lock_in_slot", "锁定在当前格子"}
    };

    static final String[][] SELECTORS = {
        {"@s", "自己"}, {"@p", "最近的玩家"}, {"@a", "所有玩家"}, {"@r", "随机玩家"}, {"@e", "所有实体"}, {"@initiator", "NPC 对话的玩家"}
    };

    static final String[][] KEYS = {
        {"type", "实体类型"}, {"name", "名称"}, {"tag", "标签"}, {"r", "最大半径"}, {"rm", "最小半径"}, {"c", "数量上限"},
        {"m", "游戏模式"}, {"x", "起点X"}, {"y", "起点Y"}, {"z", "起点Z"}, {"dx", "X范围"}, {"dy", "Y范围"}, {"dz", "Z范围"},
        {"l", "最高等级"}, {"lm", "最低等级"}, {"rx", "最大俯仰角"}, {"rxm", "最小俯仰角"}, {"ry", "最大偏航角"}, {"rym", "最小偏航角"},
        {"scores", "记分板分数"}, {"hasitem", "拥有物品"}, {"family", "实体族"}, {"haspermission", "输入权限"}, {"has_property", "实体属性"}
    };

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

    public List<SyntaxPart> syntaxProgress(String input) {
        List<SyntaxPart> out = new ArrayList<>();
        String raw = input == null ? "" : input.trim();
        if (raw.startsWith("/")) raw = raw.substring(1);
        if (raw.isEmpty()) return out;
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

    static List<Tok> tokenize(String s, int base) {
        List<Tok> out = new ArrayList<>();
        int depth = 0, start = -1; boolean q = false;
        for (int i = 0; i <= s.length(); i++) {
            char c = i < s.length() ? s.charAt(i) : 0;
            boolean end = i == s.length() || (c == ' ' && depth <= 0 && !q);
            if (end) {
                if (start >= 0) out.add(new Tok(s.substring(start, i), base + start));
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

    /** 错误检查：返回整条指令里最靠前的错误（空表示没发现问题）。 */
    public List<Lint.Err> lint(String input) { return Lint.run(this, input); }

    public Result complete(String input) {
        Result r = new Result();
        int skip = 0;
        while (skip < input.length() && input.charAt(skip) == ' ') skip++;
        if (skip < input.length() && input.charAt(skip) == '/') skip++;
        List<Tok> toks = tokenize(input.substring(skip), skip);
        boolean fresh = toks.isEmpty() || (input.endsWith(" ") && endsClean(toks, input));
        if (fresh) toks.add(new Tok("", input.length()));
        collectSuggestions(toks, 0, r, input);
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

    static boolean isAscii(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 127) return false;
        return true;
    }

    static boolean isCoord(String s) { return s.matches("[~^]?[-+]?[0-9]*\\.?[0-9]*") && !s.isEmpty(); }

    private static boolean accepts(Param p, String s) {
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

    private static void opt(Result r, Tok cur, String id, String desc) {
        boolean hit = cur.s.isEmpty() || id.startsWith(cur.s) || id.contains(cur.s)
                || (!isAscii(cur.s) && desc.contains(cur.s));
        if (hit) {
            String cn = LIT_CN.get(id);
            if (cn != null && !cn.isEmpty()) desc = cn;
            r.list.add(new Sug(id, desc, id, true, cur.start));
        }
    }

    static String litCn(String id) {
        if (id == null || id.isEmpty()) return "";
        String cn = LIT_CN.get(id);
        if (cn != null) return cn;
        cn = LIT_CN.get(id.toLowerCase(Locale.ROOT));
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

    private void collectSuggestions(List<Tok> t, int i, Result r, String input) {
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
            Comparator<Map.Entry<String, String>> byName = Comparator.comparing(x -> x.getKey().toLowerCase(Locale.ROOT));
            prefix.sort(byName); abbr.sort(byName); contains.sort(byName);
            for (Map.Entry<String, String> e : prefix)
                r.list.add(new Sug(e.getKey(), e.getValue(), lead + e.getKey(), true, from));
            for (Map.Entry<String, String> e : abbr)
                r.list.add(new Sug(e.getKey(), e.getValue() + " · 首字母匹配", lead + e.getKey(), true, from));
            for (Map.Entry<String, String> e : contains)
                r.list.add(new Sug(e.getKey(), e.getValue(), lead + e.getKey(), true, from));
            r.hint = "选择或输入指令，支持中文搜索";
            return;
        }
        String name = head.s.startsWith("/") ? head.s.substring(1) : head.s;
        List<List<Param>> forms = syntax.get(name);
        if (forms == null) { r.hint = "未收录的指令：" + name; return; }
        boolean complete = false;
        for (List<Param> f : forms) complete |= matchForm(f, 0, t, i + 1, r, input, name);
        if (r.hint.isEmpty()) r.hint = complete ? "指令已完整，可以复制" : "没有匹配的写法，请检查前面的参数";
    }

    private boolean matchForm(List<Param> f, int pi, List<Tok> t, int ti, Result r, String input, String cmd) {
        int last = t.size() - 1;
        if (pi >= f.size()) return ti >= t.size() || (ti == last && t.get(last).s.isEmpty());
        Param p = f.get(pi);
        // 没有继续输入时，可以省略剩余的选填参数；但只要开始填写某一项，就不能跳过它。
        if (ti >= t.size()) return allOptionalFrom(f, pi);
        if (p.type.equals("cmd")) { collectSuggestions(t, ti, r, input); return false; }
        if (p.type.equals("rest")) { r.hint = "请填写：" + p.name + "（可包含空格）"; return true; }
        if (p.type.equals("chain")) {
            List<List<Param>> forms = syntax.get(cmd);
            boolean any = false;
            if (forms != null) for (List<Param> f2 : forms) any |= matchForm(f2, 0, t, ti, r, input, cmd);
            if (ti == t.size() - 1 && t.get(ti).s.isEmpty()) r.hint = "选择下一个执行条件，或输入 run 运行指令";
            return any;
        }
        if (p.type.equals("pos")) {
            int k = 0;
            while (k < 3 && ti + k < last) { if (!isCoord(t.get(ti + k).s)) return false; k++; }
            if (k < 3) {
                Tok cur = t.get(ti + k);
                if (!cur.s.isEmpty() && !isCoord(cur.s)) return false;
                suggestPos(p, k, cur, r);
                return false;
            }
            return matchForm(f, pi + 1, t, ti + 3, r, input, cmd);
        }
        Tok cur = t.get(ti);
        if (ti == last) {
            suggestParam(p, cur, r);
            // 光标停在空参数处时显示当前参数；不再越过它展示后续选填参数。
            return cur.s.isEmpty() && allOptionalFrom(f, pi);
        }
        // 严格顺序：当前参数不匹配就报错，不能把同一个 token 交给后面的选填参数。
        if (!accepts(p, cur.s)) return false;
        return matchForm(f, pi + 1, t, ti + 1, r, input, cmd);
    }

    private static boolean allOptionalFrom(List<Param> f, int pi) {
        for (int i = pi; i < f.size(); i++) if (!f.get(i).optional) return false;
        return true;
    }

    private void suggestPos(Param p, int k, Tok cur, Result r) {
        String axis = new String[]{"X", "Y", "Z"}[k];
        r.hint = p.name + " " + axis + " 坐标";
        if (cur.s.isEmpty()) {
            if (k == 0) r.list.add(new Sug("~ ~ ~", "当前位置（一次填入三个坐标）", "~ ~ ~", true, cur.start));
            r.list.add(new Sug("~", "相对坐标", "~", false, cur.start));
            r.list.add(new Sug("^", "朝向坐标", "^", false, cur.start));
        }
    }

    private void suggestParam(Param p, Tok cur, Result r) {
        String tip = (p.optional ? "（可选）" : "") + p.name;
        if (!p.literal) r.hint = "请填写：" + tip;
        switch (p.type) {
            case "lit":
                opt(r, cur, p.name, litCn(p.name));
                if (r.hint.isEmpty()) r.hint = "请选择：" + litCn(p.name);
                break;
            case "sel": selector(p, cur, r); break;
            case "enum":
                for (int pass = 0; pass < 2; pass++)       // 先放前缀命中，再放包含命中
                    for (String o : p.arg.split(",")) {
                        String[] x = o.split("=");
                        if ((cur.s.isEmpty() || x[0].startsWith(cur.s)) == (pass == 0))
                            opt(r, cur, x[0], x.length > 1 ? x[1] : p.name);
                    }
                break;
            case "bool":
                for (int pass = 0; pass < 2; pass++) {
                    if (("true".startsWith(cur.s)) == (pass == 0)) opt(r, cur, "true", "是");
                    if (("false".startsWith(cur.s)) == (pass == 0)) opt(r, cur, "false", "否");
                }
                break;
            case "item": case "block": case "entity": case "effect": case "enchant": case "sound": case "particle": case "animation":
                search(p.type, cur.s, cur.start, true, r);
                if (p.type.equals("block")) blockState(cur, r);
                break;
            case "int": case "float":
                suggestNumber(p.arg, cur, r);
                break;
            case "slot": suggestSlot(cur, r); break;
            case "text": case "rest":
                suggestText(cur, r);
                break;
            case "json":
                suggestJson(cur, r);
                break;
            case "state":
                if (cur.s.isEmpty()) r.list.add(new Sug("[]", "方块状态", "[]", true, cur.start));
                break;
            default: break;
        }
    }

    /** 方块 ID 写完后可以接 [ ] 写方块状态；写了 [ 还没写 ] 时提示结束。 */
    private void blockState(Tok cur, Result r) {
        String s = cur.s;
        int end = cur.start + s.length();
        int br = s.indexOf('[');
        if (br < 0) {
            String id = s.startsWith("minecraft:") ? s.substring(10) : s;
            List<String[]> bl = dict.get("block");
            if (bl == null) return;
            for (String[] e : bl) if (e[0].equals(id)) {
                r.list.add(0, new Sug("[", "添加方块状态", "[", false, end));
                return;
            }
        } else if (!s.endsWith("]")) {
            r.hint = "填写方块状态，例如 [\"键\"=值]，写完后输入 ]";
            r.list.add(0, new Sug("]", "结束方块状态", "]", true, end));
        }
    }

    /** 数值参数：给范围提示。 */
    private void suggestNumber(String arg, Tok cur, Result r) {
        if (!cur.s.isEmpty()) return;
    }

    private void suggestSlot(Tok cur, Result r) {
        for (int i = 0; i < SLOT_IDS.length; i++) {
            if (cur.s.isEmpty() || SLOT_IDS[i].startsWith(cur.s))
                r.list.add(new Sug(SLOT_IDS[i], "槽位：" + SLOT_CN[i], SLOT_IDS[i], true, cur.start));
        }
    }

    /** 文本/余下参数：给常用文本模板。 */
    private void suggestText(Tok cur, Result r) {
        if (cur.s.isEmpty()) {
            r.list.add(new Sug("§a绿色文本", "带颜色代码的文本", "§a", false, cur.start));
            r.list.add(new Sug("§l粗体", "加粗文本", "§l", false, cur.start));
            r.list.add(new Sug("§n下划线", "下划线文本", "§n", false, cur.start));
        }
    }

    /** 子键表：JSON 路径 → 该层可用的键。 */
    private static String[][] jsonKeys(List<String> path) {
        if (path.isEmpty()) return JSON_COMPONENTS;
        String last = path.get(path.size() - 1);
        if (last.equals("minecraft:item_lock") || last.equals("item_lock")) return new String[][]{{"mode", "锁定方式"}};
        if (last.equals("minecraft:can_place_on") || last.equals("minecraft:can_destroy") || last.equals("can_place_on") || last.equals("can_destroy")) return new String[][]{{"blocks", "方块 ID 列表"}};
        return new String[0][];
    }

    /** JSON 逐层引导：先扫描出光标所在层级和状态，再给出键名、值、{ [ , } ]。 */
    private void suggestJson(Tok cur, Result r) {
        String s = cur.s;
        int at = cur.start + s.length();
        if (s.isEmpty()) {
            r.hint = "输入 { 开始 JSON 组件";
            r.list.add(new Sug("{", "开始 JSON 组件对象", "{", false, at));
            return;
        }
        JsonScan js = JsonScan.scan(s);
        JsonScan.Frame top = js.top();
        if (top == null) {
            r.hint = s.startsWith("{") || s.startsWith("[") ? "JSON 已完成，可以继续下一项" : "请填写 JSON 内容，应以 { 开头";
            if (!s.startsWith("{") && !s.startsWith("[")) r.list.add(new Sug("{", "开始 JSON 对象", "{", false, at));
            return;
        }
        List<String> path = js.path();
        int from = js.inString ? cur.start + js.strStart : at;
        String part = js.partial;
        boolean afterOpen = js.lastSig == '{' || js.lastSig == '[';

        if (top.type == '{') {
            switch (top.state) {
                case JsonScan.KEY:
                    r.hint = "选择 JSON 键名";
                    for (String[] k : jsonKeys(path))
                        if (part.isEmpty() || k[0].startsWith(part))
                            r.list.add(new Sug("\"" + k[0] + "\"", k[1], "\"" + k[0] + "\":", false, from));
                    if (!js.inString && afterOpen) r.list.add(new Sug("}", "结束 JSON 对象", "}", false, at));
                    break;
                case JsonScan.AFTER_KEY:
                    r.hint = "键名后面输入 :";
                    r.list.add(new Sug(":", "键值分隔符", ":", false, at));
                    break;
                case JsonScan.VALUE: {
                    String k = top.key == null ? "" : top.key;
                    String parent = path.isEmpty() ? "" : path.get(path.size() - 1);
                    if (k.equals("mode") && (parent.equals("minecraft:item_lock") || parent.equals("item_lock"))) {
                        r.hint = "选择锁定方式";
                        for (String[] m : LOCK_MODES)
                            if (part.isEmpty() || m[0].startsWith(part))
                                r.list.add(new Sug("\"" + m[0] + "\"", m[1], "\"" + m[0] + "\"", false, from));
                    } else if (k.equals("blocks")) {
                        r.hint = "方块列表用 [ ] 括起来";
                        r.list.add(new Sug("[", "开始方块 ID 数组", "[", false, at));
                    } else if (jsonKeys(java.util.Collections.singletonList(k)).length > 0 || k.equals("minecraft:keep_on_death") || k.equals("keep_on_death")) {
                        r.hint = "组件 " + k + " 的值是对象，请输入 {";
                        r.list.add(new Sug("{", "开始 " + k + " 对象", "{", false, at));
                    } else {
                        r.hint = "填写 " + k + " 的值";
                    }
                    break;
                }
                default:
                    r.hint = "继续添加键，或结束对象";
                    r.list.add(new Sug("继续添加  ,", "再写一个键", ",", false, at));
                    r.list.add(new Sug("结束对象  }", "完成当前对象", "}", false, at));
            }
            return;
        }
        // 数组层
        String owner = path.isEmpty() ? "" : path.get(path.size() - 1);
        if (top.state == JsonScan.VALUE) {
            if (owner.equals("blocks")) {
                r.hint = "填写方块 ID（支持中文搜索）";
                List<Sug> found = new ArrayList<>();
                Result tmp = new Result();
                search("block", part, from, false, tmp);
                int n = 0;
                for (Sug x : tmp.list) {
                    if (n++ >= 40) break;
                    Sug q = new Sug(x.label, x.desc, "\"" + x.insert + "\"", false, from);
                    q.icon = x.icon;
                    r.list.add(q);
                }
            } else r.hint = "填写数组元素";
            if (!js.inString && afterOpen) r.list.add(new Sug("]", "结束数组", "]", false, at));
        } else {
            r.hint = "继续添加元素，或结束数组";
            r.list.add(new Sug("继续添加  ,", "再写一个元素", ",", false, at));
            r.list.add(new Sug("结束数组  ]", "完成当前数组", "]", false, at));
        }
    }

    /**
     * ID 搜索：按匹配质量打分再排序，而不是只分三档。
     *  0 完全相同 → 1 开头匹配（ID 或中文名）→ 2 单词开头（iron_horse_armor 里输入 horse）
     *  → 3 包含 → 4 首字母缩写 → 5 模糊（按顺序出现的字符）。同分按 ID 长度、字母序。
     * 输入里的 minecraft: 前缀会被忽略。
     */
    private void search(String kind, String q, int from, boolean space, Result r) {
        List<String[]> l = dict.get(kind);
        if (l == null) return;
        String raw = q.startsWith("minecraft:") ? q.substring(10) : q;
        int shift = q.length() - raw.length();
        final String k = raw.toLowerCase(Locale.ROOT);
        boolean latin = isAscii(raw);
        List<Object[]> hits = new ArrayList<>();
        for (String[] e : l) {
            int tier = k.isEmpty() ? 1 : score(e, k, raw, latin);
            if (tier >= 0) hits.add(new Object[]{tier, e});
        }
        hits.sort((x, y) -> {
            int c = Integer.compare((Integer) x[0], (Integer) y[0]);
            if (c != 0) return c;
            String[] a = (String[]) x[1], b = (String[]) y[1];
            c = Integer.compare(a[0].length(), b[0].length());
            return c != 0 ? c : a[0].compareToIgnoreCase(b[0]);
        });
        if (k.isEmpty()) hits.sort(Comparator.comparing(x -> ((String[]) x[1])[0].toLowerCase(Locale.ROOT)));
        boolean icons = kind.equals("item") || kind.equals("block") || kind.equals("entity");
        for (Object[] h : hits) {
            int tier = (Integer) h[0];
            String[] e = (String[]) h[1];
            String desc = tier == 4 ? e[0] + " · 首字母匹配" : tier == 5 ? e[0] + " · 模糊匹配" : e[0];
            addSug(r, icons, kind, e[1], desc, e[0], space, from + shift, e[0]);
        }
    }

    private static int score(String[] e, String k, String raw, boolean latin) {
        String id = e[0].toLowerCase(Locale.ROOT), name = e[1];
        if (id.equals(k) || name.equals(raw)) return 0;
        if (id.startsWith(k) || name.startsWith(raw)) return 1;
        if (latin && id.contains("_" + k)) return 2;
        if (id.contains(k) || name.contains(raw)) return 3;
        if (latin && k.length() >= 2 && id.charAt(0) == k.charAt(0) && initials(e[0]).startsWith(k)) return 4;
        if (latin && k.length() >= 3 && id.charAt(0) == k.charAt(0) && subseq(id, k)) return 5;
        if (!latin && raw.length() >= 2 && subseq(name, raw)) return 5;
        return -1;
    }

    private static boolean subseq(String text, String q) {
        int j = 0;
        for (int i = 0; i < text.length() && j < q.length(); i++) if (text.charAt(i) == q.charAt(j)) j++;
        return j == q.length();
    }

    private static void addSug(Result r, boolean icons, String kind, String label, String desc, String insert, boolean space, int from, String id) {
        Sug s = new Sug(label, desc, insert, space, from);
        if (icons && !"air".equals(id)) s.icon = id;
        if ("sound".equals(kind)) s.sound = id;
        r.list.add(s);
    }

    /** 目标选择器补全：先解析成语法树（SelParse），再根据光标所在节点给出下一步。 */
    private void selector(Param p, Tok cur, Result r) {
        String s = cur.s;
        SelParse sp = SelParse.parse(s);
        int end = cur.start + s.length();
        if (sp.open < 0) {
            boolean exact = false;
            for (String[] x : SELECTORS) exact |= x[0].equals(s);
            if (exact) {
                r.hint = "目标选择器已输入；可直接继续输入下一项，也可添加筛选参数";
                r.list.add(new Sug("添加筛选参数 [ ]", "按类型、名称、半径等筛选", "[", false, end));
                return;
            }
            for (String[] x : SELECTORS)
                if (x[0].startsWith(s) || x[1].contains(s)) r.list.add(new Sug(x[0], x[1], x[0], false, cur.start));
            return;
        }
        if (sp.closed) {
            if (sp.closeAt == s.length() - 1) r.list.add(new Sug("下一项", "确认 " + s, s, true, cur.start));
            return;
        }
        SelParse.Arg a = sp.last();
        boolean newArg = a == null || a.commaAfter;

        // 1) 正在输入参数名
        if (newArg || !a.eq) {
            String part = newArg ? "" : a.key;
            int from = newArg ? end : cur.start + a.ks;
            r.hint = "选择选择器参数";
            for (String[] k : KEYS)
                if (part.isEmpty() || k[0].startsWith(part) || k[1].contains(part)) {
                    String ins = k[0] + "=";   // 选择参数名时只输入 key=；由用户随后选择 { 对象或 [ 数组
                    r.list.add(new Sug(k[0], k[1], ins, false, from));
                }
            if (a == null) r.list.add(new Sug("]", "结束参数", "]", true, end));
            return;
        }

        // 2) 正在输入参数值
        String key = a.key, val = a.val;
        int vf = cur.start + a.vs;
        r.hint = "填写参数 " + key + " 的值（开头加 ! 表示排除）";

        if (OBJ_KEYS.contains(key)) { objectValue(key, a, cur, r); return; }

        // 所有选择器参数值：给比较操作符提示（tag 除外，tag 是自定义标签名）
        if (!val.isEmpty() && !key.equals("tag")) {
            r.list.add(0, new Sug("=", "等于", "=", false, vf));
            r.list.add(new Sug("!=", "不等于", "!=", false, vf));
        }
        if (key.equals("tag")) {
            r.hint = "填写标签名（开头加 ! 表示排除该标签的实体）";
            if (val.isEmpty() && !a.neg) r.list.add(new Sug("!", "反选：排除带此标签的实体", "!", false, vf));
            if (!val.isEmpty()) {
                r.list.add(0, new Sug("继续添加参数  ,", "当前值 " + val, ",", false, end));
                r.list.add(1, new Sug("结束参数  ]", "完成选择器", "]", true, end));
            }
            return;
        }
        if (key.equals("name")) {
            int q = 0;
            for (int i = 0; i < val.length(); i++) if (val.charAt(i) == '"' && (i == 0 || val.charAt(i - 1) != '\\')) q++;
            r.hint = "填写名称；名称里有空格时要用双引号括起来";
            if (val.isEmpty()) r.list.add(new Sug("\"", "双引号：名称含空格时使用", "\"", false, vf));
            else if (val.startsWith("\"") && q % 2 == 1) r.list.add(0, new Sug("\"", "结束双引号", "\"", false, end));
        }
        if (key.equals("type")) search("entity", val, vf, false, r);
        if (key.equals("m")) for (String m : new String[]{"survival=生存", "creative=创造", "adventure=冒险", "spectator=旁观"}) {
            String[] x = m.split("="); if (x[0].startsWith(val) || x[1].contains(val)) r.list.add(new Sug(x[1], x[0], x[0], false, vf));
        }
        if (key.matches("r|rm|c|x|y|z|dx|dy|dz|l|lm|rx|ry|rxm|rym")) {
            suggestNumber("", new Tok("", vf), r);
        }
        if (key.equals("rx") && val.isEmpty()) r.list.add(new Sug("抬头", "-88", "-88", false, vf));
        if (key.equals("rxm") && val.isEmpty()) r.list.add(new Sug("低头", "88", "88", false, vf));
        if (key.equals("family")) r.hint = "填写实体族";
        if (!val.isEmpty()) {
            r.list.add(0, new Sug("继续添加参数  ,", "当前值 " + val, ",", false, end));
            r.list.add(1, new Sug("结束参数  ]", "完成选择器", "]", true, end));
        }
    }

    /**
     * hasitem / scores / has_property / haspermission 这类 { } 对象参数。
     * 规则：值必须以 { 开头；对象里的每个子键写完整（key=value）后才能输入 }；
     * 没有写 } 之前不会给出 ]，必须先用 } 结束对象，才能结束选择器。
     */
    private void objectValue(String key, SelParse.Arg a, Tok cur, Result r) {
        int end = cur.start + cur.s.length();
        int vs = cur.start + a.vs;
        boolean arrayOk = OBJ_KEYS.contains(key);     // 对象型选择器参数支持 [{...},{...}] 数组写法
        if (a.array && arrayOk) {
            if (a.arrClosed) {
                r.hint = key + " 已完成，可继续添加其他参数，或结束选择器";
                r.list.add(new Sug("结束参数  ]", "完成选择器", "]", true, end));
                r.list.add(new Sug("继续添加参数  ,", "再添加一个选择器参数", ",", false, end));
                return;
            }
            SelParse.Arg e = a.elems.isEmpty() ? null : a.elems.get(a.elems.size() - 1);
            if (e == null || e.commaAfter || !e.braced) {
                r.hint = "数组里的每一项都必须是 { } 对象，请输入左花括号";
                r.list.add(new Sug("{", "开始一个 " + key + " 条件对象", "{", false, end));
                return;
            }
            if (e.objClosed) {
                r.hint = "可再添加一个对象，或输入 ] 结束 " + key + " 数组";
                r.list.add(new Sug("继续添加对象  ,", "再写一个 " + key + " 条件", ",", false, end));
                r.list.add(new Sug("结束数组  ]", "完成 " + key + " 数组", "]", false, end));
                return;
            }
            objectBody(key, e, cur, r);
            return;
        }
        if (!a.braced) {
            r.hint = key + " 的值必须以 { 开头，请先输入左花括号" + (arrayOk ? "（多个条件可用 [ 数组）" : "");
            r.list.add(new Sug("{", "开始 " + key + " 对象（必须先输入）", "{", false, vs));
            if (arrayOk) r.list.add(new Sug("[", "开始 " + key + " 数组，可写多个条件对象", "[", false, vs));
            return;
        }
        if (a.objClosed) {
            r.hint = key + " 已完成，可继续添加其他参数，或结束选择器";
            r.list.add(new Sug("结束参数  ]", "完成选择器", "]", true, end));
            r.list.add(new Sug("继续添加参数  ,", "再添加一个选择器参数", ",", false, end));
            return;
        }
        objectBody(key, a, cur, r);
    }

    /** { } 对象内部（a 为持有子参数的对象：普通参数本身，或数组里的某个元素）。 */
    private void objectBody(String key, SelParse.Arg a, Tok cur, Result r) {
        int end = cur.start + cur.s.length();
        boolean fixed = NESTED_SUB_KEYS.containsKey(key);
        SelParse.Arg sub = a.subs.isEmpty() ? null : a.subs.get(a.subs.size() - 1);
        boolean newSub = sub == null || sub.commaAfter;

        // 正在输入子键名
        if (newSub || !sub.eq) {
            String part = newSub ? "" : sub.key;
            int from = newSub ? end : cur.start + sub.ks;
            if (fixed) {
                r.hint = "填写 " + key + " 的子参数（写完全部子参数后输入 } 结束）";
                for (String[] x : NESTED_SUB_KEYS.get(key))
                    if (part.isEmpty() || x[0].startsWith(part))
                        r.list.add(new Sug(x[0] + "=", key + " 子参数：" + x[1], x[0] + "=", false, from));
            } else {
                r.hint = key.equals("scores") ? "输入记分项名称，再填写分数或范围"
                        : key.equals("has_property") ? "输入实体属性名称，再填写值" : "输入权限名称，再填写 enabled / disabled";
                if (!part.isEmpty()) r.list.add(new Sug(part + "=", "给 " + part + " 填写值", "=", false, end));
            }
            return;
        }

        String subKey = sub.key, subVal = sub.val;
        int subVf = cur.start + sub.vs;
        r.hint = "填写 " + key + " 的子参数 " + subKey;
        if (fixed && subKey.equals("item")) {
            search("item", subVal, subVf, false, r);
        } else if (fixed && subKey.equals("location")) {
            if (subVal.isEmpty() && !sub.neg) r.list.add(new Sug("!", "不等于（取反）", "!", false, subVf));
            for (int i = 0; i < LOCATION_IDS.length; i++)
                if (subVal.isEmpty() || LOCATION_IDS[i].startsWith(subVal))
                    r.list.add(new Sug(LOCATION_IDS[i], LOCATION_CN[i], LOCATION_IDS[i], false, subVf));
        } else if ((fixed && subKey.equals("slot")) || key.equals("scores")) {
            // slot 是槽位编号、scores 是分数：整数或范围（0、0..8、..3）
            r.hint = (key.equals("scores") ? "分数" : "slot 填槽位编号") + "（整数或范围）";
            if (subVal.isEmpty()) {
                r.list.add(new Sug("..", "范围", "..", false, subVf));
                if (!sub.neg) r.list.add(new Sug("!", "不等于（取反）", "!", false, subVf));
            } else if (!subVal.contains("..") && subVal.matches("-?\\d+")) {
                r.list.add(0, new Sug("..", "范围（如 " + subVal + "..8）", "..", false, subVf + subVal.length()));
            } else if (subVal.matches("-?\\d+\\.")) {
                r.list.add(0, new Sug("..", "范围（把 . 补成 ..）", "..", false, subVf + subVal.length() - 1));
            }
        } else if (fixed && (subKey.equals("data") || subKey.equals("quantity"))) {
            suggestNumber("", new Tok("", subVf), r);
        } else if (key.equals("haspermission")) {
            for (String v : new String[]{"enabled", "disabled"})
                if (v.startsWith(subVal)) r.list.add(new Sug(v, v.equals("enabled") ? "启用" : "禁用", v, false, subVf));
        }

        // 当前子键有值后：可继续加子键，或输入 } 结束对象（不会出现 ]）
        if (!subVal.isEmpty()) {
            boolean hasItem = false;
            for (SelParse.Arg x : a.subs) if (x.key.equals("item") && !x.val.isEmpty()) hasItem = true;
            boolean ready = !key.equals("hasitem") || hasItem;
            int at = 0;
            if (fixed || key.equals("scores") || key.equals("has_property") || key.equals("haspermission"))
                r.list.add(at++, new Sug("继续添加子参数  ,", "当前值 " + subVal, ",", false, end));
            if (ready) r.list.add(at, new Sug("结束对象  }", "完成 " + key + "，之后才能结束选择器", "}", false, end));
            else r.hint = "hasitem 必须先填写 item（物品 ID）才能输入 }";
        }
    }

    public static String apply(String input, Sug s) {
        int from = Math.min(s.from, input.length());
        String head = input.substring(0, from);
        return head + s.insert + (s.space ? " " : "");
    }
}
