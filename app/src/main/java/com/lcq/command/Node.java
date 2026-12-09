package com.lcq.command;

/**
 * 语法节点：commands.txt 里一个 <名:类型:参数> 或一个裸关键字。
 * 借鉴 CHelper 的 node 模型：每个节点自带类型、是否必填、可接受的取值，
 * 以及"不接受"时的中文原因，供校验层直接产出诊断。
 */
public class Node {
    public static final String
            LIT = "lit", SEL = "sel", ENUM = "enum", BOOL = "bool", ITEM = "item",
            BLOCK = "block", ENTITY = "entity", EFFECT = "effect", ENCHANT = "enchant",
            SOUND = "sound", PARTICLE = "particle", ANIMATION = "animation", INT = "int",
            FLOAT = "float", SLOT = "slot", TEXT = "text", REST = "rest", JSON = "json",
            STATE = "state", POS = "pos", CHAIN = "chain", CMD = "cmd";

    public final String name, type, arg;
    public final boolean optional;
    /** enum 的英文键与中文释义，下标一一对应。 */
    public final String[] keys, cns;
    /** int / float 的常用值。 */
    public final String[] presets;

    private Node(String name, String type, String arg, boolean optional) {
        this.name = name;
        this.type = type == null || type.isEmpty() ? TEXT : type;
        this.arg = arg == null ? "" : arg;
        this.optional = optional;
        if (ENUM.equals(this.type)) {
            String[] parts = this.arg.split(",");
            keys = new String[parts.length];
            cns = new String[parts.length];
            for (int i = 0; i < parts.length; i++) {
                String[] kv = splitEnum(parts[i]);
                keys[i] = kv[0];
                cns[i] = kv[1].isEmpty() ? kv[0] : kv[1];
            }
        } else {
            keys = new String[0];
            cns = new String[0];
        }
        if (INT.equals(this.type) || FLOAT.equals(this.type)) {
            presets = this.arg.isEmpty() ? new String[0] : this.arg.split(",");
        } else {
            presets = new String[0];
        }
    }

    /** 拆分 enum 的 k=v；键本身可能以 = 结尾（如 ==、<=、>==），所以按"第一个中日韩字符"切。 */
    private static String[] splitEnum(String it) {
        int i = 0;
        while (i < it.length() && it.charAt(i) < 0x80) i++;
        if (i == 0) return new String[]{"", it};
        String k = it.substring(0, i);
        String v = it.substring(i);
        if (k.endsWith("=")) k = k.substring(0, k.length() - 1);
        return new String[]{k, v};
    }

    public static Node literal(String word) { return new Node(word, LIT, "", false); }

    public static Node parse(String word) {
        String w = word;
        boolean opt = w.startsWith("?");
        if (opt) w = w.substring(1);
        if (w.length() > 2 && w.startsWith("<") && w.endsWith(">")) {
            String[] x = w.substring(1, w.length() - 1).split(":", 3);
            String n = x[0];
            String t = x.length > 1 ? x[1] : TEXT;
            String a = x.length > 2 ? x[2] : "";
            return new Node(n, t, a, opt);
        }
        return new Node(w, LIT, "", opt);
    }

    /** 语法行里的写法：<名> 必填，[名] 可选。 */
    public String label() { return optional ? "[" + name + "]" : "<" + name + ">"; }

    public boolean accepts(String s) { return reject(s) == null; }

    /** 返回不接受的原因；null 表示可以接受。空串表示还没开始输入，一律放行。 */
    public String reject(String s) {
        if (s == null || s.isEmpty()) return null;
        switch (type) {
            case LIT:
                return s.equalsIgnoreCase(name) ? null : "这里应填关键字 " + name;
            case INT:
                if (s.matches("[-+]?[0-9]+")) return null;
                if (s.matches("[~^][-+]?[0-9]*\\.?[0-9]*")) return null;
                return "这里要填整数，" + s + " 不是";
            case FLOAT:
                if (s.matches("[~^]?[-+]?[0-9]*\\.?[0-9]*") && s.matches(".*[0-9~^].*")) return null;
                return "这里要填数字或坐标，" + s + " 不是";
            case BOOL:
                return s.equals("true") || s.equals("false") ? null : "这里只能填 true 或 false";
            case ENUM:
                for (String k : keys) if (k.equals(s)) return null;
                return "这里只能填 " + join(keys) + " 之一";
            case POS:
                return s.matches("[~^]?[-+]?[0-9]*\\.?[0-9]*") ? null : "这里要填坐标，" + s + " 不是";
            case JSON:
                if (!s.startsWith("{")) return "JSON 组件要以 { 开头";
                if (unbalanced(s)) return "JSON 的括号没有闭合，检查 } 是否漏了";
                return null;
            case STATE:
                if (!s.startsWith("[")) return "方块状态要写成 [键=值]";
                if (unbalanced(s)) return "方块状态的 ] 没有闭合";
                return null;
            case SEL:
                if (s.startsWith("@")) {
                    if (unbalanced(s)) return "目标选择器的 ] 没有闭合";
                    return null;
                }
                return null;
            case CHAIN:
                return null;
            default:
                return null;
        }
    }

    /** 方括号 / 花括号 / 引号是否配平。 */
    public static boolean unbalanced(String s) {
        int sq = 0, cu = 0;
        boolean q = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (q) {
                if (c == '\\') { i++; continue; }
                if (c == '"') q = false;
                continue;
            }
            if (c == '"') { q = true; continue; }
            if (c == '[') sq++;
            else if (c == ']') sq--;
            else if (c == '{') cu++;
            else if (c == '}') cu--;
            if (sq < 0 || cu < 0) return true;
        }
        return q || sq != 0 || cu != 0;
    }

    private static String join(String[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(a[i]);
        }
        return sb.toString();
    }
}
