package com.lcq.command;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 物品/方块图标：直接使用背包界面显示的真实贴图（通过映射表确定文件名），
 * 绝不区分 blocks/items 优先级，都没有就不显示图标（绝不占位符、绝不出错位）。 */
public class Icons {
    private static final LruCache<String, Bitmap> MEM = new LruCache<>(1500);
    private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> RETRY_AT = new ConcurrentHashMap<>();
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> ID_TO_FILE = new HashMap<>(); // 物品ID -> 贴图文件名（不含 .png）
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean warmed = false;
    private static volatile boolean mappingLoaded = false;

    /** 立即返回已有图标；内置图标同步解码。没有贴图时返回 null（不显示图标）。 */
    static Bitmap get(Context c, final String id, final Runnable onLoaded) {
        Bitmap b = MEM.get(id);
        if (b != null) return b;
        if (MISSING.contains(id)) return null;

        loadMapping(c.getApplicationContext());

        // 优先内置：直接匹配 <id>.png，否则用映射表里的文件名
        String fileName = findBuiltinFile(c, id);
        if (fileName != null) {
            Bitmap local = loadAsset(c, fileName);
            if (local != null) { MEM.put(id, local); return local; }
        }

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

    /** 在内置贴图里查找匹配的文件名。 */
    private static String findBuiltinFile(Context c, String id) {
        // 1. 直接匹配 <id>.png
        if (assetExists(c, id)) return id;
        // 2. 映射表里的文件名（不管在 items 还是 blocks 目录）
        String mapped = ID_TO_FILE.get(id);
        if (mapped != null && !mapped.equals(id + ".png")) {
            String base = mapped.endsWith(".png") ? mapped.substring(0, mapped.length() - 4) : mapped;
            if (!base.equals(id) && assetExists(c, base)) return base;
        }
        return null;
    }

    private static boolean assetExists(Context app, String name) {
        try {
            InputStream is = app.getAssets().open("builtin_icons/" + name + ".png");
            is.close();
            return true;
        } catch (Exception e) { return false; }
    }

    /** 加载映射表：物品ID=贴图文件名（如 textures/blocks/acacia_log.png）。 */
    private static void loadMapping(Context app) {
        if (mappingLoaded) return;
        mappingLoaded = true;
        try {
            InputStream is = app.getAssets().open("online/icon_mapping.txt");
            BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int i = line.indexOf('=');
                if (i > 0) {
                    String v = line.substring(i + 1);
                    // 只保留文件名部分，去掉 .png
                    if (v.endsWith(".png")) v = v.substring(0, v.length() - 4);
                    String base = v.lastIndexOf('/') >= 0 ? v.substring(v.lastIndexOf('/') + 1) : v;
                    ID_TO_FILE.put(line.substring(0, i), base);
                }
            }
            br.close();
        } catch (Throwable ignored) { }
    }

    /** 预先登记内置图标名并后台预热。 */
    static void warm(Context c) {
        if (warmed) return;
        warmed = true;
        final Context app = c.getApplicationContext();
        POOL.execute(new Runnable() {
            public void run() {
                loadMapping(app);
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
        // 1. 先读内置图标（直接或映射）
        String fileName = findBuiltinFile(app, id);
        if (fileName != null) {
            Bitmap asset = loadAsset(app, fileName);
            if (asset != null) return asset;
        }

        // 2. 磁盘缓存
        File dir = new File(app.getCacheDir(), "icons");
        File f = new File(dir, id + ".png");
        if (f.exists()) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (b != null) return b;
        }

        // 3. 联网下载：直接使用映射表里的文件名，不区分 blocks/items
        List<String> rel = new ArrayList<>();
        String mapped = ID_TO_FILE.get(id);
        String base = (mapped != null) ? mapped : id;
        rel.add("textures/blocks/" + base + ".png");
        rel.add("blocks/" + base + ".png");
        rel.add("textures/items/" + base + ".png");
        rel.add("items/" + base + ".png");
        if (!base.equals(id)) {
            rel.add("textures/blocks/" + id + ".png");
            rel.add("blocks/" + id + ".png");
            rel.add("textures/items/" + id + ".png");
            rel.add("items/" + id + ".png");
        }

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
}
