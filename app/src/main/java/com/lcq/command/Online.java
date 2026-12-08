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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 联网数据：从 Mojang 官方 bedrock-samples 获取最新的物品/方块 ID、中文名和图标路径。
 *
 * 保证成功的三层设计：
 * 1) 多镜像：jsDelivr 的 gcore/fastly/testingcf 三个节点 + gh-proxy 反代 + 官方原始地址，
 *    逐个尝试，谁先返回有效的就用谁的；坏掉的源会被记住并冷却一段时间。
 * 2) 随包快照：assets/online/ 里打包了一份官方数据，一个镜像都连不上时直接读它，
 *    所以「新装的手机第一次打开就断网」也照样有完整的官方名称和图标路径。
 * 3) 失败自动重试：整轮失败后按 30s → 2min → 10min → 30min 递增重试，不会一次失败就永久放弃。
 *
 * 任何一步失败都不影响离线使用：内置词典始终可用。
 */
public class Online {
    /** 实测可用顺序：gcore/fastly/testingcf 在国内可直连，gh-proxy 反代兜底，官方源放最后。 */
    static final String[] BASES = {
        "https://gcore.jsdelivr.net/gh/Mojang/bedrock-samples@main/resource_pack/",
        "https://fastly.jsdelivr.net/gh/Mojang/bedrock-samples@main/resource_pack/",
        "https://testingcf.jsdelivr.net/gh/Mojang/bedrock-samples@main/resource_pack/",
        "https://gh-proxy.com/https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/",
        "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/"
    };
    /** 随包兜底：镜像全挂时读这里，保证首次断网也有完整数据。 */
    private static final String ASSET_DIR = "online";
    private static final long MAX_AGE_MS = 3L * 24 * 3600 * 1000;
    private static final long[] RETRY_MS = {30_000L, 120_000L, 600_000L, 1_800_000L};
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean started;
    private static volatile int attempt;

    /** 物品 ID → 图标路径（如 textures/items/door_acacia），来自 item_texture.json。 */
    static final Map<String, String> ICON_PATH = new ConcurrentHashMap<>();
    /** 某个镜像连续失败后暂时跳过它。 */
    private static final Map<String, Long> BAD_UNTIL = new ConcurrentHashMap<>();
    /** 成功过一次的镜像会被提到最前，减少后续延迟。 */
    private static volatile String preferred;

    /** 记录一次成功，往后优先用这个源。 */
    private static void markGood(String base) {
        BAD_UNTIL.remove(base);
        preferred = base;
    }

    /** 记录一次网络层失败，冷却 5 分钟。 */
    private static void markBad(String base) {
        BAD_UNTIL.put(base, System.currentTimeMillis() + 300_000L);
        if (base.equals(preferred)) preferred = null;
    }

    /** 按「首选 → 未冷却的源 → 已冷却的源」排好序，尽量少走弯路。 */
    private static String[] ordered() {
        long now = System.currentTimeMillis();
        LinkedHashSet<String> first = new LinkedHashSet<>();
        if (preferred != null) first.add(preferred);
        for (String b : BASES) {
            Long bad = BAD_UNTIL.get(b);
            if (bad == null || now >= bad) first.add(b);
        }
        for (String b : BASES) first.add(b); // 全部冷却时也要再试一遍
        return first.toArray(new String[0]);
    }

    static synchronized void start(Context ctx, final Cmd engine, final Runnable changed) {
        if (started) return;
        started = true;
        sync(ctx, engine, changed);
    }

    /** 跑一轮完整的同步；失败则按退避时间安排下一轮。 */
    private static void sync(final Context ctx, final Cmd engine, final Runnable changed) {
        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                boolean ok = false;
                try {
                    String lang = cached(app, "zh_CN.lang", "texts/zh_CN.lang");
                    String tex = cached(app, "item_texture.json", "textures/item_texture.json");
                    if (tex != null) parseTextures(tex);
                    if (lang != null) {
                        final Map<String, String> items = new HashMap<>();
                        final Map<String, String> blocks = new HashMap<>();
                        final Map<String, String> entities = new HashMap<>();
                        final Map<String, String> effects = new HashMap<>();
                        final Map<String, String> enchantments = new HashMap<>();
                        final Map<String, String> sounds = new HashMap<>();
                        final Map<String, String> particles = new HashMap<>();
                        final Map<String, String> animations = new HashMap<>();
                        parseLang(lang, items, blocks, entities, effects, enchantments, sounds, particles, animations);
                        ok = !items.isEmpty() || !blocks.isEmpty();
                        MAIN.post(new Runnable() {
                            public void run() {
                                engine.mergeDict("item", items);
                                engine.mergeDict("block", blocks);
                                engine.mergeDict("entity", entities);
                                engine.mergeDict("effect", effects);
                                engine.mergeDict("enchant", enchantments);
                                engine.mergeDict("sound", sounds);
                                engine.mergeDict("particle", particles);
                                engine.mergeDict("animation", animations);
                                if (changed != null) changed.run();
                            }
                        });
                    }
                } catch (Throwable ignored) { /* 任何异常都不影响离线使用 */ }
                if (!ok) scheduleRetry(app, engine, changed);
            }
        }, "LCQ-online").start();
    }

    /** 这一轮没拿到有效数据：按 30s / 2min / 10min / 30min 依次重试。 */
    private static void scheduleRetry(final Context app, final Cmd engine, final Runnable changed) {
        if (attempt >= RETRY_MS.length) return;
        long delay = RETRY_MS[attempt++];
        MAIN.postDelayed(new Runnable() {
            public void run() { sync(app, engine, changed); }
        }, delay);
    }

    /** zh_CN.lang：每行 key=中文名。物品用 item./tile.，效果用 potion.，附魔用 enchantment.。 */
    static void parseLang(String text,
                          Map<String, String> items,
                          Map<String, String> blocks,
                          Map<String, String> entities,
                          Map<String, String> effects,
                          Map<String, String> enchantments,
                          Map<String, String> sounds,
                          Map<String, String> particles,
                          Map<String, String> animations) {
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = line.substring(eq + 1);
            int tab = val.indexOf('\t');            // 行尾注释以 Tab 分隔
            if (tab >= 0) val = val.substring(0, tab);
            val = val.trim();
            if (val.isEmpty()) continue;

            // 效果、附魔不带 .name 后缀，单独判断
            if (key.startsWith("potion.")) {
                String id = lowerCamel(key.substring(7));
                if (id != null) effects.put(id, val);
                continue;
            }
            if (key.startsWith("enchantment.")) {
                String id = lowerCamel(key.substring(12));
                if (id != null) enchantments.put(id, val);
                continue;
            }
            if (!key.endsWith(".name")) continue;
            key = key.substring(0, key.length() - 5);
            int dot = key.indexOf('.');
            if (dot < 0) continue;
            String id = key.substring(dot + 1);
            if (id.startsWith("minecraft:")) id = id.substring(10);
            if (!id.matches("[a-z0-9_]+")) continue;  // 带变体后缀的条目跳过
            if (id.startsWith("horsearmor")) continue; // 马铠旧版 ID（无下划线），只保留 xxx_horse_armor
            if (key.startsWith("item.")) items.put(id, val);
            else if (key.startsWith("tile.")) { items.put(id, val); blocks.put(id, val); }
            else if (key.startsWith("entity.")) entities.put(id, val);
        }
    }

    /** conduitPower → conduit_power；含非字母数字的返回 null。 */
    private static String lowerCamel(String s) {
        if (s.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (Character.isUpperCase(ch)) {
                if (i > 0) sb.append('_');
                sb.append(Character.toLowerCase(ch));
            } else if (Character.isLowerCase(ch) || Character.isDigit(ch)) {
                sb.append(ch);
            } else {
                return null;
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** item_texture.json → ICON_PATH。文件是带 // 注释的 JSONC，先清洗再解析。 */
    static void parseTextures(String json) {
        try {
            JSONObject data = new JSONObject(stripJsonc(json)).optJSONObject("texture_data");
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
                if (path != null && !path.isEmpty()) {
                    if (path.startsWith("textures/")) path = path.substring(9);
                    ICON_PATH.put(k, path);
                }
            }
        } catch (Exception ignored) { }
    }

    /** 去掉 JSONC 里的两种注释，字符串内部不动。 */
    static String stripJsonc(String s) {
        StringBuilder out = new StringBuilder(s.length());
        boolean inStr = false, esc = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (inStr) {
                out.append(ch);
                if (esc) esc = false;
                else if (ch == '\\') esc = true;
                else if (ch == '"') inStr = false;
                continue;
            }
            if (ch == '"') { inStr = true; out.append(ch); continue; }
            if (ch == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                while (i < s.length() && s.charAt(i) != '\n') i++;
                out.append('\n');
                continue;
            }
            if (ch == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < s.length() && !(s.charAt(i) == '*' && s.charAt(i + 1) == '/')) i++;
                i++;
                continue;
            }
            out.append(ch);
        }
        return out.toString();
    }

    /**
     * 读取缓存；过期或不存在则依次尝试各镜像下载；全部失败退回随包快照。
     * 返回值一定非 null（除非快照文件也缺失）。
     */
    private static String cached(Context app, String name, String rel) {
        File dir = new File(app.getFilesDir(), "online");
        File f = new File(dir, name);
        boolean fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < MAX_AGE_MS;
        if (!fresh) {
            byte[] b = fetch(app, rel);
            if (b != null && b.length > 0) {
                try {
                    if (!dir.exists()) dir.mkdirs();
                    FileOutputStream out = new FileOutputStream(f);
                    try { out.write(b); } finally { out.close(); }
                } catch (IOException ignored) { }
            }
        }
        if (f.exists()) {
            try { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
            catch (IOException ignored) { }
        }
        return asset(app, name);
    }

    /** 依次试每个镜像，返回第一个非空且像样（体积 > 1KB）的响应。 */
    private static byte[] fetch(Context app, String rel) {
        for (String base : ordered()) {
            Net.Res res = Net.get(base + rel, 16 * 1024 * 1024);
            if (res.data != null && res.data.length > 1024) { markGood(base); return res.data; }
            if (res.error) markBad(base); // 连接层错误 → 冷却；404 说明这个源本身没有，不算坏
        }
        return null;
    }

    /** 随包快照：镜像全挂时的最后一道保险。 */
    private static String asset(Context app, String name) {
        InputStream is = null;
        try {
            is = app.getAssets().open(ASSET_DIR + "/" + name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable e) {
            return null;
        } finally {
            if (is != null) try { is.close(); } catch (Exception ignored) { }
        }
    }

    /** 极简 HTTP GET，跟随重定向（Minecraft Wiki 会 302 到另一个域名）。 */
    static class Net {
        static class Res { int code; byte[] data; boolean error; }

        /**
         * 所有候选路径 × 所有镜像一起并发，谁先拿到有效图片就用谁。
         * 图标路径的组合很多，串行试会非常慢；这里一次性铺开，最坏只等一轮超时。
         */
        static Res raceAll(java.util.List<String> paths, int limit) {
            final String[] bases = ordered();
            final int total = paths.size() * bases.length;
            if (total <= 0) return new Res();
            final java.util.concurrent.BlockingQueue<Res> q =
                    new java.util.concurrent.ArrayBlockingQueue<>(total);
            // 并发上限 24：足够快，又不会把手机网络和内存压垮
            final java.util.concurrent.Semaphore permits =
                    new java.util.concurrent.Semaphore(24);
            for (final String rel : paths) {
                for (final String base : bases) {
                    Thread t = new Thread(new Runnable() {
                        public void run() {
                            Res r;
                            try {
                                permits.acquire();
                                try { r = get(base + rel, limit); }
                                finally { permits.release(); }
                                if (r.data != null) markGood(base);
                                else if (r.error) markBad(base);
                            } catch (Throwable e) {
                                r = new Res();
                                r.error = true;
                            }
                            q.offer(r);
                        }
                    }, "icon");
                    t.setDaemon(true);
                    t.start();
                }
            }
            Res best = null;
            boolean anyError = false;
            long deadline = System.currentTimeMillis() + 8000;
            for (int i = 0; i < total; i++) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) break;
                Res r;
                try { r = q.poll(left, java.util.concurrent.TimeUnit.MILLISECONDS); }
                catch (InterruptedException e) { break; }
                if (r == null) break;
                if (r.data != null) { best = r; break; }
                if (r.error) anyError = true;
            }
            if (best != null) return best;
            Res r = new Res();
            r.error = anyError;
            return r;
        }

        static Res get(String url, int limit) { return get(url, limit, 4); }

        /**
         * 在全部镜像上并发请求同一个相对路径，返回最先拿到的有效响应。
         * 404 不算错误：说明这个源没有该文件，继续等别的镜像。
         * 全部失败时返回带 error 标记的空结果。
         */
        static Res race(final String rel, final int limit) {
            final String[] bases = ordered();
            // 每个镜像一个短线程，结果放进同一个队列；不借用调用方的线程池，避免自锁。
            final java.util.concurrent.BlockingQueue<Res> q =
                    new java.util.concurrent.ArrayBlockingQueue<>(bases.length);
            for (final String base : bases) {
                Thread t = new Thread(new Runnable() {
                    public void run() {
                        Res r;
                        try {
                            r = get(base + rel, limit);
                            if (r.data != null) markGood(base);
                            else if (r.error) markBad(base);
                        } catch (Throwable e) {
                            r = new Res();
                            r.error = true;
                        }
                        q.offer(r); // 队列容量等于线程数，一定放得下
                    }
                }, "icon-" + base.hashCode());
                t.setDaemon(true);
                t.start();
            }
            Res best = null;
            boolean anyError = false;
            for (int i = 0; i < bases.length; i++) {
                Res r;
                try { r = q.poll(6, java.util.concurrent.TimeUnit.SECONDS); }
                catch (InterruptedException e) { break; }
                if (r == null) break;                 // 剩下的都超时了
                if (r.data != null) { best = r; break; }
                if (r.error) anyError = true;
            }
            if (best != null) return best;
            Res r = new Res();
            r.error = anyError;
            return r;
        }

        private static Res get(String url, int limit, int hops) {
            Res r = new Res();
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setConnectTimeout(8000);
                c.setReadTimeout(20000);
                c.setRequestProperty("User-Agent", "LLSCommand/1.0 (+https://github.com)");
                c.setRequestProperty("Accept", "*/*");
                r.code = c.getResponseCode();
                // 部分节点对跨域重定向会单独回 30x，手动跟一次
                if (r.code >= 300 && r.code < 400 && hops > 0) {
                    String loc = c.getHeaderField("Location");
                    if (loc != null && !loc.isEmpty()) {
                        if (loc.startsWith("/")) {
                            URL base = new URL(url);
                            loc = base.getProtocol() + "://" + base.getHost() + loc;
                        }
                        return get(loc, limit, hops - 1);
                    }
                }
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
