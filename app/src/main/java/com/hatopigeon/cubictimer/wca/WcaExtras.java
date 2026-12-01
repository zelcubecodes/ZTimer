package com.hatopigeon.cubictimer.wca;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The extra WCA screens and cards: Kinch score, sum of ranks, how somebody did at one competition, and comparing
 * two competitors. The fragment owns the screen; this class only builds views into the container it is given.
 */
public final class WcaExtras {
    /** What this class needs from the screen it is shown on. */
    public interface Host {
        /** Back to the competitor's profile. */
        void back();

        /** Opens the competition's own page. */
        void openComp(String cid, String name);

        /** The name of a competition when it is known, otherwise its ID. */
        String compName(String cid);

        /** False once the screen has gone away (so late answers are dropped). */
        boolean alive();
    }

    private interface WrDone {
        void done(Map<String, long[]> wr);
    }

    private interface StrDone {
        void done(String value);
    }

    private interface PersonDone {
        void done(JSONObject profile, JSONArray results);

        void failed(String message);
    }

    private static final String WCA = "https://www.worldcubeassociation.org/api/v0";
    private static final int GREEN = 0xFF2EA043;
    private static final String[] ALL_EVENTS = {"333", "222", "444", "555", "666", "777", "333bf", "333fm", "333oh",
            "clock", "minx", "pyram", "skewb", "sq1", "444bf", "555bf", "333mbf", "fto"};

    private static Map<String, long[]> wrCache = null;

    private final Context ctx;
    private final WcaUi ui;
    private final WcaStore store;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());

    public WcaExtras(Context ctx, WcaUi ui, WcaStore store, Host host) {
        this.ctx = ctx;
        this.ui = ui;
        this.store = store;
        this.host = host;
    }

    // ---------------------------------------------------------------- small helpers

    private TextView kicker(String s) {
        TextView t = ui.text(s, 11, true, 1f);
        t.setTextColor(0xFFE8590C);
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout rowOf() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    private LinearLayout.LayoutParams weightM(float w, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = weight(w);
        p.setMargins(ui.dp(l), ui.dp(t), ui.dp(r), ui.dp(b));
        return p;
    }

    private static String readAll(InputStream in) throws Exception {
        try (InputStream is = in) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static long best(JSONObject pr, String ev, String type) {
        if (pr == null) return 0;
        JSONObject e = pr.optJSONObject(ev);
        JSONObject t = e == null ? null : e.optJSONObject(type);
        long b = t == null ? 0 : t.optLong("best");
        return b > 0 ? b : 0;
    }

    private static int rankOf(JSONObject pr, String ev, String type, String key) {
        if (pr == null) return 0;
        JSONObject e = pr.optJSONObject(ev);
        JSONObject t = e == null ? null : e.optJSONObject(type);
        return t == null ? 0 : t.optInt(key, 0);
    }

    private static String rankText(JSONObject pr, String ev, String type) {
        int w = rankOf(pr, ev, type, "world_rank");
        int c = rankOf(pr, ev, type, "continent_rank");
        int n = rankOf(pr, ev, type, "country_rank");
        StringBuilder sb = new StringBuilder();
        if (w > 0) sb.append("WR ").append(w);
        if (c > 0) sb.append(sb.length() > 0 ? "  " : "").append("CR ").append(c);
        if (n > 0) sb.append(sb.length() > 0 ? "  " : "").append("NR ").append(n);
        return sb.toString();
    }

    private static String shortName(String n) {
        if (n == null) return "";
        int p = n.indexOf('(');
        String t = (p > 0 ? n.substring(0, p) : n).trim();
        int sp = t.indexOf(' ');
        return sp > 0 ? t.substring(0, sp) : t;
    }

    private static String recTag(String v) {
        if (v == null) return "";
        String t = v.trim();
        return t.isEmpty() || "null".equals(t) || t.length() > 3 ? "" : t;
    }

    private static String plural(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    private static String diff(long a, long b, String ev, boolean avg) {
        if (a <= 0 || b <= 0 || "333mbf".equals(ev)) return "";
        long d = Math.abs(a - b);
        if ("333fm".equals(ev) && !avg) return d + (d == 1 ? " move" : " moves");
        return String.format(Locale.US, "%.2fs", d / 100.0);
    }

    /** All the solves of a round in order; on a five-solve average the best and the worst are in brackets. */
    static String solves(JSONArray at, String ev) {
        if (at == null || at.length() == 0) return "";
        int n = at.length();
        long[] v = new long[n];
        boolean allSet = true;
        for (int i = 0; i < n; i++) {
            v[i] = at.optLong(i);
            if (v[i] == 0) allSet = false;
        }
        int bi = -1, wi = -1;
        if (n == 5 && allSet && !"333mbf".equals(ev)) {
            for (int i = 0; i < n; i++) if (v[i] > 0 && (bi < 0 || v[i] < v[bi])) bi = i;
            for (int i = n - 1; i >= 0; i--) {
                if (i == bi) continue;
                if (wi < 0) {
                    wi = i;
                    continue;
                }
                boolean iBad = v[i] < 0, wBad = v[wi] < 0;
                if (iBad && !wBad) wi = i;
                else if (iBad == wBad && !iBad && v[i] > v[wi]) wi = i;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (v[i] == 0) continue;
            String t = WcaFormat.formatResult(v[i], ev, false);
            if (t.isEmpty()) continue;
            if (sb.length() > 0) sb.append("  ");
            sb.append(i == bi || i == wi ? "(" + t + ")" : t);
        }
        return sb.toString();
    }

    private TextView backArrow() {
        TextView back = ui.text("\u2190", 26, true, 1f);
        back.setPadding(ui.dp(8), ui.dp(4), ui.dp(16), ui.dp(4));
        back.setOnClickListener(v -> host.back());
        return back;
    }

    /** Fills a text view with the competition's real name once it is known (for competitions newer than the app). */
    private void lookupName(final String cid, final TextView target, final String suffixDate) {
        WcaHttp.getCached(WCA + "/competitions/" + Uri.encode(cid), 24 * 3600 * 1000L, new WcaHttp.Callback() {
            @Override
            public void onSuccess(String text) {
                if (!host.alive()) return;
                try {
                    JSONObject o = new JSONObject(text);
                    String n = o.optString("name");
                    if (!n.isEmpty()) target.setText(n + (suffixDate != null ? "  \u00B7  " + o.optString("start_date") : ""));
                } catch (Exception ignored) {
                }
            }

            @Override
            public void onError(String message) {
            }
        });
    }

    // ---------------------------------------------------------------- world records and Kinch

    private void loadWr(final WrDone d) {
        if (wrCache != null) {
            d.done(wrCache);
            return;
        }
        final Map<String, long[]> m = new LinkedHashMap<>();
        try {
            JSONObject root = new JSONObject(readAll(ctx.getAssets().open("wr_history_v2.json")));
            JSONObject events = root.optJSONObject("events");
            JSONArray order = root.optJSONArray("order");
            for (int i = 0; order != null && i < order.length(); i++) {
                String id = order.optString(i);
                JSONObject e = events == null ? null : events.optJSONObject(id);
                if (e == null) continue;
                m.put(id, new long[]{currentRecord(e.optJSONArray("single")), currentRecord(e.optJSONArray("average"))});
            }
        } catch (Exception ignored) {
        }
        // The live list is newer than the bundled one. It is kept on the phone for a day, so this is quick.
        WcaHttp.getCached(WCA + "/records", 24 * 3600 * 1000L, new WcaHttp.Callback() {
            @Override
            public void onSuccess(String body) {
                try {
                    JSONObject w = new JSONObject(body).optJSONObject("world_records");
                    if (w != null) {
                        for (Map.Entry<String, long[]> e : m.entrySet()) {
                            JSONObject o = w.optJSONObject(e.getKey());
                            if (o == null) continue;
                            if (o.optLong("single") > 0) e.getValue()[0] = o.optLong("single");
                            if (o.optLong("average") > 0) e.getValue()[1] = o.optLong("average");
                        }
                    }
                } catch (Exception ignored) {
                }
                finish();
            }

            @Override
            public void onError(String message) {
                finish();
            }

            private void finish() {
                if (!m.isEmpty()) wrCache = m;
                d.done(m);
            }
        });
    }

    private static long currentRecord(JSONArray a) {
        long bestCurrent = 0, bestAny = 0;
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            long v = o.optLong("v");
            if (v <= 0) continue;
            if (bestAny == 0 || v < bestAny) bestAny = v;
            if (o.optBoolean("current") && (bestCurrent == 0 || v < bestCurrent)) bestCurrent = v;
        }
        return bestCurrent > 0 ? bestCurrent : bestAny;
    }

    private static long mbfPoints(long v) {
        long dd = v / 10000000L;
        return dd <= 0 ? 0 : 99 - dd;
    }

    /** One event: average against the world record average; blindfold events use the closer of single and average; multi-blind uses points. */
    private static double eventScore(String ev, JSONObject pr, Map<String, long[]> wr) {
        long[] w = wr.get(ev);
        if (w == null) return 0;
        long s = best(pr, ev, "single"), a = best(pr, ev, "average");
        if ("333mbf".equals(ev)) {
            long mine = s > 0 ? mbfPoints(s) : 0, top = w[0] > 0 ? mbfPoints(w[0]) : 0;
            return mine > 0 && top > 0 ? Math.min(100.0, mine * 100.0 / top) : 0;
        }
        double rs = s > 0 && w[0] > 0 ? (double) w[0] / s : 0;
        double ra = a > 0 && w[1] > 0 ? (double) w[1] / a : 0;
        if ("333bf".equals(ev) || "444bf".equals(ev) || "555bf".equals(ev)) return Math.min(100.0, Math.max(rs, ra) * 100.0);
        return Math.min(100.0, ra * 100.0);
    }

    /** The score of every event and the overall average. Result: rows of {eventId, score} and the total in the last slot. */
    private static double kinchTotal(JSONObject pr, Map<String, long[]> wr, List<Object[]> rows) {
        double tot = 0;
        for (String ev : wr.keySet()) {
            double sc = eventScore(ev, pr, wr);
            rows.add(new Object[]{ev, sc});
            tot += sc;
        }
        return rows.isEmpty() ? 0 : tot / rows.size();
    }

    /** Card: overall Kinch score and a bar for every event. */
    public void addKinchCard(final LinearLayout body, final JSONObject pr) {
        final LinearLayout card = ui.card(false);
        card.addView(kicker("KINCH SCORE"));
        final LinearLayout inner = column();
        card.addView(inner, ui.matchWrap(0, 4, 0, 0));
        inner.addView(ui.text("Working it out\u2026", 13, false, 0.8f));
        body.addView(card, ui.matchWrap(0, 4, 0, 4));
        loadWr(wr -> {
            if (!host.alive() || card.getParent() == null) return;
            inner.removeAllViews();
            final List<Object[]> rows = new ArrayList<>();
            double total = kinchTotal(pr, wr, rows);
            if (rows.isEmpty()) {
                inner.addView(ui.text("The world records could not be loaded.", 13, false, 0.8f));
                return;
            }
            int done = 0;
            for (Object[] r : rows) if ((Double) r[1] > 0) done++;
            inner.addView(ui.text(String.format(Locale.US, "%.2f", total), 34, true, 1f));
            inner.addView(ui.text("Average over " + rows.size() + " events (" + done + " with a result). 100 would be a world record in every event.",
                    12, false, 0.75f), ui.matchWrap(0, 2, 0, 8));
            final boolean[] sorted = {false};
            final LinearLayout pills = rowOf();
            final LinearLayout list = column();
            inner.addView(pills);
            inner.addView(list, ui.matchWrap(0, 8, 0, 0));
            final Runnable[] paint = new Runnable[1];
            paint[0] = () -> {
                pills.removeAllViews();
                list.removeAllViews();
                final String[] names = {"By event", "Best first"};
                for (int k = 0; k < 2; k++) {
                    final boolean sort = k == 1;
                    TextView p = ui.pill(names[k], sorted[0] == sort);
                    p.setOnClickListener(v -> {
                        sorted[0] = sort;
                        paint[0].run();
                    });
                    pills.addView(p, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
                }
                List<Object[]> shown = new ArrayList<>(rows);
                if (sorted[0]) {
                    Collections.sort(shown, new Comparator<Object[]>() {
                        @Override
                        public int compare(Object[] a, Object[] b) {
                            return Double.compare((Double) b[1], (Double) a[1]);
                        }
                    });
                }
                for (Object[] r : shown) {
                    String ev = (String) r[0];
                    double sc = (Double) r[1];
                    LinearLayout line = rowOf();
                    TextView ic = ui.text("", 14, false, 1f);
                    ui.setEventIcon(ic, ev, 22, ui.safe);
                    ic.setCompoundDrawablePadding(0);
                    line.addView(ic, ui.lp(ui.dp(30), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
                    LinearLayout track = new LinearLayout(ctx);
                    track.setBackground(ui.rounded(0x22888888, ui.dp(5)));
                    track.setWeightSum(100f);
                    View fill = new View(ctx);
                    fill.setBackground(ui.rounded(0xFF5A9A10, ui.dp(5)));
                    track.addView(fill, new LinearLayout.LayoutParams(0, ui.dp(10), (float) Math.max(0, sc)));
                    line.addView(track, weightM(1f, 0, 0, 8, 0));
                    TextView val = ui.text(sc > 0 ? String.format(Locale.US, "%.2f", sc) : "-", 13, true, 1f);
                    val.setGravity(Gravity.END);
                    line.addView(val, new LinearLayout.LayoutParams(ui.dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));
                    list.addView(line, ui.matchWrap(0, 3, 0, 3));
                }
            };
            paint[0].run();
        });
    }

    // ---------------------------------------------------------------- sum of ranks

    /** Card: all of a competitor's ranks added up. Events with no result count as last place + 1. */
    public void addSumRanksCard(final LinearLayout body, final JSONObject person, final JSONObject pr) {
        if (pr == null || pr.length() == 0) return;
        final String iso = person == null ? "" : person.optString("country_iso2");
        final int[] scope = {0};
        final int[] type = {0};
        final int[] token = {0};
        final LinearLayout card = ui.card(false);
        card.addView(kicker("SUM OF RANKS"));
        final LinearLayout scopeRow = rowOf();
        final LinearLayout typeRow = rowOf();
        final LinearLayout out = column();
        card.addView(scopeRow, ui.matchWrap(0, 8, 0, 0));
        card.addView(typeRow, ui.matchWrap(0, 8, 0, 0));
        card.addView(out, ui.matchWrap(0, 8, 0, 0));
        body.addView(card, ui.matchWrap(0, 4, 0, 4));
        final Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            final int my = ++token[0];
            scopeRow.removeAllViews();
            typeRow.removeAllViews();
            out.removeAllViews();
            final String[] sn = {"World", "Continent", "Country"};
            for (int k = 0; k < 3; k++) {
                final int kk = k;
                TextView p = ui.pill(sn[k], scope[0] == k);
                p.setOnClickListener(v -> {
                    scope[0] = kk;
                    draw[0].run();
                });
                scopeRow.addView(p, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
            }
            final String[] tn = {"Single", "Average"};
            for (int k = 0; k < 2; k++) {
                final int kk = k;
                TextView p = ui.pill(tn[k], type[0] == k);
                p.setOnClickListener(v -> {
                    type[0] = kk;
                    draw[0].run();
                });
                typeRow.addView(p, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
            }
            final String typeName = type[0] == 0 ? "single" : "average";
            final String key = scope[0] == 0 ? "world_rank" : scope[0] == 1 ? "continent_rank" : "country_rank";
            final List<String> miss = new ArrayList<>();
            long sum = 0;
            int have = 0, total = 0;
            for (String ev : ALL_EVENTS) {
                if (type[0] == 1 && "333mbf".equals(ev)) continue;
                total++;
                int r = rankOf(pr, ev, typeName, key);
                if (r > 0) {
                    sum += r;
                    have++;
                } else {
                    miss.add(ev);
                }
            }
            if (have == 0) {
                out.addView(ui.text("No " + typeName + " ranks in this region yet.", 13, false, 0.8f));
                return;
            }
            final TextView big = ui.text(String.format(Locale.US, "%,d", sum), 34, true, 1f);
            final TextView sub = ui.text(have + " of " + total + " events ranked"
                    + (miss.isEmpty() ? "" : " (the " + miss.size() + " without a result are not counted yet)"), 12, false, 0.75f);
            out.addView(big);
            out.addView(sub, ui.matchWrap(0, 2, 0, 0));
            if (miss.isEmpty()) return;
            final long base = sum;
            final int haveCount = have;
            final StrDone fill = region -> {
                if (region == null || region.isEmpty()) return;
                final long[] add = {0};
                final int[] ok = {0};
                final int[] left = {miss.size()};
                for (String ev : miss) {
                    WcaStats.fetchTotal(region, typeName, ev, n -> {
                        if (my != token[0] || !host.alive()) return;
                        if (n > 0) {
                            add[0] += n + 1;
                            ok[0]++;
                        }
                        if (--left[0] > 0 || ok[0] == 0) return;
                        big.setText(String.format(Locale.US, "%,d", base + add[0]));
                        sub.setText(haveCount + " ranked events plus " + ok[0]
                                + (ok[0] == miss.size() ? " missing ones" : " of " + miss.size() + " missing ones")
                                + " counted as last place + 1");
                    });
                }
            };
            if (scope[0] == 0) fill.done("world");
            else if (scope[0] == 2) fill.done(iso.length() == 2 ? iso.toUpperCase(Locale.US) : "");
            else WcaStats.continentOf(iso, slug -> fill.done(slug));
        };
        draw[0].run();
    }

    // ---------------------------------------------------------------- how someone did at one competition

    private LinearLayout tile(String value, String label) {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(10));
        box.setBackground(ui.rounded(androidx.core.graphics.ColorUtils.blendARGB(ui.itemBg, ui.safe, 0.08f), ui.dp(10)));
        TextView v = ui.text(value, 20, true, 1f);
        v.setTextColor(ui.safe);
        box.addView(v);
        TextView l = ui.text(label, 11, false, 0.75f);
        l.setTextColor(ui.safe);
        l.setAlpha(0.75f);
        box.addView(l);
        return box;
    }

    private View valueCell(String label, String value, String tag, boolean pr) {
        LinearLayout c = column();
        c.setGravity(Gravity.END);
        TextView l = ui.text(label, 10, false, 0.6f);
        l.setGravity(Gravity.END);
        c.addView(l);
        LinearLayout line = rowOf();
        line.setGravity(Gravity.END);
        line.addView(ui.text(value.isEmpty() ? "-" : value, 15, true, 1f));
        if (!tag.isEmpty() || pr) {
            TextView t = ui.text(tag.isEmpty() ? "PR" : tag, 9, true, 1f);
            t.setTextColor(tag.isEmpty() ? GREEN : 0xFFD32F2F);
            line.addView(t, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 2, 0, 0, 0));
        }
        c.addView(line);
        return c;
    }

    /** Shows one person's results at one competition into {@code body} (which the caller has emptied). */
    public void showSummary(final LinearLayout body, final String personName, final JSONArray all,
                            final Map<String, String[]> compInfo, final String cid) {
        final String cname = host.compName(cid);
        LinearLayout header = rowOf();
        header.addView(backArrow());
        final TextView title = ui.text(cname, 18, true, 1f);
        header.addView(title, weight(1f));
        body.addView(header, ui.matchWrap(0, 0, 0, 6));
        if (cname.equals(cid)) lookupName(cid, title, null);
        WcaNames.lookupCompCountry(cid, (c, iso) -> {
            if (!host.alive() || iso == null || iso.isEmpty()) return;
            String f = WcaFlags.emoji(iso);
            if (!f.isEmpty()) title.setText(f + " " + title.getText());
        });
        LinearLayout acts = rowOf();
        TextView open = ui.pill("Open competition", false);
        open.setOnClickListener(v -> host.openComp(cid, title.getText().toString()));
        acts.addView(open);
        body.addView(acts, ui.matchWrap(0, 0, 0, 6));
        body.addView(ui.text(personName, 13, false, 0.8f), ui.matchWrap(4, 0, 0, 6));

        final List<JSONObject> rows = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o != null && cid.equals(o.optString("competition_id"))) rows.add(o);
        }
        if (rows.isEmpty()) {
            body.addView(ui.text("No results found for this competition.", 14, false, 0.8f));
            return;
        }
        List<WcaStats.Comp> comps = WcaStats.walk(all, compInfo);
        int idx = -1;
        for (int i = 0; i < comps.size(); i++) if (cid.equals(comps.get(i).id)) idx = i;
        WcaStats.Comp cur = idx >= 0 ? comps.get(idx) : null;
        Map<String, Long> prevS = new HashMap<>();
        Map<String, Long> prevA = new HashMap<>();
        for (int i = 0; i < idx; i++) {
            for (WcaStats.EvRow r : comps.get(i).ev) {
                if (r.cs > 0 && (!prevS.containsKey(r.ev) || r.cs < prevS.get(r.ev))) prevS.put(r.ev, r.cs);
                if (r.ca > 0 && (!prevA.containsKey(r.ev) || r.ca < prevA.get(r.ev))) prevA.put(r.ev, r.ca);
            }
        }
        java.util.Set<String> evSeen = new java.util.LinkedHashSet<>();
        int gold = 0, silver = 0, bronze = 0, recs = 0, solved = 0;
        for (JSONObject x : rows) {
            evSeen.add(x.optString("event_id"));
            if (!recTag(x.optString("regional_single_record")).isEmpty()) recs++;
            if (!recTag(x.optString("regional_average_record")).isEmpty()) recs++;
            JSONArray at = x.optJSONArray("attempts");
            for (int k = 0; at != null && k < at.length(); k++) if (at.optLong(k) != 0) solved++;
            String rt = x.optString("round_type_id");
            if (("f".equals(rt) || "c".equals(rt)) && x.optLong("best") > 0) {
                int pos = x.optInt("pos");
                if (pos == 1) gold++;
                else if (pos == 2) silver++;
                else if (pos == 3) bronze++;
            }
        }
        LinearLayout card = ui.card(false);
        card.addView(kicker("SUMMARY"));
        String[][] t1 = {{String.valueOf(evSeen.size()), "Events"}, {String.valueOf(rows.size()), "Rounds"}, {String.valueOf(solved), "Solves"}};
        String[][] t2 = {{String.valueOf(cur == null ? 0 : cur.pbs), "New PBs"}, {String.valueOf(gold + silver + bronze), "Podiums"}, {String.valueOf(recs), "Records"}};
        for (String[][] set : new String[][][]{t1, t2}) {
            LinearLayout r = rowOf();
            for (int k = 0; k < 3; k++) r.addView(tile(set[k][0], set[k][1]), weightM(1f, k == 0 ? 0 : 3, 0, k == 2 ? 0 : 3, 0));
            card.addView(r, ui.matchWrap(0, 8, 0, 0));
        }
        if (gold + silver + bronze > 0) {
            card.addView(ui.text(gold + " gold, " + silver + " silver, " + bronze + " bronze", 12, false, 0.8f), ui.matchWrap(0, 8, 0, 0));
        }
        body.addView(card, ui.matchWrap(0, 4, 0, 4));

        List<String> evs = new ArrayList<>(evSeen);
        Collections.sort(evs, (a, b) -> WcaFormat.eventOrder(a) - WcaFormat.eventOrder(b));
        for (String ev : evs) {
            List<JSONObject> er = new ArrayList<>();
            for (JSONObject x : rows) if (ev.equals(x.optString("event_id"))) er.add(x);
            Collections.sort(er, (a, b) -> WcaFormat.roundRank(a.optString("round_type_id")) - WcaFormat.roundRank(b.optString("round_type_id")));
            WcaStats.EvRow row = null;
            if (cur != null) for (WcaStats.EvRow r : cur.ev) if (ev.equals(r.ev)) row = r;
            LinearLayout ec = ui.card(false);
            TextView head = ui.text(" " + WcaFormat.eventName(ev), 16, true, 1f);
            ui.setEventIcon(head, ev, 22, ui.safe);
            head.setText(" " + WcaFormat.eventName(ev));
            ec.addView(head);
            for (JSONObject x : er) {
                LinearLayout line = rowOf();
                LinearLayout left = column();
                left.addView(ui.text(WcaFormat.roundName(x.optString("round_type_id")), 13, true, 1f));
                int pos = x.optInt("pos");
                if (pos > 0) left.addView(ui.text("#" + pos, 12, false, 0.75f));
                line.addView(left, weight(1f));
                long b = x.optLong("best"), a = x.optLong("average");
                boolean prS = row != null && row.ns && b > 0 && b == row.cs;
                boolean prA = row != null && row.na && a > 0 && a == row.ca;
                line.addView(valueCell("Single", b != 0 ? WcaFormat.formatResult(b, ev, false) : "", recTag(x.optString("regional_single_record")), prS),
                        ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 14, 0));
                line.addView(valueCell("Average", a != 0 ? WcaFormat.formatResult(a, ev, true) : "", recTag(x.optString("regional_average_record")), prA));
                ec.addView(line, ui.matchWrap(0, 8, 0, 0));
                String sv = solves(x.optJSONArray("attempts"), ev);
                if (!sv.isEmpty()) ec.addView(ui.text(sv, 12, false, 0.8f), ui.matchWrap(0, 2, 0, 0));
            }
            if (row != null && row.ns) {
                Long p = prevS.get(ev);
                ec.addView(chip("New single PB " + WcaFormat.formatResult(row.cs, ev, false)
                        + (p != null ? "  (" + diff(p, row.cs, ev, false) + " faster than " + WcaFormat.formatResult(p, ev, false) + ")" : "  (first one)")));
            }
            if (row != null && row.na) {
                Long p = prevA.get(ev);
                ec.addView(chip("New average PB " + WcaFormat.formatResult(row.ca, ev, true)
                        + (p != null ? "  (" + diff(p, row.ca, ev, true) + " faster than " + WcaFormat.formatResult(p, ev, true) + ")" : "  (first one)")));
            }
            body.addView(ec, ui.matchWrap(0, 4, 0, 4));
        }
    }

    private View chip(String text) {
        TextView t = ui.text(text, 12, true, 1f);
        t.setTextColor(GREEN);
        t.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        t.setBackground(ui.rounded(0x222EA043, ui.dp(8)));
        LinearLayout.LayoutParams p = ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0);
        t.setLayoutParams(p);
        return t;
    }

    // ---------------------------------------------------------------- compare with a friend

    private void fetchPerson(final String id, final PersonDone cb) {
        final String[] res = new String[2];
        final int[] left = {2};
        final boolean[] bad = {false};
        for (int k = 0; k < 2; k++) {
            final int slot = k;
            String url = WCA + "/persons/" + Uri.encode(id) + (k == 1 ? "/results" : "");
            WcaHttp.getCached(url, 5 * 60 * 1000L, new WcaHttp.Callback() {
                @Override
                public void onSuccess(String text) {
                    res[slot] = text;
                    one();
                }

                @Override
                public void onError(String message) {
                    if (!bad[0]) {
                        bad[0] = true;
                        cb.failed(message);
                    }
                }

                private void one() {
                    if (--left[0] > 0 || bad[0]) return;
                    try {
                        cb.done(new JSONObject(res[0]), new JSONArray(res[1]));
                    } catch (Exception e) {
                        cb.failed("Bad answer");
                    }
                }
            });
        }
    }

    /** Pick somebody to compare with: type a name or a WCA ID, or choose a starred competitor. */
    public void showPicker(final LinearLayout body, final String aId) {
        body.removeAllViews();
        LinearLayout header = rowOf();
        header.addView(backArrow());
        header.addView(ui.text("Compare with a friend", 18, true, 1f), weight(1f));
        body.addView(header, ui.matchWrap(0, 0, 0, 8));
        final EditText input = new EditText(ctx);
        input.setHint("Friend's WCA ID or name");
        input.setSingleLine(true);
        input.setTextColor(ui.itemText);
        input.setHintTextColor((ui.itemText & 0x00FFFFFF) | 0x80000000);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        input.setBackground(ui.rounded(ui.itemBg, ui.dp(20)));
        body.addView(input, ui.matchWrap(0, 0, 0, 8));
        final LinearLayout list = column();
        body.addView(list, ui.matchWrap(0, 0, 0, 0));
        final int[] token = {0};
        final Runnable showSaved = () -> {
            list.removeAllViews();
            int shown = 0;
            for (String[] p : store.getPinned()) {
                if (p[0].equalsIgnoreCase(aId)) continue;
                if (shown++ == 0) list.addView(ui.label("Starred", 16, true), ui.matchWrap(0, 4, 0, 4));
                list.addView(personRow(p[0], p.length > 1 ? p[1] : p[0], "", () -> showCompare(body, aId, p[0])), ui.matchWrap(0, 3, 0, 3));
            }
            if (shown == 0) list.addView(ui.text("Type your friend's name or WCA ID. Competitors you star are listed here.", 13, false, 0.8f));
        };
        final Runnable search = () -> {
            final String q = input.getText().toString().trim();
            final int my = ++token[0];
            if (q.length() < 2) {
                showSaved.run();
                return;
            }
            if (q.matches("(?i)\\d{4}[a-z]{4}\\d{2}")) {
                showCompare(body, aId, q.toUpperCase(Locale.US));
                return;
            }
            list.removeAllViews();
            list.addView(ui.text("Searching\u2026", 13, false, 0.8f));
            WcaHttp.get(WCA + "/search/users?persons_table=true&q=" + Uri.encode(q), new WcaHttp.Callback() {
                @Override
                public void onSuccess(String text) {
                    if (!host.alive() || my != token[0]) return;
                    list.removeAllViews();
                    int n = 0;
                    try {
                        JSONArray a = new JSONObject(text).optJSONArray("result");
                        for (int i = 0; a != null && i < a.length() && n < 25; i++) {
                            JSONObject o = a.optJSONObject(i);
                            if (o == null) continue;
                            final String id = o.optString("wca_id");
                            if (id.isEmpty() || id.equalsIgnoreCase(aId)) continue;
                            n++;
                            list.addView(personRow(id, o.optString("name"), o.optString("country_iso2"), () -> showCompare(body, aId, id)), ui.matchWrap(0, 3, 0, 3));
                        }
                    } catch (Exception ignored) {
                    }
                    if (n == 0) list.addView(ui.text("No competitors found.", 13, false, 0.8f));
                }

                @Override
                public void onError(String message) {
                    if (!host.alive() || my != token[0]) return;
                    list.removeAllViews();
                    list.addView(ui.text(WcaHttp.describe(ctx, message) + ".", 13, false, 0.8f));
                }
            });
        };
        input.setOnEditorActionListener((v, action, ev) -> {
            search.run();
            return true;
        });
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                main.removeCallbacksAndMessages(null);
                main.postDelayed(() -> {
                    if (host.alive()) search.run();
                }, 450);
            }
        });
        showSaved.run();
    }

    private View personRow(String id, String name, String iso, Runnable click) {
        LinearLayout card = ui.card(false);
        String f = WcaFlags.emoji(iso);
        card.addView(ui.text((f.isEmpty() ? "" : f + " ") + name, 15, true, 1f));
        card.addView(ui.text(id, 12, false, 0.7f));
        card.setOnClickListener(v -> click.run());
        ui.pressable(card);
        return card;
    }

    /** Two competitors side by side. */
    public void showCompare(final LinearLayout body, final String aId, final String bId) {
        body.removeAllViews();
        LinearLayout header = rowOf();
        header.addView(backArrow());
        header.addView(ui.text("Compare", 18, true, 1f), weight(1f));
        body.addView(header, ui.matchWrap(0, 0, 0, 6));
        final LinearLayout box = column();
        body.addView(box, ui.matchWrap(0, 0, 0, 0));
        box.addView(ui.loadingBlock(WcaUi.SK_PROFILE), ui.matchWrap(0, 0, 0, 0));
        final Object[] A = new Object[2];
        final Object[] B = new Object[2];
        final Map<String, long[]>[] wrBox = new Map[1];
        final int[] left = {3};
        final boolean[] bad = {false};
        final Runnable arrived = () -> {
            if (--left[0] > 0 || bad[0] || !host.alive()) return;
            box.removeAllViews();
            Map<String, long[]> wr = wrBox[0] == null ? new LinkedHashMap<String, long[]>() : wrBox[0];
            drawCompare(body, box, aId, bId, (JSONObject) A[0], (JSONArray) A[1], (JSONObject) B[0], (JSONArray) B[1], wr);
        };
        fetchPerson(aId, new PersonDone() {
            @Override
            public void done(JSONObject p, JSONArray r) {
                A[0] = p;
                A[1] = r;
                arrived.run();
            }

            @Override
            public void failed(String m) {
                fail(box, bad, m, () -> showCompare(body, aId, bId));
            }
        });
        fetchPerson(bId, new PersonDone() {
            @Override
            public void done(JSONObject p, JSONArray r) {
                B[0] = p;
                B[1] = r;
                arrived.run();
            }

            @Override
            public void failed(String m) {
                fail(box, bad, m, () -> showCompare(body, aId, bId));
            }
        });
        loadWr(wr -> {
            wrBox[0] = wr;
            arrived.run();
        });
    }

    private void fail(LinearLayout box, boolean[] bad, String m, Runnable retry) {
        if (bad[0] || !host.alive()) return;
        bad[0] = true;
        box.removeAllViews();
        box.addView(ui.text(WcaHttp.describe(ctx, m) + ".", 14, false, 0.9f));
        TextView again = ui.pill("Try again", false);
        again.setOnClickListener(v -> retry.run());
        box.addView(again, ui.matchWrap(0, 8, 0, 0));
    }

    private View duel(String label, String a, String b, int winner) {
        LinearLayout box = column();
        box.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        box.setBackground(ui.rounded(androidx.core.graphics.ColorUtils.blendARGB(ui.itemBg, ui.safe, 0.08f), ui.dp(10)));
        box.addView(ui.text(label, 11, true, 0.7f));
        LinearLayout line = rowOf();
        TextView x = ui.text(a, 20, true, 1f);
        TextView y = ui.text(b, 20, true, 1f);
        if (winner == 1) x.setTextColor(GREEN);
        if (winner == 2) y.setTextColor(GREEN);
        line.addView(x);
        line.addView(ui.text("  :  ", 16, false, 0.5f));
        line.addView(y);
        box.addView(line);
        return box;
    }

    private View compareCell(JSONObject pr, String ev, String type, boolean avg, boolean win, String diffText) {
        LinearLayout c = column();
        long b = best(pr, ev, type);
        TextView v = ui.text(b > 0 ? WcaFormat.formatResult(b, ev, avg) : "-", 15, true, 1f);
        if (win) v.setTextColor(GREEN);
        c.addView(v);
        if (b > 0) {
            String r = rankText(pr, ev, type);
            if (!r.isEmpty()) c.addView(ui.text(r, 10, false, 0.65f));
            if (win && !diffText.isEmpty()) {
                TextView d = ui.text(diffText + " faster", 11, true, 1f);
                d.setTextColor(GREEN);
                c.addView(d);
            }
        }
        return c;
    }

    private void drawCompare(final LinearLayout body, LinearLayout box, final String aId, final String bId,
                             JSONObject profA, final JSONArray resA, JSONObject profB, final JSONArray resB,
                             Map<String, long[]> wr) {
        JSONObject pa = profA.optJSONObject("person"), pb = profB.optJSONObject("person");
        JSONObject ra = profA.optJSONObject("personal_records"), rb = profB.optJSONObject("personal_records");
        String fullA = pa == null ? aId : pa.optString("name", aId), fullB = pb == null ? bId : pb.optString("name", bId);
        String na = shortName(fullA), nb = shortName(fullB);
        if (na.equals(nb)) {
            na = fullA;
            nb = fullB;
        }
        // The two people
        LinearLayout vs = ui.card(false);
        LinearLayout vr = rowOf();
        String[] ids = {aId, bId};
        String[] names = {fullA, fullB};
        JSONObject[] ps = {pa, pb};
        for (int k = 0; k < 2; k++) {
            LinearLayout who = column();
            who.setGravity(Gravity.CENTER_HORIZONTAL);
            String f = ps[k] == null ? "" : WcaFlags.emoji(ps[k].optString("country_iso2"));
            if (!f.isEmpty()) who.addView(ui.text(f, 28, false, 1f));
            TextView n = ui.text(names[k], 14, true, 1f);
            n.setGravity(Gravity.CENTER);
            who.addView(n);
            who.addView(ui.text(ids[k], 11, false, 0.7f));
            vr.addView(who, weight(1f));
            if (k == 0) vr.addView(ui.text("VS", 14, true, 0.5f), ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 6, 0, 6, 0));
        }
        vs.addView(vr);
        box.addView(vs, ui.matchWrap(0, 0, 0, 6));
        LinearLayout acts = rowOf();
        TextView swap = ui.pill("Swap", false);
        swap.setOnClickListener(v -> showCompare(body, bId, aId));
        TextView change = ui.pill("Change friend", false);
        change.setOnClickListener(v -> showPicker(body, aId));
        acts.addView(swap, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        acts.addView(change);
        box.addView(acts, ui.matchWrap(0, 0, 0, 6));

        // Who is faster
        int[] sw = {0, 0}, aw = {0, 0};
        int tie = 0;
        List<String> both = new ArrayList<>();
        for (String ev : ALL_EVENTS) {
            boolean ok = false;
            for (int t = 0; t < 2; t++) {
                String type = t == 0 ? "single" : "average";
                long u = best(ra, ev, type), v = best(rb, ev, type);
                if (u <= 0 || v <= 0) continue;
                ok = true;
                int[] c = t == 0 ? sw : aw;
                if (u < v) c[0]++;
                else if (v < u) c[1]++;
                else tie++;
            }
            if (ok) both.add(ev);
        }
        LinearLayout sum = ui.card(false);
        sum.addView(kicker("WHO IS FASTER"));
        LinearLayout d1 = rowOf();
        d1.addView(duel("Single PBs won", String.valueOf(sw[0]), String.valueOf(sw[1]), sw[0] == sw[1] ? 0 : sw[0] > sw[1] ? 1 : 2), weightM(1f, 0, 0, 4, 0));
        d1.addView(duel("Average PBs won", String.valueOf(aw[0]), String.valueOf(aw[1]), aw[0] == aw[1] ? 0 : aw[0] > aw[1] ? 1 : 2), weightM(1f, 4, 0, 0, 0));
        sum.addView(d1, ui.matchWrap(0, 8, 0, 0));
        sum.addView(ui.text(na + " on the left, " + nb + " on the right. " + plural(both.size(), "event", "events")
                + " both of you have results in" + (tie > 0 ? ", " + plural(tie, "tie", "ties") : "") + ".", 12, false, 0.8f), ui.matchWrap(0, 6, 0, 6));
        List<Object[]> r1 = new ArrayList<>(), r2 = new ArrayList<>();
        double ka = kinchTotal(ra, wr, r1), kb = kinchTotal(rb, wr, r2);
        long[] rs = {0, 0};
        int cnt = 0;
        for (String ev : ALL_EVENTS) {
            int u = rankOf(ra, ev, "single", "world_rank"), v = rankOf(rb, ev, "single", "world_rank");
            if (u > 0 && v > 0) {
                rs[0] += u;
                rs[1] += v;
                cnt++;
            }
        }
        LinearLayout d2 = rowOf();
        if (!r1.isEmpty()) {
            d2.addView(duel("Kinch score", String.format(Locale.US, "%.2f", ka), String.format(Locale.US, "%.2f", kb), ka == kb ? 0 : ka > kb ? 1 : 2),
                    weightM(1f, 0, 0, 4, 0));
        }
        if (cnt > 0) {
            d2.addView(duel("World rank sum (" + cnt + ")", String.valueOf(rs[0]), String.valueOf(rs[1]), rs[0] == rs[1] ? 0 : rs[0] < rs[1] ? 1 : 2),
                    weightM(1f, r1.isEmpty() ? 0 : 4, 0, 0, 0));
        }
        if (d2.getChildCount() > 0) sum.addView(d2);
        box.addView(sum, ui.matchWrap(0, 4, 0, 4));

        // Event by event
        box.addView(ui.label("Event by event", 18, true), ui.matchWrap(0, 10, 0, 6));
        if (both.isEmpty()) box.addView(ui.text("You have no events in common yet.", 13, false, 0.8f));
        for (String ev : both) {
            LinearLayout card = ui.card(false);
            TextView head = ui.text(" " + WcaFormat.eventName(ev), 16, true, 1f);
            ui.setEventIcon(head, ev, 22, ui.safe);
            head.setText(" " + WcaFormat.eventName(ev));
            card.addView(head);
            LinearLayout names2 = rowOf();
            names2.addView(new View(ctx), new LinearLayout.LayoutParams(ui.dp(62), 1));
            names2.addView(ui.text(na, 12, true, 0.7f), weight(1f));
            names2.addView(ui.text(nb, 12, true, 0.7f), weight(1f));
            card.addView(names2, ui.matchWrap(0, 6, 0, 2));
            for (int t = 0; t < 2; t++) {
                String type = t == 0 ? "single" : "average";
                long u = best(ra, ev, type), v = best(rb, ev, type);
                if (u <= 0 && v <= 0) continue;
                int w = u > 0 && v > 0 ? (u < v ? 1 : v < u ? 2 : 0) : (u > 0 ? 1 : 2);
                String df = u > 0 && v > 0 ? diff(u, v, ev, t == 1) : "";
                LinearLayout line = rowOf();
                line.setGravity(Gravity.TOP);
                line.addView(ui.text(t == 0 ? "Single" : "Average", 12, false, 0.75f), new LinearLayout.LayoutParams(ui.dp(62), ViewGroup.LayoutParams.WRAP_CONTENT));
                line.addView(compareCell(ra, ev, type, t == 1, w == 1, df), weight(1f));
                line.addView(compareCell(rb, ev, type, t == 1, w == 2, df), weight(1f));
                card.addView(line, ui.matchWrap(0, 4, 0, 4));
            }
            box.addView(card, ui.matchWrap(0, 4, 0, 4));
        }

        // Head to head at competitions
        Map<String, List<JSONObject>> mineBy = new LinkedHashMap<>();
        for (int i = 0; i < resA.length(); i++) {
            JSONObject o = resA.optJSONObject(i);
            if (o == null) continue;
            String c = o.optString("competition_id");
            List<JSONObject> l = mineBy.get(c);
            if (l == null) mineBy.put(c, l = new ArrayList<>());
            l.add(o);
        }
        Map<String, List<JSONObject>> theirBy = new LinkedHashMap<>();
        for (int i = 0; i < resB.length(); i++) {
            JSONObject o = resB.optJSONObject(i);
            if (o == null) continue;
            String c = o.optString("competition_id");
            if (!mineBy.containsKey(c)) continue;
            List<JSONObject> l = theirBy.get(c);
            if (l == null) theirBy.put(c, l = new ArrayList<>());
            l.add(o);
        }
        final List<String> sharedIds = new ArrayList<>();
        final List<List<JSONObject[]>> sharedRows = new ArrayList<>();
        int w1 = 0, w2 = 0, ties = 0, rounds = 0;
        for (Map.Entry<String, List<JSONObject>> e : theirBy.entrySet()) {
            List<JSONObject[]> evs = new ArrayList<>();
            List<String> evIds = new ArrayList<>(ALL_EVENTS.length);
            Collections.addAll(evIds, ALL_EVENTS);
            for (String ev : evIds) {
                JSONObject[] pick = null;
                for (JSONObject v : e.getValue()) {
                    if (!ev.equals(v.optString("event_id"))) continue;
                    for (JSONObject u : mineBy.get(e.getKey())) {
                        if (!ev.equals(u.optString("event_id")) || !u.optString("round_type_id").equals(v.optString("round_type_id"))) continue;
                        if (pick == null || WcaFormat.roundRank(u.optString("round_type_id")) > WcaFormat.roundRank(pick[0].optString("round_type_id"))) {
                            pick = new JSONObject[]{u, v};
                        }
                    }
                }
                if (pick == null) continue;
                evs.add(pick);
                rounds++;
                int pu = pick[0].optInt("pos"), pv = pick[1].optInt("pos");
                if (pu > 0 && pv > 0) {
                    if (pu < pv) w1++;
                    else if (pv < pu) w2++;
                    else ties++;
                }
            }
            if (!evs.isEmpty()) {
                sharedIds.add(e.getKey());
                sharedRows.add(evs);
            }
        }
        box.addView(ui.label("Head to head at competitions", 18, true), ui.matchWrap(0, 10, 0, 6));
        if (sharedIds.isEmpty()) {
            box.addView(ui.text("You have not been in the same round at a competition yet.", 13, false, 0.8f));
            return;
        }
        LinearLayout tot = ui.card(false);
        tot.addView(ui.text(w1 + " : " + w2, 30, true, 1f));
        tot.addView(ui.text(na + " finished ahead " + plural(w1, "time", "times") + ", " + nb + " " + plural(w2, "time", "times")
                + (ties > 0 ? ", " + plural(ties, "tie", "ties") : "") + ", in " + plural(rounds, "shared round", "shared rounds") + " at "
                + plural(sharedIds.size(), "competition", "competitions")
                + " (the last round you both competed in, for each event).", 12, false, 0.8f), ui.matchWrap(0, 2, 0, 0));
        box.addView(tot, ui.matchWrap(0, 4, 0, 4));
        final LinearLayout shared = column();
        box.addView(shared, ui.matchWrap(0, 0, 0, 0));
        final int[] shown = {6};
        final String fna = na, fnb = nb;
        final Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            shared.removeAllViews();
            for (int i = 0; i < Math.min(shown[0], sharedIds.size()); i++) {
                String cid = sharedIds.get(i);
                LinearLayout card = ui.card(false);
                TextView cn = ui.text(host.compName(cid), 15, true, 1f);
                if (host.compName(cid).equals(cid)) lookupName(cid, cn, "date");
                card.addView(cn);
                for (JSONObject[] z : sharedRows.get(i)) {
                    String ev = z[0].optString("event_id");
                    int pu = z[0].optInt("pos"), pv = z[1].optInt("pos");
                    int w = pu > 0 && pv > 0 ? (pu < pv ? 1 : pv < pu ? 2 : 0) : 0;
                    LinearLayout line = rowOf();
                    LinearLayout lbl = column();
                    TextView ic = ui.text("", 12, false, 1f);
                    ui.setEventIcon(ic, ev, 22, ui.safe);
                    lbl.addView(ic);
                    lbl.addView(ui.text(WcaFormat.roundName(z[0].optString("round_type_id")), 10, false, 0.7f));
                    line.addView(lbl, new LinearLayout.LayoutParams(ui.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT));
                    for (int k = 0; k < 2; k++) {
                        JSONObject x = z[k];
                        LinearLayout c = column();
                        TextView p = ui.text(x.optInt("pos") > 0 ? "#" + x.optInt("pos") : "-", 15, true, 1f);
                        if (w == k + 1) p.setTextColor(GREEN);
                        c.addView(p);
                        long b = x.optLong("best"), a = x.optLong("average");
                        c.addView(ui.text((b != 0 ? WcaFormat.formatResult(b, ev, false) : "-") + (a > 0 ? "  /  " + WcaFormat.formatResult(a, ev, true) : ""), 11, false, 0.75f));
                        line.addView(c, weight(1f));
                    }
                    card.addView(line, ui.matchWrap(0, 6, 0, 0));
                }
                shared.addView(card, ui.matchWrap(0, 4, 0, 4));
            }
            if (sharedIds.size() > shown[0]) {
                TextView more = ui.pill("Show more", false);
                more.setOnClickListener(v -> {
                    shown[0] += 6;
                    paint[0].run();
                });
                shared.addView(more, ui.matchWrap(0, 4, 0, 4));
            }
        };
        paint[0].run();
        box.addView(ui.text(fna + " is on the left, " + fnb + " on the right. Green marks the faster time or the better place. Results come from the WCA website.",
                11, false, 0.65f), ui.matchWrap(4, 8, 4, 0));
    }
}
