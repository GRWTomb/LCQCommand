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

    private final Map<String, List<List<Param>>> syntax = new HashMap<>();
    private final Map<String, List<String[]>> dict = new HashMap<>();

    /** 嵌套对象参数的可用子键：hasitem/scores/has_property 等都走这里。 */
    private static final Map<String, List<String[]>> NESTED_SUB_KEYS = new LinkedHashMap<>();
    static {
        List<String[]> hasitem = new ArrayList<>();
        hasitem.add(new String[]{"item", "物品 ID"});
        hasitem.add(new String[]{"quantity", "数量"});
        hasitem.add(new String[]{"data", "附加数据值"});
        hasitem.add(new String[]{"location", "检查位置"});
        hasitem.add(new String[]{"slot", "指定槽位"});
        NESTED_SUB_KEYS.put("hasitem", hasitem);
        List<String[]> scores = new ArrayList<>();
        scores.add(new String[]{"name", "记分板名称"});
        scores.add(new String[]{"value", "分数值或范围"});
        NESTED_SUB_KEYS.put("scores", scores);
        List<String[]> hp = new ArrayList<>();
        hp.add(new String[]{"type", "属性类型"});
        hp.add(new String[]{"value", "属性值或范围"});
        NESTED_SUB_KEYS.put("has_property", hp);
    }

    private static final String[] SLOT_IDS = {
        "slot.weapon.mainhand", "slot.weapon.offhand",
        "slot.armor.head", "slot.armor.chest", "slot.armor.legs", "slot.armor.feet",
        "slot.hotbar", "slot.inventory", "slot.enderchest", "slot.saddle"
    };
    private static final String[] SLOT_CN = {
        "惯用手栏", "副手", "头盔", "胸甲", "护腿", "靴子",
        "快捷栏", "物品栏", "末影箱", "马鞍栏"
    };

    private static final String[] LOCATION_IDS = {
        "slot.armor", "slot.armor.body", "slot.armor.chest", "slot.armor.feet",
        "slot.armor.head", "slot.armor.legs", "slot.chest", "slot.enderchest",
        "slot.hotbar", "slot.inventory", "slot.saddle", "slot.weapon.mainhand", "slot.weapon.offhand"
    };
    private static final String[] LOCATION_CN = {
        "马铠槽", "身体装备栏位", "胸甲", "靴子", "头盔", "护腿", "箱子栏位",
        "玩家末影箱物品栏", "快捷栏", "物品栏", "马鞍槽位", "惯用手栏位", "副手"
    };

    /** JSON 组件逐层可用键。模仿 CHelper 的 JSON 参数引导。 */
    private static final String[][] JSON_COMPONENTS = {
        {"keep_on_death", "死亡时保留物品"},
        {"item_lock", "锁定物品"},
        {"can_place_on", "允许放置在指定方块上"},
        {"can_destroy", "允许破坏指定方块"},
        {"display", "显示名称与 lore"},
        {"Enchantments", "附魔列表"},
        {"AttributeModifiers", "属性修饰符"},
        {"BlockEntityTag", "方块实体数据"},
        {"Pages", "书页内容"}
    };
    private static final String[][] LOCK_MODES = {
        {"lock_in_inventory", "锁定在物品栏"}, {"lock_in_slot", "锁定在当前格子"}
    };

    private static final String[][] SELECTORS = {
        {"@s", "自己"}, {"@p", "最近的玩家"}, {"@a", "所有玩家"}, {"@r", "随机玩家"}, {"@e", "所有实体"}, {"@initiator", "NPC 对话的玩家"}
    };

    private static final String[][] KEYS = {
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

    private static boolean isAscii(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 127) return false;
        return true;
    }

    private static boolean isCoord(String s) { return s.matches("[~^]?[-+]?[0-9]*\\.?[0-9]*") && !s.isEmpty(); }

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
        boolean hit = cur.s.isEmpty() || id.startsWith(cur.s)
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
        if (ti >= t.size()) return p.optional;
        if (p.type.equals("cmd")) { collectSuggestions(t, ti, r, input); return false; }
        if (p.type.equals("rest")) { r.hint = "请填写：" + p.name + "（可包含空格）"; return true; }
        if (p.type.equals("chain")) { collectSuggestions(t, ti, r, input); return false; }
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
            return p.optional || cur.s.isEmpty();
        }
        if (!accepts(p, cur.s)) return false;
        return matchForm(f, pi + 1, t, ti + 1, r, input, cmd);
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
                for (String o : p.arg.split(",")) { String[] x = o.split("="); opt(r, cur, x[0], x.length > 1 ? x[1] : p.name); }
                break;
            case "bool": opt(r, cur, "true", "是"); opt(r, cur, "false", "否"); break;
            case "item": case "block": case "entity": case "effect": case "enchant": case "sound": case "particle": case "animation":
                search(p.type, cur.s, cur.start, true, r);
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

    /** 数值参数：给常用值和范围提示。 */
    private void suggestNumber(String arg, Tok cur, Result r) {
        if (!cur.s.isEmpty()) return;
        String[] vals = arg.isEmpty() ? new String[]{"1", "10", "64"} : arg.split(",");
        for (String v : vals) r.list.add(new Sug(v, "常用值", v, true, cur.start));
        r.list.add(new Sug("1..10", "数值范围", "1..10", false, cur.start));
        r.list.add(new Sug("5", "示例值", "5", false, cur.start));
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

    /** JSON 组件逐层引导：模仿 CHelper 的 JSON 参数补全。 */
    private void suggestJson(Tok cur, Result r) {
        String s = cur.s;
        int at = cur.start + s.length();
        if (s.isEmpty()) {
            r.hint = "输入 { 开始 JSON 组件";
            r.list.add(new Sug("{", "开始 JSON 组件对象", "{", false, at));
            return;
        }
        // 极简逐层解析：跟踪当前在对象键还是数组值
        Deque<Character> stack = new ArrayDeque<>();
        boolean inString = false;
        StringBuilder key = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inString) {
                if (c == '\\' && i + 1 < s.length()) { i++; continue; }
                if (c == '"') inString = false;
                continue;
            }
            if (c == '"') { inString = true; continue; }
            if (c == '{' || c == '[') stack.push(c);
            else if (c == '}' || c == ']') { if (!stack.isEmpty()) stack.pop(); }
        }
        char top = stack.isEmpty() ? 0 : stack.peek();
        if (top == '{') {
            r.hint = "选择 JSON 键名";
            for (String[] comp : JSON_COMPONENTS)
                if (cur.s.isEmpty() || comp[0].startsWith(cur.s))
                    r.list.add(new Sug("\"" + comp[0] + "\"", comp[1], "\"" + comp[0] + "\":", false, at));
            r.list.add(new Sug("}", "结束 JSON 对象", "}", true, at));
        } else if (top == '[') {
            r.hint = "填写数组元素";
            r.list.add(new Sug("]", "结束数组", "]", true, at));
        } else {
            r.hint = "请填写 JSON 内容";
            r.list.add(new Sug("{", "开始 JSON 对象", "{", false, at));
        }
    }

    private void search(String kind, String q, int from, boolean space, Result r) {
        List<String[]> l = dict.get(kind);
        if (l == null) return;
        String k = q.toLowerCase(Locale.ROOT);
        boolean latin = isAscii(q);
        List<String[]> primary = new ArrayList<>(), abbr = new ArrayList<>(), contains = new ArrayList<>();
        for (String[] e : l) {
            String id = e[0].toLowerCase(Locale.ROOT);
            if (k.isEmpty()) { primary.add(e); continue; }
            if (id.startsWith(k) || (!latin && e[1].startsWith(q))) { primary.add(e); continue; }
            if (!latin && e[1].contains(q)) { contains.add(e); continue; }
            if (latin) {
                int at = id.indexOf(k);
                if (at > 0) { contains.add(e); continue; }
                if (k.length() >= 2 && id.charAt(0) == k.charAt(0) && initials(e[0]).startsWith(k)) {
                    contains.add(e);
                }
            }
        }
        Comparator<String[]> byId = Comparator.comparing(a -> a[0].toLowerCase(Locale.ROOT));
        primary.sort(byId); abbr.sort(byId); contains.sort(byId);
        boolean icons = kind.equals("item") || kind.equals("block") || kind.equals("entity");
        for (String[] e : primary) addSug(r, icons, kind, e[1], e[0], e[0], space, from, e[0]);
        for (String[] e : abbr) addSug(r, icons, kind, e[1], e[0] + " · 首字母匹配", e[0], space, from, e[0]);
        for (String[] e : contains) addSug(r, icons, kind, e[1], e[0], e[0], space, from, e[0]);
    }

    private static void addSug(Result r, boolean icons, String kind, String label, String desc, String insert, boolean space, int from, String id) {
        Sug s = new Sug(label, desc, insert, space, from);
        if (icons && !"air".equals(id)) s.icon = id;
        if ("sound".equals(kind)) s.sound = id;
        r.list.add(s);
    }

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
                    String ins = k[0] + (NESTED_SUB_KEYS.containsKey(k[0]) ? "={" : "=");
                    r.list.add(new Sug(k[0], k[1], ins, false, cur.start + seg));
                }
            if (part.isEmpty()) r.list.add(new Sug("]", "结束参数", "]", true, cur.start + s.length()));
            return;
        }
        String key = part.substring(0, eq), val = part.substring(eq + 1);
        int vf = cur.start + seg + eq + 1;
        r.hint = "填写参数 " + key + " 的值（开头加 ! 表示排除）";
        if (val.startsWith("!")) { val = val.substring(1); vf++; }

        if (NESTED_SUB_KEYS.containsKey(key)) {
            nested(key, val, vf, cur, s.length(), r);
            return;
        }

        // 所有选择器参数值：给比较操作符提示（tag 除外，tag 是自定义标签名）
        if (!val.isEmpty() && !key.equals("tag")) {
            r.list.add(0, new Sug("=", "等于", "=", false, vf));
            r.list.add(new Sug("!=", "不等于", "!=", false, vf));
        }

        if (key.equals("tag")) {
            r.hint = "填写标签名（开头加 ! 表示排除该标签的实体）";
            if (val.isEmpty()) {
                r.list.add(new Sug("!", "反选：排除带此标签的实体", "!", false, vf));
            }
            if (!val.isEmpty()) {
                r.list.add(0, new Sug("继续添加参数  ,", "当前值 " + val, ",", false, cur.start + s.length()));
                r.list.add(1, new Sug("结束参数  ]", "完成选择器", "]", true, cur.start + s.length()));
            }
            return;
        }
        if (key.equals("type")) search("entity", val, vf, false, r);
        if (key.equals("m")) for (String m : new String[]{"survival=生存", "creative=创造", "adventure=冒险", "spectator=旁观"}) {
            String[] x = m.split("="); if (x[0].startsWith(val) || x[1].contains(val)) r.list.add(new Sug(x[1], x[0], x[0], false, vf));
        }
        // 数值参数给常用值
        if (key.matches("r|rm|c|x|y|z|dx|dy|dz|l|lm|rx|ry|rxm|rym")) {
            suggestNumber("", new Tok("", vf), r);
        }
        if (key.equals("family")) {
            r.hint = "填写实体族";
        }
        if (key.equals("haspermission")) {
            r.hint = "填写输入权限";
        }
        if (!val.isEmpty()) {
            r.list.add(0, new Sug("继续添加参数  ,", "当前值 " + val, ",", false, cur.start + s.length()));
            r.list.add(1, new Sug("结束参数  ]", "完成选择器", "]", true, cur.start + s.length()));
        }
    }

    /**
     * hasitem / scores / has_property 这类嵌套对象参数。
     * 规则：值必须以 { 开头；对象里的每个子键都要写完整（key=value）；
     * 没有写 } 之前不能给出 ]，必须先用 } 结束对象。
     */
    private void nested(String key, String val, int vf, Tok cur, int sLen, Result r) {
        List<String[]> subs = NESTED_SUB_KEYS.get(key);
        int end = cur.start + sLen;

        // 1) 还没输入左花括号：只允许输入 {
        if (!val.startsWith("{")) {
            r.hint = key + " 的值必须以 { 开头，请先输入左花括号";
            r.list.add(new Sug("{", "开始 " + key + " 对象（必须先输入）", "{", false, vf));
            return;
        }

        // 2) 找对应的右花括号（子值里没有嵌套，只需计数）
        int close = -1, depth = 0;
        for (int i = 0; i < val.length(); i++) {
            char ch = val.charAt(i);
            if (ch == '{') depth++;
            else if (ch == '}') { depth--; if (depth == 0) { close = i; break; } }
        }
        if (close >= 0) {
            r.hint = key + " 已完成，可继续添加其他参数，或结束选择器";
            r.list.add(new Sug("结束参数  ]", "完成选择器", "]", true, end));
            r.list.add(new Sug("继续添加参数  ,", "再添加一个选择器参数", ",", false, end));
            return;
        }

        // 3) 对象内部：取最后一个以逗号分隔的子键片段
        String inner = val.substring(1);
        int segStart = inner.lastIndexOf(',') + 1;
        String lastPart = inner.substring(segStart);
        int innerFrom = vf + 1;
        int segFrom = innerFrom + segStart;
        int lastEq = lastPart.indexOf('=');

        Set<String> used = new HashSet<>();
        for (String piece : inner.split(",")) {
            int e = piece.indexOf('=');
            if (e > 0 && !piece.substring(e + 1).isEmpty()) used.add(piece.substring(0, e));
        }

        if (lastEq < 0) {
            r.hint = "填写 " + key + " 的子参数（写完全部子参数后输入 } 结束）";
            for (String[] sub : subs) {
                if (lastPart.isEmpty() || sub[0].startsWith(lastPart))
                    r.list.add(new Sug(sub[0] + "=", key + " 子参数：" + sub[1], sub[0] + "=", false, segFrom));
            }
            return;
        }

        String subKey = lastPart.substring(0, lastEq);
        String subVal = lastPart.substring(lastEq + 1);
        int subVf = segFrom + lastEq + 1;
        r.hint = "填写 " + key + " 的子参数 " + subKey;
        if (subKey.equals("item")) {
            search("item", subVal, subVf, false, r);
        } else if (subKey.equals("location")) {
            String v = subVal.startsWith("!") ? subVal.substring(1) : subVal;
            int vfLoc = subVal.startsWith("!") ? subVf + 1 : subVf;
            if (subVal.isEmpty()) r.list.add(new Sug("!", "不等于（取反）", "!", false, subVf));
            for (int i = 0; i < LOCATION_IDS.length; i++)
                if (v.isEmpty() || LOCATION_IDS[i].startsWith(v))
                    r.list.add(new Sug(LOCATION_IDS[i], LOCATION_CN[i], LOCATION_IDS[i], false, vfLoc));
        } else if (subKey.equals("slot")) {
            // slot 是槽位编号（整数或范围，如 0、0..8、..3），配合 location 使用
            r.hint = "slot 填槽位编号（整数或范围）";
            if (subVal.isEmpty()) {
                r.list.add(new Sug("..", "范围", "..", false, subVf));
                r.list.add(new Sug("!", "不等于（取反）", "!", false, subVf));
            } else if (!subVal.contains("..") && subVal.matches("!?\\d+")) {
                r.list.add(0, new Sug("..", "范围（如 " + subVal + "..8）", "..", false, subVf + subVal.length()));
            }
        } else if (subKey.equals("data") || subKey.equals("quantity") || subKey.equals("value")) {
            suggestNumber("", new Tok("", subVf), r);
        }

        // 当前子键有值后：可继续加子键，或输入 } 结束对象（不会出现 ]）
        if (!subVal.isEmpty()) {
            boolean ready = !key.equals("hasitem") || used.contains("item");
            int at = 0;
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
