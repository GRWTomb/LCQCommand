package com.lcq.command;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;
/** 物品/方块图标：模仿 CHelper 的显示原理。
 * 优先级：内置资产(<id>.png) → CHelper suggestion_media.json URL → 磁盘缓存 → Wiki 联网。
 * 没有贴图的物品不显示图标，绝不占位符、绝不出错位。 */
public class Icons {
    private static final LruCache<String, Bitmap> MEM = new LruCache<>(1500);
    private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> RETRY_AT = new ConcurrentHashMap<>();
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean warmed = false;

    // CHelper URL 映射：id -> wiki 图片地址（block/item/entity/effect）
    private static final Map<String, String> MEDIA_URL = new HashMap<>();
    // 声音 URL 映射：soundId -> wiki 音频地址
    private static final Map<String, String> SOUND_URL = new HashMap<>();
    private static boolean mediaLoaded = false;

    static void ensureMedia(Context app) {
        if (mediaLoaded) return;
        mediaLoaded = true;
        try {
            InputStream is = app.getAssets().open("online/chelper_media.json");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
            is.close();
            JSONObject root = new JSONObject(out.toString("UTF-8"));
            for (String cat : new String[]{"block","item","entity","effect"}) {
                if (!root.has(cat)) continue;
                JSONObject o = root.getJSONObject(cat);
                java.util.Iterator<String> it = o.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    MEDIA_URL.put(k, o.getString(k));
                }
            }
            if (root.has("sound")) {
                JSONObject o = root.getJSONObject("sound");
                java.util.Iterator<String> it = o.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    SOUND_URL.put(k, o.getString(k));
                }
            }
        } catch (Throwable ignored) { }
    }

    /** 立即返回已有图标；内置图标同步解码。没有贴图时返回 null（不显示图标）。 */
    static Bitmap get(Context c, final String id, final Runnable onLoaded) {
        Bitmap b = MEM.get(id);
        if (b != null) return b;
        if (MISSING.contains(id)) return null;

        Context app = c.getApplicationContext();
        ensureMedia(app);

        // 1. 优先内置：直接匹配 <id>.png
        Bitmap local = loadAsset(app, id);
        if (local != null) { MEM.put(id, local); return local; }

        // 2. CHelper URL 映射：联网下载（后台，不阻塞 UI）
        Long retry = RETRY_AT.get(id);
        if (retry != null && System.currentTimeMillis() < retry) return null;
        if (!LOADING.add(id)) return null;
        POOL.execute(new Runnable() {
            public void run() {
                Bitmap r = null;
                try { r = load(app, id); } catch (Throwable ignored) { }
                if (r != null) { MEM.put(id, r); RETRY_AT.remove(id); }
                LOADING.remove(id);
                if (r != null && onLoaded != null) MAIN.post(onLoaded);
            }
        });
        return null;
    }

    /** 返回声音文件：优先 CHelper 音频 URL，没有则返回 null。调用者负责下载/播放。 */
    static String soundUrl(Context c, String soundId) {
        Context app = c.getApplicationContext();
        ensureMedia(app);
        String u = SOUND_URL.get(soundId);
        if (u != null) return u;
        // 退回到直接构造 Wiki 地址
        return "https://zh.minecraft.wiki/images/" + URLEncoder.encode(soundId) + ".ogg";
    }

    /** 预先登记内置图标名并后台预热。 */
    static void warm(Context c) {
        if (warmed) return;
        warmed = true;
        final Context app = c.getApplicationContext();
        POOL.execute(new Runnable() {
            public void run() {
                try {
                    String[] list = app.getAssets().list("builtin_icons");
                    if (list == null) return;
                    for (String f : list) {
                        if (!f.endsWith(".png")) continue;
                        String id = f.substring(0, f.length() - 4);
                        if (MEM.get(id) == null) {
                            Bitmap b = loadAsset(app, id);
                            if (b != null) MEM.put(id, b);
                        }
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    /** 只读 assets，不联网。 */
    private static Bitmap loadAsset(Context app, String fileName) {
        try {
            InputStream is = app.getAssets().open("builtin_icons/" + fileName + ".png");
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeStream(is, null, o);
            try { is.close(); } catch (Exception ignored) {}
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap load(Context app, String id) {
        // 1. 先读内置图标（直接匹配）
        Bitmap asset = loadAsset(app, id);
        if (asset != null) return asset;

        // 2. CHelper URL 映射：优先下载
        String url = MEDIA_URL.get(id);
        if (url != null) {
            byte[] data = fetch(url, 2 * 1024 * 1024);
            if (data != null) {
                Bitmap bm = decode(data);
                if (bm != null) {
                    saveCache(app, id, data);
                    return bm;
                }
            }
        }

        // 3. 磁盘缓存
        File dir = new File(app.getCacheDir(), "icons");
        File f = new File(dir, id + ".png");
        if (f.exists()) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (b != null) return b;
        }

        // 4. 联网下载：优先 Wiki Invicon，没有再走官方贴图
        List<String> rel = new ArrayList<>();
        rel.add("https://minecraft.wiki/w/Special:FilePath/" + URLEncoder.encode("Invicon " + toWikiName(id) + ".png"));
        rel.add("textures/items/" + id + ".png");
        rel.add("textures/blocks/" + id + ".png");
        rel.add("items/" + id + ".png");
        rel.add("blocks/" + id + ".png");

        byte[] data = null;
        Online.Net.Res res = Online.Net.raceAll(rel, 2 * 1024 * 1024);
        if (res.data != null) data = res.data;

        if (data == null) {
            MISSING.add(id);
            return null;
        }
        Bitmap bm = decode(data);
        if (bm != null) saveCache(app, id, data);
        return bm;
    }

    private static byte[] fetch(String url, int limit) {
        try {
            Online.Net.Res res = Online.Net.get(url, limit);
            return res.data;
        } catch (Throwable ignored) { return null; }
    }

    private static Bitmap decode(byte[] data) {
        if (data == null || data.length == 0) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    private static void saveCache(Context app, String id, byte[] data) {
        try {
            File dir = new File(app.getCacheDir(), "icons");
            if (!dir.exists()) dir.mkdirs();
            FileOutputStream out = new FileOutputStream(new File(dir, id + ".png"));
            try { out.write(data); } finally { out.close(); }
        } catch (Exception ignored) { }
    }

    /** 将物品 ID 转换为 Wiki 文件名格式：acacia_log -> Acacia Log */
    private static String toWikiName(String id) {
        StringBuilder sb = new StringBuilder();
        String[] parts = id.split("_");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(' ');
            String p = parts[i];
            if (p.isEmpty()) continue;
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) sb.append(p.substring(1));
        }
        return sb.toString();
    }
}
