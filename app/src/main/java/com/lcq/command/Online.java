package com.lcq.command;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 联网数据：从 Mojang 官方 bedrock-samples 获取最新的物品/方块 ID、中文名和图标路径。
 * 任何一步失败都静默跳过，继续使用内置词典，不影响离线使用。
 * 下载过的文件缓存在应用内部存储，3 天内不重复下载。
 */
public class Online {
    /** 依次尝试的镜像：jsDelivr 在国内通常更快，GitHub 原始地址作为备用。 */
    static final String[] BASES = {
        "https://cdn.jsdelivr.net/gh/Mojang/bedrock-samples@main/resource_pack/",
        "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/"
    };
    private static final long MAX_AGE_MS = 3L * 24 * 3600 * 1000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean started;

    /** 物品 ID → 图标路径（如 textures/items/door_acacia），来自 item_texture.json。 */
    static final Map<String, String> ICON_PATH = new ConcurrentHashMap<>();

    static synchronized void start(Context ctx, final Cmd engine, final Runnable changed) {
        if (started) return;
        started = true;
        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                try {
                    String lang = cached(app, "zh_CN.lang", "texts/zh_CN.lang");
                    String tex = cached(app, "item_texture.json", "textures/item_texture.json");
                    if (tex != null) parseTextures(tex);
                    if (lang == null) return;
                    final Map<String, String> items = new HashMap<>();
                    final Map<String, String> blocks = new HashMap<>();
                    final Map<String, String> entities = new HashMap<>();
                    final Map<String, String> effects = new HashMap<>();
                    final Map<String, String> enchantments = new HashMap<>();
                    final Map<String, String> sounds = new HashMap<>();
                    final Map<String, String> particles = new HashMap<>();
                    parseLang(lang, items, blocks, entities, effects, enchantments, sounds, particles);
                    MAIN.post(new Runnable() {
                        public void run() {
                            engine.mergeDict("item", items);
                            engine.mergeDict("block", blocks);
                            engine.mergeDict("entity", entities);
                            engine.mergeDict("effect", effects);
                            engine.mergeDict("enchant", enchantments);
                            engine.mergeDict("sound", sounds);
                            engine.mergeDict("particle", particles);
                            if (changed != null) changed.run();
                        }
                    });
                } catch (Throwable ignored) { /* 联网失败：继续使用内置词典 */ }
            }
        }, "LCQ-online").start();
    }

    /** zh_CN.lang：每行 key=中文名，item.xxx.name / tile.xxx.name / entity.xxx.name 等。 */
    static void parseLang(String text,
                          Map<String, String> items,
                          Map<String, String> blocks,
                          Map<String, String> entities,
                          Map<String, String> effects,
                          Map<String, String> enchantments,
                          Map<String, String> sounds,
                          Map<String, String> particles) {
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = line.substring(eq + 1);
            int tab = val.indexOf('\t');            // 行尾注释以 Tab 分隔
            if (tab >= 0) val = val.substring(0, tab);
            val = val.trim();
            if (val.isEmpty() || !key.endsWith(".name")) continue;
            key = key.substring(0, key.length() - 5);
            String id = key.substring(key.indexOf('.') + 1);
            if (id.startsWith("minecraft:")) id = id.substring(10);
            if (!id.matches("[a-z0-9_]+")) continue;  // 带变体后缀的条目跳过
            if (key.startsWith("item.")) items.put(id, val);
            else if (key.startsWith("tile.")) { items.put(id, val); blocks.put(id, val); }
            else if (key.startsWith("entity.")) entities.put(id, val);
            else if (key.startsWith("effect.")) effects.put(id, val);
            else if (key.startsWith("enchantment.")) enchantments.put(id, val);
            else if (key.startsWith("sound.")) sounds.put(id, val);
            else if (key.startsWith("particle.")) particles.put(id, val);
        }
    }

    /** item_texture.json → ICON_PATH。textures 可能是字符串、数组或对象。 */
    static void parseTextures(String json) {
        try {
            JSONObject data = new JSONObject(json).optJSONObject("texture_data");
            if (data == null) return;
            Iterator<String> it = data.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject o = data.optJSONObject(k);
                if (o == null) continue;
                Object t = o.opt("textures");
                if (t instanceof JSONArray && ((JSONArray) t).length() > 0) t = ((JSONArray) t).get(0);
                String path = null;
                if (t instanceof String) path = (String) t;
                else if (t instanceof JSONObject) path = ((JSONObject) t).optString("path", null);
                if (path != null && !path.isEmpty()) ICON_PATH.put(k, path);
            }
        } catch (Exception ignored) { }
    }

    /** 读取缓存；过期或不存在则下载；下载失败时退回旧缓存。 */
    private static String cached(Context app, String name, String rel) {
        File dir = new File(app.getFilesDir(), "online");
        File f = new File(dir, name);
        boolean fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < MAX_AGE_MS;
        if (!fresh) {
            for (String base : BASES) {
                byte[] b = Net.get(base + rel, 8 * 1024 * 1024).data;
                if (b != null && b.length > 0) {
                    try {
                        if (!dir.exists()) dir.mkdirs();
                        FileOutputStream out = new FileOutputStream(f);
                        try { out.write(b); } finally { out.close(); }
                    } catch (IOException ignored) { }
                    break;
                }
            }
        }
        if (!f.exists()) return null;
        try { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
        catch (IOException e) { return null; }
    }

    /** 极简 HTTP GET。 */
    static class Net {
        static class Res { int code; byte[] data; boolean error; }

        static Res get(String url, int limit) {
            Res r = new Res();
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "LCQCommand");
                r.code = c.getResponseCode();
                if (r.code != 200) return r;
                InputStream in = c.getInputStream();
                try {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n, total = 0;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > limit) { r.error = true; return r; }
                        out.write(buf, 0, n);
                    }
                    r.data = out.toByteArray();
                } finally { in.close(); }
            } catch (Exception e) {
                r.error = true;
            } finally {
                if (c != null) c.disconnect();
            }
            return r;
        }
    }
}
