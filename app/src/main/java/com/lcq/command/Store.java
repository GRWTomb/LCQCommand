package com.lcq.command;

import android.content.*;
import java.io.File;
import java.util.*;
import org.json.*;

public class Store {
    public static SharedPreferences sp(Context c) { return c.getSharedPreferences("lcq", Context.MODE_PRIVATE); }

    public static List<Share.Group> load(Context c) {
        List<Share.Group> list = new ArrayList<>();
        String json = sp(c).getString("groups", null);
        if (json == null) { list.add(defaults()); return list; }
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Share.Group g = new Share.Group(o.getString("name"));
                g.pinned = o.optBoolean("pinned");
                g.intro = o.optString("intro", null);
                // 栏目标签列表（兼容旧 tag1/tag2）
                JSONArray gt = o.optJSONArray("tags");
                if (gt != null) {
                    for (int k = 0; k < gt.length(); k++) {
                        String t = gt.optString(k, null);
                        if (t != null && !t.isEmpty()) g.tags.add(t);
                    }
                } else {
                    String t1 = o.optString("tag1", null);
                    String t2 = o.optString("tag2", null);
                    if (t1 != null && !t1.isEmpty()) g.tags.add(t1);
                    if (t2 != null && !t2.isEmpty()) g.tags.add(t2);
                }
                JSONArray cs = o.getJSONArray("cmds");
                for (int k = 0; k < cs.length(); k++) {
                    Object item = cs.get(k);
                    String content;
                    List<String> etags = new ArrayList<>();
                    if (item instanceof JSONObject) {
                        JSONObject eo = (JSONObject) item;
                        content = eo.optString("content", "");
                        JSONArray et = eo.optJSONArray("tags");
                        if (et != null) {
                            for (int m = 0; m < et.length(); m++) {
                                String t = et.optString(m, null);
                                if (t != null && !t.isEmpty()) etags.add(t);
                            }
                        } else {
                            String t1 = eo.optString("tag1", null);
                            String t2 = eo.optString("tag2", null);
                            if (t1 != null && !t1.isEmpty()) etags.add(t1);
                            if (t2 != null && !t2.isEmpty()) etags.add(t2);
                        }
                    } else {
                        content = item.toString();
                    }
                    Share.Entry e = new Share.Entry(content);
                    e.tags.addAll(etags);
                    g.cmds.add(e);
                }
                list.add(g);
            }
        } catch (JSONException e) {
            sp(c).edit().putString("groups_backup", json).apply();
        }
        if (list.isEmpty()) list.add(defaults());
        return list;
    }

    public static void save(Context c, List<Share.Group> list) {
        try {
            JSONArray a = new JSONArray();
            for (Share.Group g : list) {
                JSONObject o = new JSONObject();
                o.put("name", g.name);
                o.put("pinned", g.pinned);
                o.put("intro", g.intro == null ? "" : g.intro);
                JSONArray gt = new JSONArray();
                for (String t : g.tags) gt.put(t);
                o.put("tags", gt);
                JSONArray cs = new JSONArray();
                for (Share.Entry e : g.cmds) {
                    JSONObject eo = new JSONObject();
                    eo.put("content", e.content == null ? "" : e.content);
                    JSONArray et = new JSONArray();
                    for (String t : e.tags) et.put(t);
                    eo.put("tags", et);
                    cs.put(eo);
                }
                o.put("cmds", cs);
                a.put(o);
            }
            sp(c).edit().putString("groups", a.toString()).apply();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private static Share.Group defaults() {
        Share.Group g = new Share.Group("指令区");
        g.cmds.add(new Share.Entry("/fill ~31~-2~31~-31~-2~-31 border_block"));
        g.cmds.add(new Share.Entry("/fill ~30~-2~30~-30~-2~-30 deny"));
        g.cmds.add(new Share.Entry("/fill ~31~-1~31~-31~-1~-31 red_concrete"));
        g.cmds.add(new Share.Entry("/fill ~30~-1~30~-30~-1~-30 white_concrete"));
        g.cmds.add(new Share.Entry("/tickingarea add ~30~~30~-30~~-30 指令区"));
        return g;
    }

    public static int bubbleSize(Context c) { return sp(c).getInt("bubble", 54); }
    public static int panelWidth(Context c) { return sp(c).getInt("width", 320); }
    public static int panelHeight(Context c) { return sp(c).getInt("height", 420); }
    public static int opacity(Context c) { return sp(c).getInt("opacity", 100); }
    public static File iconFile(Context c) { return new File(c.getFilesDir(), "custom_icon"); }
    public static File bgFile(Context c) { return new File(c.getFilesDir(), "custom_bg"); }
}
