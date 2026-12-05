package com.lcq.command;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** 分享码：LCQ1: + Base64(GZIP(栏目名 + 指令列表))。空格原样保留。 */
public class Share {
    public static class Group {
        public String name; public boolean pinned;
        public final List<String> cmds = new ArrayList<>();
        public Group(String name) { this.name = name; }
    }
    private static final String PREFIX = "LCQ1:";

    public static String encode(Group g) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(bytes))) {
                write(o, g.name);
                o.writeInt(g.cmds.size());
                for (String c : g.cmds) write(o, c);
            }
            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    /** 无效的分享码返回 null。 */
    public static Group decode(String code) {
        if (code == null || code.length() > 200000) return null;
        int at = code.indexOf(PREFIX);
        if (at < 0) return null;
        String body = code.substring(at + PREFIX.length()).replaceAll("\\s", "");
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(
                new ByteArrayInputStream(Base64.getUrlDecoder().decode(body))))) {
            Group g = new Group(read(in));
            int n = in.readInt();
            if (n < 0 || n > 5000) return null;
            int total = 0;
            for (int i = 0; i < n; i++) {
                String c = read(in);
                if ((total += c.length()) > 2000000) return null;
                g.cmds.add(c);
            }
            return g;
        } catch (IOException | IllegalArgumentException e) { return null; }
    }

    private static void write(DataOutputStream o, String s) throws IOException {
        byte[] b = s.getBytes("UTF-8"); o.writeInt(b.length); o.write(b);
    }
    private static String read(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 100000) throw new IOException("bad length");
        byte[] b = new byte[n]; in.readFully(b); return new String(b, "UTF-8");
    }
}
