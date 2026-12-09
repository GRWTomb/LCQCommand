package com.lcq.command;

import java.util.*;

/**
 * 指令错误检查（Linter）：词法 → 按 commands.txt 的写法匹配 → 逐参数校验，
 * 选择器 / JSON / 方块状态走各自的语法树，最终给出带位置的错误。
 * 纯 Java，不依赖 Android。每次只报告最靠前的一个错误（和 CHelper 一样“点此定位”）。
 */
final class Lint {
    /** 一个错误：[start, end) 为出错的文字范围，start==end 表示光标应放在这个位置（比如指令不完整）。 */
    static final class Err {
        final int start, end;
        final String msg;
        Err(int start, int end, String msg) { this.start = start; this.end = end; this.msg = msg; }
    }

    private final Cmd cmd;
    private final String text;
    private final List<Cmd.Tok> toks;

    private Lint(Cmd cmd, String text, List<Cmd.Tok> toks) { this.cmd = cmd; this.text = text; this.toks = toks; }

    /** 检查整条指令，返回按位置排序的错误列表（空表示没有发现错误）。 */
    static List<Err> run(Cmd cmd, String input) {
        List<Err> out = new ArrayList<>();
        if (input == null) return out;
        int skip = 0;
        while (skip < input.length() && input.charAt(skip) == ' ') skip++;
        if (skip < input.length() && input.charAt(skip) == '/') skip++;
        List<Cmd.Tok> toks = Cmd.tokenize(input.substring(skip), skip);
        toks.removeIf(t -> t.s.isEmpty());
        if (toks.isEmpty()) return out;
        Lint l = new Lint(cmd, input, toks);
        Res r = l.command(0);
        if (r.err != null) out.add(r.err);
        return out;
    }

    /** 匹配结果：farthest 越大表示走得越远；err 为第一个错误。 */
    private static final class Res {
        Err err;
        int end;          // 消耗到的 token 下标（不含）
        int fail = Integer.MAX_VALUE;   // 出错的 token 下标，无错为 MAX
        boolean incomplete;
    }

    // ------------------------------------------------------------ 指令

    private Res command(int ti) {
        Cmd.Tok head = toks.get(ti);
        String name = head.s.toLowerCase(Locale.ROOT);
        List<List<Cmd.Param>> forms = cmd.syntax.get(name);
        Res r = new Res();
        if (forms == null) {
            r.err = new Err(head.start, head.start + head.s.length(), "未知的指令：" + head.s);
            r.fail = ti;
            return r;
        }
        return forms(forms, ti + 1, name);
    }

    /** 在多种写法里挑“走得最远”的一种。 */
    private Res forms(List<List<Cmd.Param>> forms, int ti, String name) {
        Res best = null;
        for (List<Cmd.Param> f : forms) {
            Res r = form(f, ti, name);
            if (r.err == null) return r;
            if (best == null || r.fail > best.fail) best = r;
        }
        return best != null ? best : new Res();
    }

    private Res form(List<Cmd.Param> f, int start, String name) {
        Res r = new Res();
        int ti = start;
        Err pending = null;        // 可选参数跳过时记下的原因，若这个 token 最终没人接收就报它
        int pendingAt = -1;
        for (int pi = 0; pi < f.size(); pi++) {
            Cmd.Param p = f.get(pi);
            if (ti >= toks.size()) {
                if (!p.optional) {
                    r.incomplete = true;
                    r.err = new Err(text.length(), text.length(), "命令不完整，还需要：" + p.name);
                    r.fail = toks.size();
                    return r;
                }
                continue;
            }
            Cmd.Tok t = toks.get(ti);
            if (p.type.equals("chain")) {
                List<List<Cmd.Param>> fs = cmd.syntax.get(name);
                return fs == null ? r : forms(fs, ti, name);
            }
            if (p.type.equals("cmd")) return command(ti);
            if (p.type.equals("rest")) { r.end = toks.size(); return r; }

            if (p.type.equals("pos")) {
                int k = 0;
                while (k < 3 && ti + k < toks.size() && isPosTok(toks.get(ti + k).s)) k++;
                if (k < 3) {
                    if (ti + k >= toks.size()) {
                        if (p.optional && k == 0) continue;
                        r.incomplete = true;
                        r.err = new Err(text.length(), text.length(), "坐标不完整，需要 X Y Z 三个值");
                        r.fail = toks.size();
                        return r;
                    }
                    Cmd.Tok bad = toks.get(ti + k);
                    if (p.optional && k == 0) {
                        if (pending == null) { pending = new Err(bad.start, bad.start + bad.s.length(), "坐标无效：" + bad.s); pendingAt = ti; }
                        continue;
                    }
                    r.err = new Err(bad.start, bad.start + bad.s.length(), "坐标无效：" + bad.s + "（应为数字、~ 或 ^）");
                    r.fail = ti + k;
                    return r;
                }
                ti += 3;
                continue;
            }

            Err e = check(p, t);
            if (e != null) {
                if (p.optional) {
                    if (pending == null) { pending = e; pendingAt = ti; }
                    continue;           // 可选参数不匹配：这个 token 留给后面的参数
                }
                r.err = e;
                r.fail = ti;
                return r;
            }
            ti++;
        }
        if (ti < toks.size()) {
            Cmd.Tok x = toks.get(ti);
            r.err = (pending != null && pendingAt == ti) ? pending
                    : new Err(x.start, text.length(), "多余的参数：" + x.s);
            r.fail = ti;
            return r;
        }
        r.end = ti;
        return r;
    }

    private static boolean isPosTok(String s) {
        return s.equals("~") || s.equals("^") || s.matches("[~^]?[-+]?[0-9]*\\.?[0-9]+") || s.matches("[~^][-+]?");
    }

    // ------------------------------------------------------------ 单个参数

    /** 校验一个 token 是否符合参数类型，不符合返回错误。 */
    private Err check(Cmd.Param p, Cmd.Tok t) {
        String s = t.s;
        int a = t.start, b = t.start + s.length();
        switch (p.type) {
            case "lit":
                return s.equals(p.name) ? null : new Err(a, b, "这里应为 " + p.name + "，而不是 " + s);
            case "int":
                return s.matches("[-+]?[0-9]+") ? null : new Err(a, b, p.name + " 应为整数：" + s);
            case "float":
                return Cmd.isCoord(s) || s.matches("[-+]?[0-9]*\\.?[0-9]+") ? null : new Err(a, b, p.name + " 应为数字：" + s);
            case "bool":
                return s.equals("true") || s.equals("false") ? null : new Err(a, b, p.name + " 只能是 true 或 false");
            case "enum": {
                StringBuilder opts = new StringBuilder();
                for (String o : p.arg.split(",")) {
                    String k = o.split("=")[0];
                    if (k.equals(s)) return null;
                    if (opts.length() < 40) opts.append(opts.length() > 0 ? "、" : "").append(k);
                }
                return new Err(a, b, "无效的" + p.name + "：" + s + "（可选：" + opts + "）");
            }
            case "sel": return selector(s, a);
            case "item": case "block": case "entity": case "effect": case "enchant": case "sound": case "particle": case "animation":
                return id(p.type, s, a);
            case "json": return json(s, a);
            case "state": return state(s, a);
            case "slot": {
                for (String x : Cmd.SLOT_IDS) if (x.equals(s)) return null;
                return s.matches("[0-9]+") ? null : new Err(a, b, "无效的槽位：" + s);
            }
            default: return null;   // text 等：任何内容都可以
        }
    }

    private static final Map<String, String> KIND_CN = new HashMap<>();
    static {
        KIND_CN.put("item", "物品"); KIND_CN.put("block", "方块"); KIND_CN.put("entity", "实体");
        KIND_CN.put("effect", "效果"); KIND_CN.put("enchant", "附魔"); KIND_CN.put("sound", "声音");
        KIND_CN.put("particle", "粒子"); KIND_CN.put("animation", "动画");
    }

    /** ID 校验：词典里没有的报“未知的xxx”。带自定义命名空间（非 minecraft:）的一律放行。 */
    private Err id(String kind, String raw, int at) {
        String s = raw;
        int br = s.indexOf('[');
        if (br > 0) s = s.substring(0, br);       // 方块状态不算在 ID 里
        int b = at + raw.length();
        if (s.isEmpty()) return new Err(at, b, KIND_CN.get(kind) + " ID 为空");
        if (s.startsWith("minecraft:")) s = s.substring(10);
        else if (s.indexOf(':') > 0) return null;
        List<String[]> l = cmd.dict.get(kind);
        if (l == null || l.isEmpty()) return null;
        if (kind.equals("item")) {                     // 物品 ID 里也包含方块
            if (has(l, s)) return null;
            List<String[]> bl = cmd.dict.get("block");
            if (bl != null && has(bl, s)) return null;
        } else if (has(l, s)) return null;
        return new Err(at, b, "未知的" + KIND_CN.get(kind) + "：" + raw);
    }

    private static boolean has(List<String[]> l, String id) {
        for (String[] e : l) if (e[0].equals(id)) return true;
        return false;
    }

    // ------------------------------------------------------------ JSON / 方块状态

    private Err json(String s, int at) {
        char c = s.charAt(0);
        if (c != '{' && c != '[') return new Err(at, at + s.length(), "JSON 必须以 { 开头");
        Deque<int[]> st = new ArrayDeque<>();
        boolean q = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (q) { if (ch == '\\') i++; else if (ch == '"') q = false; continue; }
            if (ch == '"') { q = true; continue; }
            if (ch == '{' || ch == '[') st.push(new int[]{ch, i});
            else if (ch == '}' || ch == ']') {
                if (st.isEmpty()) return new Err(at + i, at + i + 1, "多余的 " + ch);
                int open = st.pop()[0];
                if ((open == '{') != (ch == '}'))
                    return new Err(at + i, at + i + 1, (open == '{' ? "这里应为 }，而不是 ]" : "这里应为 ]，而不是 }"));
            }
        }
        if (q) return new Err(at + s.length(), at + s.length(), "字符串缺少结束的引号 \"");
        if (!st.isEmpty()) return new Err(at + s.length(), at + s.length(), "缺少 " + (st.peek()[0] == '{' ? "}" : "]"));
        return null;
    }

    private Err state(String s, int at) {
        if (!s.startsWith("[")) return new Err(at, at + s.length(), "方块状态必须以 [ 开头");
        if (!s.endsWith("]")) return new Err(at + s.length(), at + s.length(), "缺少 ]");
        return null;
    }

    // ------------------------------------------------------------ 目标选择器

    private static final Set<String> FLOAT_KEYS = new HashSet<>(Arrays.asList("r", "rm", "x", "y", "z", "dx", "dy", "dz", "rx", "rxm", "ry", "rym"));
    private static final Set<String> INT_KEYS = new HashSet<>(Arrays.asList("c", "l", "lm"));

    Err selector(String s, int at) {
        SelParse sp = SelParse.parse(s);
        int end = at + s.length();
        String base = sp.base;
        if (base.startsWith("@")) {
            boolean ok = false;
            for (String[] x : Cmd.SELECTORS) ok |= x[0].equals(base);
            if (!ok) return new Err(at, at + base.length(), base.length() == 1 ? "目标选择器不完整，应为 @a @e @p @r @s 等" : "未知的目标选择器：" + base);
        } else if (sp.open >= 0) {
            return new Err(at + sp.open, at + sp.open + 1, "只有 @ 选择器才能带 [ ] 筛选参数");
        }
        if (sp.open < 0) return null;
        for (SelParse.Arg a : sp.args) {
            Err e = selArg(a, at);
            if (e != null) return e;
        }
        if (!sp.closed) return new Err(end, end, "缺少右方括号 ]");
        if (sp.closeAt < s.length() - 1)
            return new Err(at + sp.closeAt + 1, end, "选择器 ] 之后不能再有内容：" + s.substring(sp.closeAt + 1));
        SelParse.Arg last = sp.last();
        if (last != null && last.commaAfter) return new Err(at + sp.closeAt, at + sp.closeAt, "逗号后面缺少参数");
        return null;
    }

    private Err selArg(SelParse.Arg a, int at) {
        int ks = at + a.ks, ke = ks + a.key.length();
        if (a.key.isEmpty()) return new Err(ks, ks + 1, "参数名为空");
        boolean known = false;
        for (String[] k : Cmd.KEYS) known |= k[0].equals(a.key);
        if (!known) return new Err(ks, ke, "未知的选择器参数：" + a.key);
        if (!a.eq) return new Err(ke, ke, "参数 " + a.key + " 后面缺少 =");
        int vs = at + a.vs;
        String key = a.key;

        if (Cmd.OBJ_KEYS.contains(key)) return objArg(a, at);
        if (a.val.isEmpty()) return new Err(vs, vs, "参数 " + key + " 的值为空");
        int ve = vs + a.val.length();
        String v = a.val;
        if (FLOAT_KEYS.contains(key)) {
            if (!v.matches("[~^]?[-+]?[0-9]*\\.?[0-9]*") || v.equals("-") || v.equals("+"))
                return new Err(vs, ve, key + " 应为数字：" + v);
        } else if (INT_KEYS.contains(key)) {
            if (!v.matches("[-+]?[0-9]+")) return new Err(vs, ve, key + " 应为整数：" + v);
        } else if (key.equals("m")) {
            if (!v.matches("survival|creative|adventure|spectator|s|c|a|d|default|[0-2]|6"))
                return new Err(vs, ve, "无效的游戏模式：" + v + "（可选：survival、creative、adventure、spectator）");
        } else if (key.equals("type")) {
            return id("entity", v, vs);
        }
        return null;
    }

    private Err objArg(SelParse.Arg a, int at) {
        String key = a.key;
        int vs = at + a.vs;
        if (a.array) {
            if (!key.equals("hasitem")) return new Err(vs, Math.max(vs + 1, at + a.ve), key + " 的值必须以 { 开头");
            if (a.elems.isEmpty() && a.arrClosed) return new Err(vs, at + a.ve, "hasitem 数组不能为空");
            for (SelParse.Arg e : a.elems) {
                int es = at + e.ks;
                if (!e.braced) return new Err(es, Math.max(es + 1, at + e.ve), "数组里的每一项都必须是 { } 对象");
                Err x = objBody(key, e, at, es);
                if (x != null) return x;
            }
            SelParse.Arg lastEl = a.elems.isEmpty() ? null : a.elems.get(a.elems.size() - 1);
            if (lastEl != null && lastEl.commaAfter) { int p = at + lastEl.ve; return new Err(p, p + 1, "逗号后面缺少对象"); }
            if (!a.arrClosed) { int end = at + a.ve; return new Err(end, end, "hasitem 数组缺少右方括号 ]"); }
            return null;
        }
        if (!a.braced) {
            int ve = at + a.ve;
            return a.val.isEmpty() ? new Err(vs, vs, key + " 的值必须以 { 开头") : new Err(vs, Math.max(vs + 1, ve), key + " 的值必须以 { 开头");
        }
        return objBody(key, a, at, vs);
    }

    /** { } 对象内部校验（a 为持有子参数的对象）。 */
    private Err objBody(String key, SelParse.Arg a, int at, int vs) {
        boolean fixed = Cmd.NESTED_SUB_KEYS.containsKey(key);
        boolean hasItem = false;
        for (SelParse.Arg x : a.subs) {
            int xs = at + x.ks, xe = xs + x.key.length();
            if (x.key.isEmpty()) return new Err(xs, xs + 1, "子参数名为空");
            if (fixed) {
                boolean ok = false;
                for (String[] k : Cmd.NESTED_SUB_KEYS.get(key)) ok |= k[0].equals(x.key);
                if (!ok) return new Err(xs, xe, key + " 没有子参数：" + x.key);
            }
            if (!x.eq) return new Err(xe, xe, "子参数 " + x.key + " 后面缺少 =");
            int xvs = at + x.vs, xve = xvs + x.val.length();
            if (x.val.isEmpty()) return new Err(xvs, xvs, "子参数 " + x.key + " 的值为空");
            Err e = null;
            if (key.equals("hasitem")) {
                switch (x.key) {
                    case "item": hasItem = true; e = id("item", x.val, xvs); break;
                    case "quantity": case "data": case "slot": e = range(x.val, xvs, x.key); break;
                    case "location": {
                        boolean ok = false;
                        for (String l : Cmd.LOCATION_IDS) ok |= l.equals(x.val);
                        if (!ok) e = new Err(xvs, xve, "无效的检查位置：" + x.val);
                        break;
                    }
                    default: break;
                }
            } else if (key.equals("scores")) {
                e = range(x.val, xvs, "分数");
            } else if (key.equals("haspermission")) {
                if (!x.val.equals("enabled") && !x.val.equals("disabled"))
                    e = new Err(xvs, xve, "权限只能是 enabled 或 disabled");
            }
            if (e != null) return e;
        }
        if (!a.objClosed) {
            int end = at + a.ve;
            return new Err(end, end, "缺少右花括号 }");
        }
        if (key.equals("hasitem") && !hasItem) return new Err(vs, at + a.objEnd, "hasitem 缺少必填的子参数 item");
        return null;
    }

    /** 数值或范围：5、1..、..5、1..5、-3..3（可带 !）。 */
    private static Err range(String v, int at, String what) {
        String s = v.startsWith("!") ? v.substring(1) : v;
        int end = at + v.length();
        if (s.equals("..")) return new Err(at, end, "范围的数值为空");
        if (s.matches("-?[0-9]+(\\.[0-9]+)?") || s.matches("(-?[0-9]+(\\.[0-9]+)?)?\\.\\.(-?[0-9]+(\\.[0-9]+)?)?")) return null;
        return new Err(at, end, what + " 应为整数或范围（如 1、1..、..5、1..5），而不是 " + v);
    }
}
