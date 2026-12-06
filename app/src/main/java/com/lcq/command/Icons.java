package com.lcq.command;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 物品/方块图标：内置资源 → 内存缓存 → 磁盘缓存 → 联网下载。
 *  内置图标直接同步解码返回，列表首屏不掉帧、不闪烁。 */
public class Icons {
    private static final LruCache<String, Bitmap> MEM = new LruCache<>(1500);
    private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();      // 确认没有这个图标
    private static final Map<String, Long> RETRY_AT = new ConcurrentHashMap<>();   // 网络失败，稍后重试
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final Set<String> BUILTIN = ConcurrentHashMap.newKeySet();      // 已确认打包在 APK 内
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean warmed = false;

    /** 立即返回已有图标；内置图标同步解码。其余在后台加载，完成后主线程回调 onLoaded。 */
    static Bitmap get(Context c, final String id, final Runnable onLoaded) {
        if (APP == null) APP = c.getApplicationContext();   // 别名表兜底
        Bitmap b = MEM.get(id);
        if (b != null) return b;
        if (MISSING.contains(id)) return null;

        // 内置图标：同步读取，保证列表滚动时不闪、不延迟
        if (BUILTIN.contains(id)) {
            Bitmap local = loadAsset(c, id);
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

    /** 预先登记内置图标名并后台预热，避免首次进列表时逐个解码。 */
    static void warm(Context c) {
        if (warmed) return;
        warmed = true;
        final Context app = c.getApplicationContext();
        APP = app;              // 别名表在后台线程按需读，必须有这个引用
        POOL.execute(new Runnable() {
            public void run() {
                loadAlias();
                try {
                    String[] list = app.getAssets().list("builtin_icons");
                    if (list == null) return;
                    for (String f : list) {
                        if (!f.endsWith(".png")) continue;
                        String id = f.substring(0, f.length() - 4);
                        BUILTIN.add(id);
                        if (MEM.get(id) == null) {
                            Bitmap b = loadAsset(app, id);
                            if (b != null) MEM.put(id, b);
                        }
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final Map<String, String> ALIAS = new ConcurrentHashMap<>();
    private static volatile boolean aliasLoaded;

    /** 随包的图标别名表：id=真实贴图相对路径。Bedrock 的贴图名和物品 ID 常不一致。 */
    static String alias(String id) {
        loadAlias();
        return ALIAS.get(id);
    }

    private static synchronized void loadAlias() {
        if (aliasLoaded) return;
        aliasLoaded = true;
        // 由 Icons.warm() 在后台线程调用，这里不碰 UI
        Context app = APP;
        if (app == null) return;
        try {
            java.io.InputStream is = app.getAssets().open("online/icon_alias.txt");
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int i = line.indexOf('=');
                if (i > 0) ALIAS.put(line.substring(0, i), line.substring(i + 1));
            }
            br.close();
        } catch (Throwable ignored) { }
    }

    private static volatile android.content.Context APP;

    /** 只读 assets，不联网。 */
    private static Bitmap loadAsset(Context app, String id) {        try {
            java.io.InputStream is = app.getAssets().open("builtin_icons/" + id + ".png");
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
        // 1. 先读内置图标（随 APK 打包，安装后即可显示，无需联网下载）
        Bitmap asset = loadAsset(app, id);
        if (asset != null) { BUILTIN.add(id); return asset; }

        File dir = new File(app.getCacheDir(), "icons");
        File f = new File(dir, id + ".png");
        if (f.exists()) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (b != null) return b;
        }
        List<String> rel = new ArrayList<>();
        // 随包的别名表：Bedrock 的贴图名和物品 ID 经常对不上（beef → beef_raw）
        String alias = alias(id);
        if (alias != null) {
            if (alias.startsWith("builtin:")) {
                // 复用已有内置贴图（台阶用基体方块、双台阶用单台阶等）
                Bitmap shared = loadAsset(app, alias.substring(8));
                if (shared != null) { BUILTIN.add(id); return shared; }
            } else {
                rel.add(alias);
            }
        }
        String p = Online.ICON_PATH.get(id);
        if (p != null) {
            rel.add(p.endsWith(".png") ? p : p + ".png");
            // 兼容 textures 里只写了文件名不含目录的情况
            String only = p.substring(p.lastIndexOf('/') + 1);
            rel.add("textures/items/" + only + ".png");
            rel.add("textures/blocks/" + only + ".png");
        }
        rel.add("textures/items/" + id + ".png");
        rel.add("textures/blocks/" + id + ".png");
        rel.add("textures/items/" + id + "_side.png");
        rel.add("textures/blocks/" + id + "_side.png");
        rel.add("textures/items/" + id + "_top.png");
        rel.add("textures/blocks/" + id + "_top.png");
        rel.add("textures/item/" + id + ".png");
        rel.add("textures/block/" + id + ".png");
        rel.add("items/" + id + ".png");
        rel.add("blocks/" + id + ".png");

        boolean netError = false;
        byte[] data = null;
        // 所有候选路径 × 所有镜像并发请求，谁先拿到有效图片就用谁。
        // 这样最坏情况只等一次超时，而不是「路径数 × 镜像数」轮。
        Online.Net.Res res = Online.Net.raceAll(rel, 2 * 1024 * 1024);
        if (res.data != null) data = res.data;
        else if (res.error) netError = true;
        if (data == null) { // 最后备选：Minecraft Wiki 的物品图标（会跟随重定向）
            StringBuilder title = new StringBuilder("Invicon");
            for (String w : id.split("_")) {
                if (w.isEmpty()) continue;
                title.append('_').append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
            Online.Net.Res w = Online.Net.get("https://minecraft.wiki/w/Special:FilePath/" + title + ".png", 1024 * 1024);
            if (w.data != null) data = w.data; else if (w.error) netError = true;
        }
        if (data == null) {
            if (netError) RETRY_AT.put(id, System.currentTimeMillis() + 30000L);
            else MISSING.add(id);
            return null;
        }
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) { MISSING.add(id); return null; }
        try {
            if (!dir.exists()) dir.mkdirs();
            FileOutputStream out = new FileOutputStream(f);
            try { out.write(data); } finally { out.close(); }
        } catch (Exception ignored) { }
        return b;
    }
}
