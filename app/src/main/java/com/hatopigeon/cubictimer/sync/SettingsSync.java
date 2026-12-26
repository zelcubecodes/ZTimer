package com.hatopigeon.cubictimer.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;

import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.items.Theme;
import com.hatopigeon.cubictimer.utils.ThemeUtils;
import com.hatopigeon.cubictimer.utils.TTIntent;
import com.hatopigeon.cubictimer.wca.WcaLayout;
import com.hatopigeon.cubictimer.wca.WcaStore;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The settings that mean the same on the app and on the website (theme, text style, cube colours, a few timer and
 * statistics options). Each setting has its own time of change, the newest change wins on every device.
 */
final class SettingsSync {

    private SettingsSync() {
    }

    private static final String P_STATE = "settings_state";   // what both sides agreed on last time: {key: {v, t}}
    private static final String P_AT = "settings_at";

    // the six faces of the cube: key in the shared set, key in the app's preferences, the app's default colour
    private static final String[][] FACES = {
            {"U", "cubeTop", "FFFFFF"}, {"L", "cubeLeft", "FF8B24"}, {"F", "cubeFront", "02D040"},
            {"R", "cubeRight", "EC0000"}, {"B", "cubeBack", "304FFE"}, {"D", "cubeDown", "FDD835"}};

    // simple on/off settings: key in the shared set, key in the app's preferences (resource name), default
    private static final Object[][] SWITCHES = {
            {"inspection", "inspectionEnabled", false}, {"holdToStart", "holdEnabled", false},
            {"manualMode", "pk_enable_manual_entry", false}, {"thousandths", "enableThousandth", false},
            {"scrambleImage", "scrambleImageEnabled", true}, {"statsSession", "showSessionStatsEnabled", true},
            {"statsToday", "showTodaysStatsEnabled", true}, {"wcaAuto", "wca_auto_refresh", false},
            {"wcaAttempts", "wca_show_attempts", false}};

    static long lastAt(Context c) {
        return prefs(c).getLong(P_AT, 0);
    }

    private static SharedPreferences prefs(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c);
    }

    private static SharedPreferences own(Context c) {
        return c.getSharedPreferences("ztimer_sync_settings", Context.MODE_PRIVATE);
    }

    private static String themeName(String pref) {
        for (Theme t : ThemeUtils.getAllThemes()) if (t.getPrefName().equals(pref)) return t.getName();
        return "Pixie Falls";
    }

    private static String themePref(String name) {
        for (Theme t : ThemeUtils.getAllThemes()) if (t.getName().equals(name)) return t.getPrefName();
        return null;
    }

    private static String styleName(Context c, String pref) {
        for (Theme t : ThemeUtils.getAllTextStyles(c)) if (t.getPrefName().equals(pref)) return "default".equals(pref) ? "Default" : t.getName();
        return "Default";
    }

    private static String stylePref(Context c, String name) {
        if ("Default".equals(name)) return "default";
        for (Theme t : ThemeUtils.getAllTextStyles(c)) if (t.getName().equals(name)) return t.getPrefName();
        return null;
    }

    /** The settings as they are on this phone right now. */
    static JSONObject read(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        JSONObject o = new JSONObject();
        o.put("theme", themeName(p.getString(c.getString(R.string.pk_theme), "pixie_falls")));
        o.put("textStyle", styleName(c, p.getString(c.getString(R.string.pk_text_style), "default")));
        JSONObject cube = new JSONObject();
        for (String[] f : FACES) cube.put(f[0], p.getString(f[1], f[2]).replace("#", "").toUpperCase());
        o.put("cube", cube);
        for (Object[] s : SWITCHES) o.put((String) s[0], p.getBoolean(keyOf(c, (String) s[1]), (Boolean) s[2]));
        WcaStore wca = new WcaStore(c);
        JSONObject layout = new JSONObject();
        android.content.SharedPreferences lp = c.getSharedPreferences("wca_layout", Context.MODE_PRIVATE);
        if (lp.getInt("hidden_v", 0) >= 2) {
            // The competitor page was customized: send the order, what is switched off and the website's columns
            List<String> order = WcaLayout.normalizeOrder(java.util.Arrays.asList(lp.getString("order", "").split(",")));
            java.util.Set<String> hidden = WcaLayout.normalizeHidden(java.util.Arrays.asList(lp.getString("hidden", "").split(",")));
            JSONObject hide = new JSONObject(), colIn = new JSONObject(), col = new JSONObject();
            try {
                colIn = new JSONObject(lp.getString("col", "{}"));
            } catch (Exception ignored) {
            }
            for (String h : hidden) hide.put(h, 1);
            for (String id : WcaLayout.DEFAULT_ORDER) col.put(id, WcaLayout.normalizeColumn(id, colIn.optString(id, null)));
            layout.put("v", 3).put("order", new org.json.JSONArray(order)).put("hide", hide).put("col", col);
        }
        o.put("wcaLayout", layout);
        // every star is its own setting (sc:<competition id>, sp:<WCA ID>), so stars added on two devices both survive
        for (String[] comp : wca.getComps("fav_comps")) {
            if (("sc:" + comp[0]).length() <= 40) o.put("sc:" + comp[0], new JSONObject().put("s", 1).put("n", comp[1]));
        }
        for (String[] person : wca.getStarredPeople()) {
            if (("sp:" + person[0]).length() <= 40) o.put("sp:" + person[0], new JSONObject().put("s", 1).put("n", person[1]));
        }
        return o;
    }

    private static boolean isStarKey(String k) {
        return k.startsWith("sc:") || k.startsWith("sp:");
    }

    /** Equal by content: the server stores objects with their keys in its own order. */
    static boolean sameJson(Object a, Object b) {
        if (a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject x = (JSONObject) a, y = (JSONObject) b;
            if (x.length() != y.length()) return false;
            Iterator<String> it = x.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!y.has(k) || !sameJson(x.opt(k), y.opt(k))) return false;
            }
            return true;
        }
        return String.valueOf(a).equals(String.valueOf(b));
    }

    private static String keyOf(Context c, String k) {
        return k;   // the keys above are the real preference keys
    }

    /** Puts settings that came from another device on this phone. Returns true when the theme changed. */
    private static boolean write(Context c, JSONObject m) throws Exception {
        SharedPreferences.Editor e = prefs(c).edit();
        boolean theme = false;
        SharedPreferences p = prefs(c);
        if (m.has("theme")) {
            String pref = themePref(m.getString("theme"));
            if (pref != null && !pref.equals(p.getString(c.getString(R.string.pk_theme), "pixie_falls"))) {
                e.putString(c.getString(R.string.pk_theme), pref);
                theme = true;
            }
        }
        if (m.has("textStyle")) {
            String pref = stylePref(c, m.getString("textStyle"));
            if (pref != null && !pref.equals(p.getString(c.getString(R.string.pk_text_style), "default"))) {
                e.putString(c.getString(R.string.pk_text_style), pref);
                theme = true;
            }
        }
        if (m.has("cube")) {
            JSONObject cube = m.getJSONObject("cube");
            for (String[] f : FACES) if (cube.has(f[0])) e.putString(f[1], cube.getString(f[0]).replace("#", "").toUpperCase());
        }
        for (Object[] s : SWITCHES) if (m.has((String) s[0])) e.putBoolean(keyOf(c, (String) s[1]), m.getBoolean((String) s[0]));
        e.apply();
        WcaStore wca = new WcaStore(c);
        JSONObject lay = m.optJSONObject("wcaLayout");
        if (lay != null) {
            android.content.SharedPreferences lp = c.getSharedPreferences("wca_layout", Context.MODE_PRIVATE);
            if (lay.has("order") || lay.has("v")) {
                List<String> order = new ArrayList<>();
                org.json.JSONArray oa = lay.optJSONArray("order");
                if (oa != null) for (int i = 0; i < oa.length(); i++) order.add(oa.optString(i));
                List<String> hide = new ArrayList<>();
                JSONObject ho = lay.optJSONObject("hide");
                if (ho != null) {
                    Iterator<String> hk = ho.keys();
                    while (hk.hasNext()) {
                        String k = hk.next();
                        if (ho.optInt(k, 0) != 0 || ho.optBoolean(k, false)) hide.add(k);
                    }
                }
                JSONObject col = lay.optJSONObject("col");
                lp.edit().putString("order", android.text.TextUtils.join(",", WcaLayout.normalizeOrder(order)))
                        .putString("hidden", android.text.TextUtils.join(",", WcaLayout.normalizeHidden(hide)))
                        .putString("col", col == null ? "{}" : col.toString()).putInt("hidden_v", 2).apply();
            } else {
                lp.edit().clear().apply();   // "reset layout" on another device
            }
        }
        Iterator<String> keys = m.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            if (!isStarKey(k)) continue;
            JSONObject v = m.optJSONObject(k);
            boolean on = v != null && v.optInt("s", 0) == 1;
            String id = k.substring(3), name = v == null ? id : v.optString("n", id);
            if (k.charAt(1) == 'c') wca.setCompStar(id, name, on);
            else wca.setPersonStar(id, name, on);
        }
        return theme;
    }

    /**
     * Sends this phone's changes and takes the ones from other devices. A setting that was changed here since the last
     * time gets "now" as its time; for the others the time agreed on last time is sent again.
     */
    static boolean exchange(Context c, String code) throws Exception {
        JSONObject local = read(c);
        JSONObject state = new JSONObject(own(c).getString(P_STATE, "{}"));
        long now = System.currentTimeMillis();
        // a star that was synced before and is gone now was removed here: it is sent as "not starred"
        Iterator<String> sk = state.keys();
        while (sk.hasNext()) {
            String k = sk.next();
            JSONObject sv = state.optJSONObject(k) == null ? null : state.optJSONObject(k).optJSONObject("v");
            if (isStarKey(k) && !local.has(k) && sv != null && sv.optInt("s", 0) == 1) local.put(k, new JSONObject().put("s", 0));
        }
        JSONObject out = new JSONObject();
        Iterator<String> it = local.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject entry = new JSONObject();
            JSONObject s = state.optJSONObject(k);
            if (s == null) {
                entry.put("v", local.get(k)).put("t", 0);
            } else if (!sameJson(s.get("v"), local.get(k))) {
                entry.put("v", local.get(k)).put("t", now);
            } else {
                entry.put("v", s.get("v")).put("t", s.optLong("t", 0));
            }
            out.put(k, entry);
        }
        JSONObject body = new JSONObject();
        body.put("p_code", code);
        body.put("p_settings", out);
        JSONObject r = SyncManager.rpcPublic(c, body, "zt_settings");
        if (r.has("error")) throw new Exception("settings");
        JSONObject merged = r.optJSONObject("settings");
        if (merged == null) merged = new JSONObject();
        JSONObject apply = new JSONObject(), ns = new JSONObject();
        boolean any = false;
        List<String> all = new ArrayList<>();
        it = out.keys();
        while (it.hasNext()) all.add(it.next());
        Iterator<String> mk = merged.keys();
        while (mk.hasNext()) {
            String k = mk.next();
            if (isStarKey(k) && !out.has(k)) all.add(k);   // a star another device added
        }
        for (String k : all) {
            JSONObject e = merged.optJSONObject(k);
            if (e == null) {
                ns.put(k, out.get(k));
                continue;
            }
            ns.put(k, new JSONObject().put("v", e.get("v")).put("t", e.optLong("t", 0)));
            if (!out.has(k) || !sameJson(e.get("v"), out.getJSONObject(k).get("v"))) {
                apply.put(k, e.get("v"));
                any = true;
            }
        }
        boolean themeChanged = any && write(c, apply);
        own(c).edit().putString(P_STATE, ns.toString()).apply();
        prefs(c).edit().putLong(P_AT, r.optLong("at", 0)).apply();
        if (themeChanged) {
            new Handler(Looper.getMainLooper()).post(() -> TTIntent.broadcast(TTIntent.CATEGORY_UI_INTERACTIONS, TTIntent.ACTION_CHANGED_THEME));
        }
        return any;
    }
}
