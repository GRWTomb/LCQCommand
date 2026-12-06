package com.lcq.command;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 物品/方块图标：只使用背包界面里显示的真实物品贴图。
 * 没有贴图的物品不显示图标，绝不占位符、绝不出错位。 */
public class Icons {
    private static final LruCache<String, Bitmap> MEM = new LruCache<>(1500);
    private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> RETRY_AT = new ConcurrentHashMap<>();
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean warmed = false;

    /** 立即返回已有图标；内置图标同步解码。没有贴图时返回 null（不显示图标）。 */
    static Bitmap get(Context c, final String id, final Runnable onLoaded) {
        Bitmap b = MEM.get(id);
        if (b != null) return b;
        if (MISSING.contains(id)) return null;

        // 优先内置：直接匹配 <id>.png（已内置 Wiki 图标和官方贴图）
        Bitmap local = loadAsset(c, id);
        if (local != null) { MEM.put(id, local); return local; }

        Long retry = RETRY_AT.get(id);
        if (retry != null && System.currentTimeMillis() < retry) return null;
        if (!LOADING.add(id)) return null;
        final Context app = c.getApplicationContext();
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

        // 2. 磁盘缓存
        File dir = new File(app.getCacheDir(), "icons");
        File f = new File(dir, id + ".png");
        if (f.exists()) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (b != null) return b;
        }

        // 3. 联网下载：优先 Wiki Invicon，没有再走官方贴图
        List<String> rel = new ArrayList<>();

        // 3.1 优先 Wiki Invicon：Invicon <Name>.png（下划线转空格，首字母大写）
        String wikiName = toWikiName(id);
        rel.add("https://minecraft.wiki/w/Special:FilePath/" + URLEncoder.encode("Invicon " + wikiName + ".png"));

        // 3.2 官方贴图（不区分 blocks/items，不走映射表）
        rel.add("textures/items/" + id + ".png");
        rel.add("textures/blocks/" + id + ".png");
        rel.add("items/" + id + ".png");
        rel.add("blocks/" + id + ".png");

        boolean netError = false;
        byte[] data = null;
        Online.Net.Res res = Online.Net.raceAll(rel, 2 * 1024 * 1024);
        if (res.data != null) data = res.data;
        else if (res.error) netError = true;

        if (data == null) {
            if (netError) RETRY_AT.put(id, System.currentTimeMillis() + 30000L);
            else MISSING.add(id);
            return null;
        }

        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (bm == null) { MISSING.add(id); return null; }
        try {
            if (!dir.exists()) dir.mkdirs();
            FileOutputStream out = new FileOutputStream(f);
            try { out.write(data); } finally { out.close(); }
        } catch (Exception ignored) { }
        return bm;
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
