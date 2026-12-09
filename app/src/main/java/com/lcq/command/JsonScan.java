package com.lcq.command;

import java.util.ArrayList;
import java.util.List;

/**
 * JSON 参数的逐字符扫描：得到“光标处在哪一层、哪个键下面、正在等键/冒号/值/逗号”，
 * 补全据此给出下一步（键名、值、{ [ , } ]），不再只看括号计数。
 * 容错：写到一半的 JSON 也能扫描。
 */
final class JsonScan {
    static final int KEY = 0, AFTER_KEY = 1, VALUE = 2, AFTER_VALUE = 3;

    static final class Frame {
        final char type;          // '{' 或 '['
        int state;
        String key;               // '{' 里当前（最近写完的）键
        Frame(char type) { this.type = type; this.state = type == '{' ? KEY : VALUE; }
    }

    final List<Frame> stack = new ArrayList<>();
    boolean inString, strIsKey;
    int strStart;
    String partial = "";          // 正在输入的字符串内容（不含引号）
    char lastSig;                 // 最后一个非空白字符

    Frame top() { return stack.isEmpty() ? null : stack.get(stack.size() - 1); }

    /** 祖先层的键路径（不含栈顶自己）。数组层不产生路径。 */
    List<String> path() {
        List<String> p = new ArrayList<>();
        for (int i = 0; i < stack.size() - 1; i++) {
            Frame f = stack.get(i);
            if (f.type == '{' && f.key != null) p.add(f.key);
        }
        return p;
    }

    static JsonScan scan(String s) {
        JsonScan j = new JsonScan();
        StringBuilder str = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            Frame top = j.top();
            if (j.inString) {
                if (c == '\\' && i + 1 < s.length()) { str.append(s.charAt(++i)); continue; }
                if (c == '"') {
                    j.inString = false;
                    j.lastSig = c;
                    if (top != null) {
                        if (top.type == '{' && top.state == KEY) { top.key = str.toString(); top.state = AFTER_KEY; }
                        else top.state = AFTER_VALUE;
                    }
                } else str.append(c);
                continue;
            }
            if (Character.isWhitespace(c)) continue;
            j.lastSig = c;
            if (c == '"') {
                j.inString = true; j.strStart = i; str.setLength(0);
                j.strIsKey = top != null && top.type == '{' && top.state == KEY;
            } else if (c == '{' || c == '[') {
                j.stack.add(new Frame(c));
            } else if (c == '}' || c == ']') {
                if (!j.stack.isEmpty()) j.stack.remove(j.stack.size() - 1);
                Frame t = j.top();
                if (t != null) t.state = AFTER_VALUE;
            } else if (c == ':') {
                if (top != null && top.state == AFTER_KEY) top.state = VALUE;
            } else if (c == ',') {
                if (top != null) { top.state = top.type == '{' ? KEY : VALUE; if (top.type == '{') top.key = null; }
            } else if (top != null && top.state == VALUE) {
                top.state = AFTER_VALUE;       // 数字 / true / false 等裸值
            }
            j.partial = "";
        }
        j.partial = j.inString ? str.toString() : "";
        return j;
    }
}
