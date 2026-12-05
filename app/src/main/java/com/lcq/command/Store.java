package com.lcq.command;

import android.content.*;
import java.io.File;
import java.util.*;
import org.json.*;

/** 本地数据：指令仓库与设置。 */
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
                JSONArray cs = o.getJSONArray("cmds");
                for (int k = 0; k < cs.length(); k++) g.cmds.add(cs.getString(k));
                list.add(g);
            }
        } catch (JSONException e) {
            // 数据损坏时保留一份原文，避免被覆盖后无法找回
            sp(c).edit().putString("groups_backup", json).apply();
        }
        return list;
    }

    public static void save(Context c, List<Share.Group> list) {
        try {
            JSONArray a = new JSONArray();
            for (Share.Group g : list) {
                JSONArray cs = new JSONArray();
                for (String s : g.cmds) cs.put(s);
                a.put(new JSONObject().put("name", g.name).put("pinned", g.pinned).put("cmds", cs));
            }
            sp(c).edit().putString("groups", a.toString()).apply();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private static Share.Group defaults() {
        Share.Group g = new Share.Group("指令区");
        g.cmds.add("/fill ~31~-2~31~-31~-2~-31 border_block");
        g.cmds.add("/fill ~30~-2~30~-30~-2~-30 deny");
        g.cmds.add("/fill ~31~-1~31~-31~-1~-31 red_concrete");
        g.cmds.add("/fill ~30~-1~30~-30~-1~-30 white_concrete");
        g.cmds.add("/tickingarea add ~30~~30~-30~~-30 指令区");
        return g;
    }

    public static int bubbleSize(Context c) { return sp(c).getInt("bubble", 54); }
    public static int panelWidth(Context c) { return sp(c).getInt("width", 320); }
    public static int panelHeight(Context c) { return sp(c).getInt("height", 420); }
    public static int opacity(Context c) { return sp(c).getInt("opacity", 100); }
    public static File iconFile(Context c) { return new File(c.getFilesDir(), "custom_icon"); }
    public static File bgFile(Context c) { return new File(c.getFilesDir(), "custom_bg"); }
}
