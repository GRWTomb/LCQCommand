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

/** 物品/方块图标：仿 CHelper 显示原理，CHelper 优先级最高。
 * 查找顺序：
 *   1. 内置资产 builtin_icons/<id>.png（均按 CHelper URL 下载的真实贴图）
 *   2. CHelper suggestion_media.json URL 映射（最高优先级的联网来源）
 *   3. Wiki 联网自动搜索（Invicon <Name>.png → 官方贴图），仅对 CHelper 没有的 ID 兜底
 * 没有贴图的物品不显示图标，绝不占位符、绝不出错位。 */
public class Icons {
    private static final LruCache<String, Bitmap> MEM = new LruCache<>(1500);
    private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> RETRY_AT = new ConcurrentHashMap<>();
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean mediaLoaded = false;
    private static volatile boolean warmed = false;

    // CHelper URL 映射：id -> wiki 图片地址（block/item/entity/effect），优先级最高
    private static final Map<String, String> MEDIA_URL = new HashMap<>();
    // 声音 URL 映射：soundId -> wiki 音频地址（严格优先）
    private static final Map<String, String> SOUND_URL = new HashMap<>();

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

        // 1. 优先内置：直接匹配 <id>.png（均按 CHelper URL 下载的真实贴图）
        Bitmap local = loadAsset(app, id);
        if (local != null) { MEM.put(id, local); return local; }

        // 2. 只有 CHelper 映射里有 URL 才去联网下载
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

    /** 返回声音文件 URL：严格来自 CHelper sound 映射，没有则返回 null。 */
    static String soundUrl(Context c, String soundId) {
        Context app = c.getApplicationContext();
        ensureMedia(app);
        return SOUND_URL.get(soundId); // 严格 CHelper URL，没有就不播放
    }

    /** 预先登记内置图标名并后台预热。 */
    static void warm(Context c) {
        if (mediaLoaded && ! warmed) return;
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
        // 1. 先读内置图标（按 CHelper URL 下载的真实贴图）
        Bitmap asset = loadAsset(app, id);
        if (asset != null) return asset;

        // 2. CHelper URL 映射：优先下载（严格优先级最高）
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

        // 3. CHelper 没有此 ID，自动联网搜索 Wiki（兜底，优先级低于 CHelper）
        Bitmap wiki = fetchWiki(app, id);
        if (wiki != null) return wiki;

        // 还是没有，放弃
        MISSING.add(id);
        return null;
    }

    /** 自动联网搜索 Wiki：尝试 Invicon / ItemSprite 多种命名，避免显示错误图标。 */
    private static Bitmap fetchWiki(Context app, String id) {
        List<String> names = new ArrayList<>();
        names.add(id);                                    // horsearmoriron
        names.add(toWikiName(id));                        // Iron Horse Armor
        names.add(id.replace('_', '-'));                  // iron-horse-armor
        names.add(id.replace("_", ""));                   // ironhorsearmor

        List<String> prefixes = new ArrayList<>();
        prefixes.add("Invicon ");
        prefixes.add("ItemSprite ");

        for (String prefix : prefixes) {
            for (String name : names) {
                String url = "https://minecraft.wiki/w/Special:FilePath/" + URLEncoder.encode(prefix + name + ".png");
                try {
                    byte[] data = fetch(url, 2 * 1024 * 1024);
                    if (data != null) {
                        Bitmap bm = decode(data);
                        if (bm != null) {
                            saveCache(app, id, data);
                            return bm;
                        }
                    }
                } catch (Throwable ignored) { }
            }
        }
        return null;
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
