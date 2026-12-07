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
    // ID 别名：dict.txt 里的连写 ID -> CHelper 映射里的下划线 ID（如 horsearmoriron -> iron_horse_armor）
    private static final Map<String, String> ID_ALIAS = new HashMap<>();
    static {
        ID_ALIAS.put("horsearmoriron", "iron_horse_armor");
        ID_ALIAS.put("horsearmordiamond", "diamond_horse_armor");
        ID_ALIAS.put("horsearmorgold", "golden_horse_armor");
        ID_ALIAS.put("horsearmorleather", "leather_horse_armor");
        // double_slab -> slab（CHelper 只有 slab 没有 double_slab）
        ID_ALIAS.put("black_concrete_double_slab", "black_concrete_slab");
        ID_ALIAS.put("black_wool_double_slab", "black_wool_slab");
        ID_ALIAS.put("blue_concrete_double_slab", "blue_concrete_slab");
        ID_ALIAS.put("blue_wool_double_slab", "blue_wool_slab");
        ID_ALIAS.put("brown_concrete_double_slab", "brown_concrete_slab");
        ID_ALIAS.put("brown_wool_double_slab", "brown_wool_slab");
        ID_ALIAS.put("cyan_concrete_double_slab", "cyan_concrete_slab");
        ID_ALIAS.put("cyan_wool_double_slab", "cyan_wool_slab");
        ID_ALIAS.put("gray_concrete_double_slab", "gray_concrete_slab");
        ID_ALIAS.put("gray_wool_double_slab", "gray_wool_slab");
        ID_ALIAS.put("green_concrete_double_slab", "green_concrete_slab");
        ID_ALIAS.put("green_wool_double_slab", "green_wool_slab");
        ID_ALIAS.put("light_blue_concrete_double_slab", "light_blue_concrete_slab");
        ID_ALIAS.put("light_blue_wool_double_slab", "light_blue_wool_slab");
        ID_ALIAS.put("light_gray_concrete_double_slab", "light_gray_concrete_slab");
        ID_ALIAS.put("light_gray_wool_double_slab", "light_gray_wool_slab");
        ID_ALIAS.put("lime_concrete_double_slab", "lime_concrete_slab");
        ID_ALIAS.put("lime_wool_double_slab", "lime_wool_slab");
        ID_ALIAS.put("magenta_concrete_double_slab", "magenta_concrete_slab");
        ID_ALIAS.put("magenta_wool_double_slab", "magenta_wool_slab");
        ID_ALIAS.put("orange_concrete_double_slab", "orange_concrete_slab");
        ID_ALIAS.put("orange_wool_double_slab", "orange_wool_slab");
        ID_ALIAS.put("pink_concrete_double_slab", "pink_concrete_slab");
        ID_ALIAS.put("pink_wool_double_slab", "pink_wool_slab");
        ID_ALIAS.put("purple_concrete_double_slab", "purple_concrete_slab");
        ID_ALIAS.put("purple_wool_double_slab", "purple_wool_slab");
        ID_ALIAS.put("red_concrete_double_slab", "red_concrete_slab");
        ID_ALIAS.put("red_wool_double_slab", "red_wool_slab");
        ID_ALIAS.put("white_concrete_double_slab", "white_concrete_slab");
        ID_ALIAS.put("white_wool_double_slab", "white_wool_slab");
        ID_ALIAS.put("yellow_concrete_double_slab", "yellow_concrete_slab");
        ID_ALIAS.put("yellow_wool_double_slab", "yellow_wool_slab");
        ID_ALIAS.put("note_block", "noteblock");
    }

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

        // 应用 ID 别名：让连写 ID 也能命中 CHelper 映射（优先级最高）
        String aliasId = ID_ALIAS.get(id);

        // 1. 优先内置：直接匹配 <id>.png（均按 CHelper URL 下载的真实贴图）
        Bitmap local = loadAsset(app, id);
        if (local != null) { MEM.put(id, local); return local; }
        if (aliasId != null) {
            Bitmap localAlias = loadAsset(app, aliasId);
            if (localAlias != null) { MEM.put(id, localAlias); return localAlias; }
        }

        // 2. 只有 CHelper 映射里有 URL 才去联网下载（优先别名 ID，再原 ID）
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
            if (b != null && (b.getWidth() < 8 || b.getHeight() < 8)) return null; // 8px 以下视为坏图
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap load(Context app, String id) {
        // 应用 ID 别名（如 horsearmoriron -> iron_horse_armor），让 CHelper 映射命中
        String aliasId = ID_ALIAS.get(id);

        // 1. 先读内置图标（按 CHelper URL 下载的真实贴图）
        Bitmap asset = loadAsset(app, id);
        if (asset != null) return asset;
        if (aliasId != null) {
            Bitmap assetAlias = loadAsset(app, aliasId);
            if (assetAlias != null) return assetAlias;
        }

        // 2. CHelper URL 映射：优先下载（严格优先级最高，没有就不显示图标）
        String url = MEDIA_URL.get(id);
        if (url == null && aliasId != null) url = MEDIA_URL.get(aliasId);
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

        // CHelper 没有此 ID，不再联网搜 Wiki，直接不显示图标，绝不出错位
        MISSING.add(id);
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
        Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (bm != null && (bm.getWidth() < 8 || bm.getHeight() < 8)) return null; // 8px 以下视为坏图
        return bm;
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
