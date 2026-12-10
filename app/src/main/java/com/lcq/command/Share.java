package com.lcq.command;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/**
 * 分享码。
 * LLS（当前）：汉字编码 + 更大的内置词典 + 自动选最优压缩策略，前缀只有三个字母。
 * LCQ5：与 LCQ4 内容相同，但用汉字代替 Base64 字符，每个字 14 位（Base64 为 6 位），字数约减少一半以上。
 * LCQ4：LCQ4: + Base64URL(原始 Deflate + 内置指令词典)。
 *   内容用变长整数编码，标签去重成标签表，再用常见指令片段作为预设词典压缩，
 *   同样内容的分享码比旧版短很多，指令越相似压缩越明显。
 * LCQ3（旧版）：仍可导入。
 * 注意：分享码本身就携带全部内容，没有服务器时长度不可能与内容多少无关，只能尽量压短。
 */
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
    private static final String PREFIX = "LLS";
    private static final String V5_PREFIX = "LCQ5:";
    private static final String V4_PREFIX = "LCQ4:";
    private static final int CJK_BASE = 0x4E00; // 一；连续 16384 个汉字，每字承载 14 位
    private static final String OLD_PREFIX = "LCQ3:";
    private static final int OLD_VERSION = 3;
    private static final int MAX_RAW = 4 * 1024 * 1024;

    /** 预设词典：越常用的片段放越靠后。只能追加或保持不变，改动会让已发出的分享码无法导入。 */
    private static final byte[] DICT = utf8(
            "minecraft:diamond_sword netherite_ingot iron_pickaxe golden_apple enchanted_book "
          + "stone dirt grass_block oak_log planks glass red_concrete white_concrete air "
          + "tickingarea add remove list scoreboard objectives players set operation "
          + "effect clear weather time day night query tag @a[tag= ,tag= ] [type= ,name= ,r= ,c=1] "
          + "title actionbar subtitle titleraw tellraw rawtext {\"rawtext\":[{\"text\":\"\"}]} "
          + "setblock destroy replace keep hollow outline "
          + "summon spawn_egg kill teleport tp give enchant replaceitem entity slot.weapon.mainhand "
          + "testfor testforblock clone structure save load mirror rotate "
          + "gamemode survival creative adventure spectator difficulty peaceful "
          + "function event fog camera playsound particle say msg me "
          + "/fill ~ ~ ~ ~ ~ ~ /setblock ~ ~ ~ /summon /give @s /effect @s /tp @s ~ ~ ~ "
          + "/scoreboard players add @s /tag @s add /tag @s remove /title @a title "
          + "/execute if entity @s[ ] /execute unless /execute at @e[type= ] run "
          + "/execute as @a[ ] at @s run /execute as @e[type=] at @s run "
          + "/execute positioned ~ ~ ~ /execute if block ~ ~ ~ /execute in overworld ");
    /** LLS 专用词典（与 DICT 分开，保证旧分享码仍能导入）。同样只能追加或保持不变。 */
    private static final byte[] DICT2 = utf8(
            "diamond emerald netherite golden iron stone wooden leather chainmail helmet chestplate leggings boots "
          + "sword pickaxe axe shovel hoe bow crossbow arrow shield trident totem_of_undying elytra "
          + "bedrock obsidian cobblestone sand gravel glass sandstone netherrack end_stone barrier command_block "
          + "chain_command_block repeating_command_block structure_block light_block "
          + "zombie skeleton creeper spider enderman villager pig cow sheep chicken horse wolf cat "
          + "armor_stand item xp_orb player husk piglin ghast blaze wither ender_dragon iron_golem "
          + "@p @r @s @e @a @initiator ~~~ ~ ^ ^ ^ "
          + "[x= ,y= ,z= ,dx= ,dy= ,dz= ,r= ,rm= ,m= ,l= ,lm= ,c= ,type= ,name= ,tag= ,scores={ },hasitem={item= }] "
          + "speed slowness haste strength instant_health instant_damage jump_boost regeneration resistance "
          + "fire_resistance water_breathing invisibility night_vision hunger weakness poison absorption saturation "
          + "levitation slow_falling darkness 255 true false 1 0 20 100 1000 "
          + "§a§b§c§e§f§l§r 第 关 开始 结束 欢迎 传送 回家 商店 出生点 提示 无敌 飞行 玩家 区域 范围 "
          + "/gamerule /time set day /weather clear /difficulty /xp /kill @e[type=item] /clear @s "
          + "/enchant @s /replaceitem entity @s /spawnpoint /setworldspawn /worldborder /fog /inputpermission "
          + "/scoreboard objectives add dummy /scoreboard objectives setdisplay sidebar "
          + "/scoreboard players set @s /scoreboard players remove @s /scoreboard players reset "
          + "/tellraw @a {\"rawtext\":[{\"text\":\"\"}]} /title @a actionbar /playsound /particle /camera "
          + "/fill ~ ~ ~ ~ ~ ~ air /fill ~ ~ ~ ~ ~ ~ replace /setblock ~ ~ ~ /clone ~ ~ ~ ~ ~ ~ ~ ~ ~ "
          + "/summon /give @s /effect @s /tp @s ~ ~ ~ /tag @s add /tag @s remove "
          + "/execute if entity @s[ ] /execute unless entity /execute if block ~ ~ ~ /execute unless block ~ ~ ~ "
          + "/execute positioned ~ ~ ~ /execute in overworld /execute as @a[ ] at @s run "
          + "/execute as @e[type=] at @s run /execute at @e[type= ] run /execute as @a at @s run ");
    private static byte[] utf8(String s) { try { return s.getBytes("UTF-8"); } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); } }

    public static String encode(Group g) {
        try {
            // 标签表：同一个标签只存一次，之后用序号引用
            LinkedHashMap<String, Integer> table = new LinkedHashMap<>();
            for (String t : g.tags) tagIndex(table, t);
            for (Entry e : g.cmds) for (String t : e.tags) tagIndex(table, t);

            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            putStr(raw, g.name);
            putStr(raw, g.intro == null ? "" : g.intro);
            putVar(raw, table.size());
            for (String t : table.keySet()) putStr(raw, t);
            putVar(raw, g.tags.size());
            for (String t : g.tags) putVar(raw, tagIndex(table, t));
            putVar(raw, g.cmds.size());
            for (Entry e : g.cmds) {
                putStr(raw, e.content == null ? "" : e.content);
                putVar(raw, e.tags.size());
                for (String t : e.tags) putVar(raw, tagIndex(table, t));
            }
            return PREFIX + toCjk(deflate(raw.toByteArray(), DICT2));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public static Group decode(String code) {
        if (code == null || code.length() > 4000000) return null;
        int at = code.indexOf(V5_PREFIX);
        if (at >= 0) return decodeV4Raw(fromCjk(code.substring(at + V5_PREFIX.length())), DICT);
        at = code.indexOf(V4_PREFIX);
        if (at >= 0) return decodeV4(code.substring(at + V4_PREFIX.length()));
        at = code.indexOf(OLD_PREFIX);
        if (at >= 0) return decodeV3(code.substring(at + OLD_PREFIX.length()));
        at = code.indexOf(PREFIX); // 放最后：旧版 Base64 正文里可能碰巧含有 LLS
        if (at >= 0) return decodeV4Raw(fromCjk(code.substring(at + PREFIX.length())), DICT2);
        return null;
    }

    private static Group decodeV4(String text) {
        try { return decodeV4Raw(Base64.getUrlDecoder().decode(text.replaceAll("\\s", "")), DICT); }
        catch (IllegalArgumentException e) { return null; }
    }
    private static Group decodeV4Raw(byte[] packed, byte[] dict) {
        if (packed == null) return null;
        try {
            byte[] raw = inflate(packed, dict);
            if (raw == null) return null;
            ByteArrayInputStream in = new ByteArrayInputStream(raw);
            Group g = new Group(getStr(in));
            g.intro = getStr(in);
            int tn = getVar(in);
            if (tn > 100000) return null;
            List<String> table = new ArrayList<>();
            for (int i = 0; i < tn; i++) table.add(getStr(in));
            readTags(in, table, g.tags);
            int n = getVar(in);
            if (n > 5000) return null;
            for (int i = 0; i < n; i++) {
                Entry e = new Entry(getStr(in));
                readTags(in, table, e.tags);
                g.cmds.add(e);
            }
            return g;
        } catch (IOException | IllegalArgumentException e) { return null; }
    }

    private static Group decodeV3(String text) {
        String body = text.replaceAll("\\s", "");
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(
                new ByteArrayInputStream(Base64.getUrlDecoder().decode(body))))) {
            int version = in.readInt();
            if (version != OLD_VERSION) return null;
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

    // ---- 汉字编码：每字 14 位 ----
    private static String toCjk(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 8 / 14 + 2);
        int acc = 0, bits = 0;
        for (byte b : data) {
            acc = (acc << 8) | (b & 0xFF); bits += 8;
            while (bits >= 14) { bits -= 14; sb.append((char) (CJK_BASE + ((acc >> bits) & 0x3FFF))); }
            acc &= (1 << bits) - 1;
        }
        if (bits > 0) sb.append((char) (CJK_BASE + ((acc << (14 - bits)) & 0x3FFF)));
        return sb.toString();
    }
    private static byte[] fromCjk(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int acc = 0, bits = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isWhitespace(ch)) continue;
            int v = ch - CJK_BASE;
            if (v < 0 || v >= 0x4000) return null;
            acc = (acc << 14) | v; bits += 14;
            while (bits >= 8) { bits -= 8; out.write((acc >> bits) & 0xFF); }
            acc &= (1 << bits) - 1;
        }
        return out.toByteArray();
    }

    // ---- 压缩 ----
    /** 试几种压缩策略，取最短的一个。 */
    private static byte[] deflate(byte[] data, byte[] dict) {
        byte[] best = null;
        for (int strategy : new int[]{Deflater.DEFAULT_STRATEGY, Deflater.FILTERED}) {
            Deflater d = new Deflater(Deflater.BEST_COMPRESSION, true);
            try {
                d.setStrategy(strategy);
                d.setDictionary(dict);
                d.setInput(data); d.finish();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                while (!d.finished()) out.write(buf, 0, d.deflate(buf));
                if (best == null || out.size() < best.length) best = out.toByteArray();
            } finally { d.end(); }
        }
        return best;
    }
    private static byte[] inflate(byte[] data, byte[] dict) throws IOException {
        Inflater inf = new Inflater(true);
        try {
            inf.setDictionary(dict);
            inf.setInput(data);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) return null; // 不完整
                out.write(buf, 0, n);
                if (out.size() > MAX_RAW) return null;
            }
            return out.toByteArray();
        } catch (DataFormatException e) { return null;
        } finally { inf.end(); }
    }

    // ---- 变长整数 / 字符串 ----
    private static int tagIndex(Map<String, Integer> table, String t) {
        if (t == null) t = "";
        Integer i = table.get(t);
        if (i == null) { i = table.size(); table.put(t, i); }
        return i;
    }
    private static void putVar(ByteArrayOutputStream o, int v) {
        while ((v & ~0x7F) != 0) { o.write((v & 0x7F) | 0x80); v >>>= 7; }
        o.write(v);
    }
    private static int getVar(ByteArrayInputStream in) throws IOException {
        int r = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int b = in.read();
            if (b < 0) throw new IOException("eof");
            r |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) { if (r < 0) throw new IOException("bad int"); return r; }
        }
        throw new IOException("bad int");
    }
    private static void putStr(ByteArrayOutputStream o, String s) throws IOException {
        byte[] b = s == null ? new byte[0] : s.getBytes("UTF-8");
        putVar(o, b.length); o.write(b);
    }
    private static String getStr(ByteArrayInputStream in) throws IOException {
        int n = getVar(in);
        if (n > in.available()) throw new IOException("bad length");
        byte[] b = new byte[n]; in.read(b, 0, n);
        return new String(b, "UTF-8");
    }
    private static void readTags(ByteArrayInputStream in, List<String> table, List<String> out) throws IOException {
        int n = getVar(in);
        if (n > 1000) throw new IOException("bad tag count");
        for (int i = 0; i < n; i++) {
            int k = getVar(in);
            if (k >= table.size()) throw new IOException("bad tag index");
            out.add(table.get(k));
        }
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
