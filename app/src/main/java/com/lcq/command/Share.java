package com.lcq.command;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** 分享码：LCQ3: + Base64(GZIP(版本号 + 栏目名 + 简介 + 标签列表 + 指令列表))。标签数量无上限。 */
public class Share {
    public static class Entry {
        public String content;
        public final List<String> tags = new ArrayList<>();
        public Entry(String content) { this.content = content; }
    }
    public static class Group {
        public String name;
        public boolean pinned;
        public String intro;
        public final List<String> tags = new ArrayList<>();
        public final List<Entry> cmds = new ArrayList<>();
        public Group(String name) { this.name = name; }
    }
    private static final String PREFIX = "LCQ3:";
    private static final int VERSION = 3;

    public static String encode(Group g) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(bytes))) {
                o.writeInt(VERSION);
                write(o, g.name);
                write(o, g.intro == null ? "" : g.intro);
                writeStrList(o, g.tags);
                o.writeInt(g.cmds.size());
                for (Entry e : g.cmds) {
                    write(o, e.content == null ? "" : e.content);
                    writeStrList(o, e.tags);
                }
            }
            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public static Group decode(String code) {
        if (code == null || code.length() > 2000000) return null;
        int at = code.indexOf(PREFIX);
        if (at < 0) return null;
        String body = code.substring(at + PREFIX.length()).replaceAll("\\s", "");
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(
                new ByteArrayInputStream(Base64.getUrlDecoder().decode(body))))) {
            int version = in.readInt();
            if (version != VERSION) return null;
            Group g = new Group(read(in));
            g.intro = read(in);
            readStrList(in, g.tags);
            int n = in.readInt();
            if (n < 0 || n > 5000) return null;
            int total = 0;
            for (int i = 0; i < n; i++) {
                Entry e = new Entry(read(in));
                readStrList(in, e.tags);
                if ((total += e.content.length()) > 2000000) return null;
                g.cmds.add(e);
            }
            return g;
        } catch (IOException | IllegalArgumentException e) { return null; }
    }

    private static void write(DataOutputStream o, String s) throws IOException {
        byte[] b = s.getBytes("UTF-8"); o.writeInt(b.length); o.write(b);
    }
    private static void writeStrList(DataOutputStream o, List<String> list) throws IOException {
        o.writeInt(list.size());
        for (String s : list) write(o, s == null ? "" : s);
    }
    private static String read(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 100000) throw new IOException("bad length");
        byte[] b = new byte[n]; in.readFully(b); return new String(b, "UTF-8");
    }
    private static void readStrList(DataInputStream in, List<String> list) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 1000) throw new IOException("bad tag count");
        for (int i = 0; i < n; i++) list.add(read(in));
    }
}
