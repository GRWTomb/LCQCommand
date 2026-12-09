package com.lcq.command;

import java.util.ArrayList;
import java.util.List;

/**
 * 目标选择器的词法 + 语法解析（纯 Java）。
 * 把 "@a[type=!pig,hasitem={item=apple,quantity=1..},scores={a=1..5}]" 解析成一棵小树，
 * 补全（Cmd.selector）和错误检查（Lint）共用同一棵树，不再各自数括号。
 *
 * 容错：输入写到一半也能解析，未闭合的括号用 closed=false 表示。
 */
final class SelParse {
    /** 一个参数：key=value；value 为花括号对象时 subs 里放子参数。 */
    static final class Arg {
        String key = "";
        int ks;                    // key 起点（相对整个 token）
        boolean eq;                // 是否已写 =
        boolean neg;               // 值前有 !
        String val = "";           // 值（不含 !，对象型参数为空串）
        int vs, ve;                // 值起点 / 终点
        boolean braced;            // 值以 { 开头
        boolean array;             // 值以 [ 开头（hasitem=[{...},{...}]）
        boolean arrClosed;         // 数组已写 ]
        final List<Arg> elems = new ArrayList<>();   // 数组里的每个 { } 对象（braced / subs / objClosed 同上）
        boolean objClosed;         // 对象已写 }
        int objEnd;                // } 之后的位置
        boolean commaAfter;        // 后面跟了逗号
        final List<Arg> subs = new ArrayList<>();
    }

    String base = "";
    int open = -1;
    boolean closed;
    int closeAt = -1;
    int length;
    final List<Arg> args = new ArrayList<>();

    static SelParse parse(String s) {
        SelParse p = new SelParse();
        p.length = s.length();
        p.open = s.indexOf('[');
        p.base = p.open < 0 ? s : s.substring(0, p.open);
        if (p.open < 0) return p;
        int n = s.length();
        int i = p.open + 1;
        while (i < n) {
            if (s.charAt(i) == ']') { p.closed = true; p.closeAt = i; break; }
            Arg a = new Arg();
            a.ks = i;
            int k = i;
            while (k < n && "=,]".indexOf(s.charAt(k)) < 0) k++;
            a.key = s.substring(i, k);
            i = k;
            if (i < n && s.charAt(i) == '=') {
                a.eq = true;
                i++;
                if (i < n && s.charAt(i) == '!') { a.neg = true; i++; }
                a.vs = i;
                if (i < n && s.charAt(i) == '{') {
                    a.braced = true;
                    i = parseObject(s, i + 1, a);
                    a.ve = i;
                } else if (i < n && s.charAt(i) == '[') {
                    a.array = true;
                    i = parseArray(s, i + 1, a);
                    a.ve = i;
                } else {
                    int j = i;
                    boolean q = false;
                    while (j < n) {
                        char c = s.charAt(j);
                        if (c == '"') q = !q;
                        else if (!q && (c == ',' || c == ']')) break;
                        j++;
                    }
                    a.val = s.substring(i, j);
                    i = j;
                    a.ve = i;
                }
            } else {
                a.vs = a.ve = i;
            }
            p.args.add(a);
            if (i < n && s.charAt(i) == ',') { a.commaAfter = true; i++; }
            else if (i < n && s.charAt(i) != ']') i++;   // 防止死循环
        }
        return p;
    }

    /** 解析 [ 之后的对象数组，返回结束位置（] 之后一位，或字符串末尾）。 */
    private static int parseArray(String s, int i, Arg owner) {
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == ']') { owner.arrClosed = true; return i + 1; }
            Arg e = new Arg();
            e.ks = i;
            if (c == '{') {
                e.braced = true;
                i = parseObject(s, i + 1, e);
            } else {                       // 不是 { ：吞到下一个逗号或 ]，交给错误检查报错
                int j = i;
                boolean q = false;
                while (j < n) {
                    char d = s.charAt(j);
                    if (d == '"') q = !q;
                    else if (!q && (d == ',' || d == ']')) break;
                    j++;
                }
                e.val = s.substring(i, j);
                i = j;
            }
            e.ve = i;
            owner.elems.add(e);
            if (i < n && s.charAt(i) == ',') { e.commaAfter = true; i++; }
            else if (i < n && s.charAt(i) != ']') i++;
        }
        return n;
    }

    /** 解析 { 之后的子参数，返回结束位置（} 之后一位，或字符串末尾）。 */
    private static int parseObject(String s, int i, Arg owner) {
        int n = s.length();
        while (i < n) {
            if (s.charAt(i) == '}') { owner.objClosed = true; owner.objEnd = i + 1; return i + 1; }
            if (s.charAt(i) == ']') return i;
            Arg a = new Arg();
            a.ks = i;
            int k = i;
            while (k < n && "=,}]".indexOf(s.charAt(k)) < 0) k++;
            a.key = s.substring(i, k);
            i = k;
            if (i < n && s.charAt(i) == '=') {
                a.eq = true;
                i++;
                if (i < n && s.charAt(i) == '!') { a.neg = true; i++; }
                a.vs = i;
                boolean q = false;
                int j = i;
                while (j < n) {
                    char c = s.charAt(j);
                    if (c == '"') q = !q;
                    else if (!q && (c == ',' || c == '}' || c == ']')) break;
                    j++;
                }
                a.val = s.substring(i, j);
                i = j;
                a.ve = i;
            } else {
                a.vs = a.ve = i;
            }
            owner.subs.add(a);
            if (i < n && s.charAt(i) == ',') { a.commaAfter = true; i++; }
            else if (i < n && s.charAt(i) == ']') return i;      // 对象没写 } 就遇到 ]：对象未闭合，交还给外层
            else if (i < n && s.charAt(i) != '}') i++;
        }
        return n;
    }

    Arg last() { return args.isEmpty() ? null : args.get(args.size() - 1); }
}
