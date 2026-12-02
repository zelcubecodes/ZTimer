package com.hatopigeon.cubictimer.wca;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Numbers worked out from one competitor's results: the personal record streak, how a competitor
 * ranks compared with everyone else (Top %), and the points of the progress graph.
 */
public final class WcaStats {
    private static final String WCA = "https://www.worldcubeassociation.org/api/v0";
    private static final String RANK_API =
            "https://raw.githubusercontent.com/robiningelbrecht/wca-rest-api/refs/heads/v1";

    private WcaStats() {}

    /** One event at one competition: the best single and average so far, and whether this competition set them. */
    public static final class EvRow {
        public String ev = "";
        public long s, a;
        /** What was done at this competition itself (best single and best average), 0 when none. */
        public long cs, ca;
        public boolean ns, na, hs, ha;
    }

    /** One competition, with the number of personal bests (single and average) it set. */
    public static final class Comp {
        public String id = "";
        public int pbs;
        public final List<EvRow> ev = new ArrayList<>();
    }

    public static final class Streak {
        public int cur, best, pbs;
        public String first = "", last = "";
    }

    /** A point of the progress graph: the personal best after one competition. */
    public static final class Pt {
        public String id = "";
        public long s, a;
        /** The result at that competition itself. */
        public long cs, ca;
        public boolean ns, na;
    }

    public interface Total {
        /** The number of ranked cubers, or 0 when it could not be found. */
        void got(long total);
    }

    public interface Str {
        void got(String value);
    }

    public static int year(String cid) {
        if (cid == null || cid.length() < 4) return 0;
        String t = cid.substring(cid.length() - 4);
        for (int i = 0; i < 4; i++) {
            if (!Character.isDigit(t.charAt(i))) return 0;
        }
        return Integer.parseInt(t);
    }

    /**
     * Every competition of the person, oldest first. {@code info} (competition id to {name, date}) is
     * used to put them in date order when it knows all of them; otherwise the order the WCA lists them in is used.
     */
    public static List<Comp> walk(JSONArray results, final Map<String, String[]> info) {
        LinkedHashMap<String, LinkedHashMap<String, long[]>> by = new LinkedHashMap<>();
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.optJSONObject(i);
            if (r == null) continue;
            String cid = r.optString("competition_id");
            String ev = r.optString("event_id");
            if (cid.isEmpty() || ev.isEmpty()) continue;
            LinkedHashMap<String, long[]> m = by.get(cid);
            if (m == null) {
                m = new LinkedHashMap<>();
                by.put(cid, m);
            }
            long[] e = m.get(ev);
            if (e == null) {
                e = new long[2];
                m.put(ev, e);
            }
            long best = r.optLong("best");
            long avg = r.optLong("average");
            if (best > 0 && (e[0] == 0 || best < e[0])) e[0] = best;
            if (avg > 0 && (e[1] == 0 || avg < e[1])) e[1] = avg;
        }
        List<String> order = new ArrayList<>(by.keySet());
        // The WCA lists the newest competition first
        if (order.size() > 1 && year(order.get(0)) >= year(order.get(order.size() - 1))) {
            Collections.reverse(order);
        }
        if (info != null && order.size() > 1) {
            boolean all = true;
            for (String c : order) {
                String[] x = info.get(c);
                if (x == null || x.length < 2 || x[1] == null || x[1].isEmpty()) {
                    all = false;
                    break;
                }
            }
            if (all) {
                Collections.sort(order, new Comparator<String>() {
                    @Override
                    public int compare(String a, String b) {
                        return info.get(a)[1].compareTo(info.get(b)[1]);
                    }
                });
            }
        }
        Map<String, Long> bestS = new HashMap<>();
        Map<String, Long> bestA = new HashMap<>();
        List<Comp> out = new ArrayList<>();
        for (String cid : order) {
            Comp c = new Comp();
            c.id = cid;
            for (Map.Entry<String, long[]> en : by.get(cid).entrySet()) {
                String k = en.getKey();
                long[] e = en.getValue();
                Long ps = bestS.get(k);
                Long pa = bestA.get(k);
                boolean ns = e[0] > 0 && (ps == null || e[0] < ps);
                boolean na = e[1] > 0 && (pa == null || e[1] < pa);
                if (ns) {
                    bestS.put(k, e[0]);
                    c.pbs++;
                }
                if (na) {
                    bestA.put(k, e[1]);
                    c.pbs++;
                }
                EvRow row = new EvRow();
                row.ev = k;
                row.s = bestS.containsKey(k) ? bestS.get(k) : 0;
                row.a = bestA.containsKey(k) ? bestA.get(k) : 0;
                row.cs = e[0];
                row.ca = e[1];
                row.ns = ns;
                row.na = na;
                row.hs = e[0] > 0;
                row.ha = e[1] > 0;
                c.ev.add(row);
            }
            out.add(c);
        }
        return out;
    }

    /** The run of most recent competitions that each set at least one personal best. */
    public static Streak streak(List<Comp> comps) {
        Streak s = new Streak();
        int i = comps.size() - 1;
        while (i >= 0 && comps.get(i).pbs > 0) {
            s.cur++;
            s.pbs += comps.get(i).pbs;
            i--;
        }
        int run = 0;
        for (Comp c : comps) {
            run = c.pbs > 0 ? run + 1 : 0;
            if (run > s.best) s.best = run;
        }
        if (s.cur > 0) {
            s.first = comps.get(comps.size() - s.cur).id;
            s.last = comps.get(comps.size() - 1).id;
        }
        return s;
    }

    /** The points of one event's progress graph, oldest first. */
    public static List<Pt> points(List<Comp> comps, String ev) {
        List<Pt> out = new ArrayList<>();
        for (Comp c : comps) {
            for (EvRow r : c.ev) {
                if (!r.ev.equals(ev) || !(r.hs || r.ha)) continue;
                Pt p = new Pt();
                p.id = c.id;
                p.s = r.s;
                p.a = r.a;
                p.cs = r.cs;
                p.ca = r.ca;
                p.ns = r.ns;
                p.na = r.na;
                out.add(p);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- text

    private static final String[] MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    /** "2023-08-12" becomes "Aug 2023". Empty when the date cannot be read. */
    public static String monYear(String date) {
        try {
            int y = Integer.parseInt(date.substring(0, 4));
            int m = Integer.parseInt(date.substring(5, 7));
            return MONTHS[m - 1] + " " + y;
        } catch (Exception e) {
            return "";
        }
    }

    /** Whole weeks between two "yyyy-MM-dd" dates, or -1 when they cannot be read. */
    public static int weeksBetween(String a, String b) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            long d = f.parse(b).getTime() - f.parse(a).getTime();
            return (int) Math.max(1, Math.round(d / (7.0 * 24 * 3600 * 1000)));
        } catch (Exception e) {
            return -1;
        }
    }

    public static String ordinal(long n) {
        long v = n % 100;
        String suffix = "th";
        if (v < 11 || v > 13) {
            long d = n % 10;
            if (d == 1) suffix = "st";
            else if (d == 2) suffix = "nd";
            else if (d == 3) suffix = "rd";
        }
        return String.format(Locale.US, "%,d", n) + suffix;
    }

    /** 295000 becomes "295k". */
    public static String abbr(long n) {
        if (n < 1000) return String.valueOf(n);
        if (n >= 10000) return (Math.round(n / 1000.0)) + "k";
        String t = String.format(Locale.US, "%.1f", n / 1000.0);
        if (t.endsWith(".0")) t = t.substring(0, t.length() - 2);
        return t + "k";
    }

    /** Top 10% means about 10% of the ranked cubers are ahead of or level with you. Never below 1. */
    public static int topPercent(long rank, long total) {
        if (total <= 0) return 100;
        return (int) Math.max(1, Math.min(100, Math.ceil(rank * 100.0 / total)));
    }

    public static String continentName(String slug) {
        switch (slug == null ? "" : slug) {
            case "africa": return "Africa";
            case "asia": return "Asia";
            case "europe": return "Europe";
            case "north-america": return "North America";
            case "oceania": return "Oceania";
            case "south-america": return "South America";
            default: return "Continent";
        }
    }


    // ---------------------------------------------------------------- upcoming registered competitions

    public interface ServerUpcoming {
        /** found rows: {id, name, start, end, iso, city, events}; syncedAt may be empty; error is null on success. */
        void done(List<String[]> found, String syncedAt, String error);
    }

    private static String eventLabel(String id) {
        switch (id) {
            case "333": return "3x3x3"; case "222": return "2x2x2"; case "444": return "4x4x4"; case "555": return "5x5x5";
            case "666": return "6x6x6"; case "777": return "7x7x7"; case "333bf": return "3x3x3 Blindfolded";
            case "333fm": return "3x3x3 Fewest Moves"; case "333oh": return "3x3x3 One-Handed"; case "clock": return "Clock";
            case "minx": return "Megaminx"; case "pyram": return "Pyraminx"; case "skewb": return "Skewb"; case "sq1": return "Square-1";
            case "444bf": return "4x4x4 Blindfolded"; case "555bf": return "5x5x5 Blindfolded"; case "333mbf": return "3x3x3 Multi-Blind";
            case "fto": return "Face-Turning Octahedron"; default: return id;
        }
    }

    /**
     * The upcoming competitions a competitor is registered for, in every country. A scheduled job (GitHub Actions) reads the
     * public registration lists of all upcoming WCA competitions into the ZTimer database (supabase/ztimer_wca_upcoming.sql);
     * this only asks that database for one WCA ID.
     */
    public static void upcomingFromServer(final android.content.Context ctx, final String wcaId, final ServerUpcoming cb) {
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            final List<String[]> out = new ArrayList<>();
            String synced = "";
            String error = null;
            java.net.HttpURLConnection con = null;
            try {
                String base = ctx.getString(com.hatopigeon.cubicify.R.string.sync_supabase_url).trim();
                String key = ctx.getString(com.hatopigeon.cubicify.R.string.sync_supabase_key).trim();
                if (base.isEmpty() || key.isEmpty()) throw new Exception("not set up");
                if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
                con = (java.net.HttpURLConnection) new java.net.URL(base + "/rest/v1/rpc/zt_wca_upcoming").openConnection();
                con.setConnectTimeout(15000);
                con.setReadTimeout(30000);
                con.setRequestMethod("POST");
                con.setRequestProperty("Content-Type", "application/json");
                con.setRequestProperty("apikey", key);
                con.setRequestProperty("Authorization", "Bearer " + key);
                con.setDoOutput(true);
                try (java.io.OutputStream os = con.getOutputStream()) {
                    os.write(new JSONObject().put("p_wca_id", wcaId).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                int code = con.getResponseCode();
                if (code < 200 || code >= 300) throw new Exception("Server answered " + code);
                StringBuilder sb = new StringBuilder();
                try (java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(con.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                }
                JSONObject j = new JSONObject(sb.toString());
                synced = j.isNull("synced_at") ? "" : j.optString("synced_at", "");
                JSONArray a = j.optJSONArray("comps");
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    StringBuilder ev = new StringBuilder();
                    JSONArray ea = o.optJSONArray("event_ids");
                    for (int k = 0; ea != null && k < ea.length(); k++) {
                        if (ev.length() > 0) ev.append(", ");
                        ev.append(eventLabel(ea.optString(k)));
                    }
                    out.add(new String[]{o.optString("id"), o.optString("name"), o.optString("start_date"), o.optString("end_date"),
                            o.optString("country_iso2"), o.isNull("city") ? "" : o.optString("city"), ev.toString()});
                }
            } catch (Exception e) {
                error = "not set up".equals(e.getMessage()) ? "Upcoming competitions are not set up yet." : "Could not load the upcoming competitions.";
            } finally {
                if (con != null) con.disconnect();
            }
            final String fs = synced, fe = error;
            main.post(() -> cb.done(out, fs, fe));
        }).start();
    }


    public interface Upcoming {
        /** Called with the competitions found so far ({id, name, start, end, iso}) and whether the search is done. */
        void update(List<String[]> found, int checked, int total, boolean done);
    }

    private static final Map<String, Boolean> REGISTERED = new HashMap<>();

    /** Upcoming competitions in the competitor's own country. */
    public static void upcoming(final String wcaId, final String iso, final Upcoming cb) {
        List<String> c = new ArrayList<>();
        if (iso != null && iso.length() == 2) c.add(iso.toUpperCase(Locale.US));
        upcoming(wcaId, c, cb);
    }

    /**
     * Upcoming competitions a competitor is registered for. The WCA has no public list of that, so this looks at the
     * next competitions in each country given (the first one is the competitor's home country: up to 30
     * competitions; every other country: up to 15) and checks each one's public registration list, a few at a time.
     */
    public static void upcoming(final String wcaId, final List<String> countries, final Upcoming cb) {
        if (wcaId == null || wcaId.isEmpty() || countries == null || countries.isEmpty()) {
            cb.update(new ArrayList<String[]>(), 0, 0, true);
            return;
        }
        final String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
        final List<List<String[]>> lists = new ArrayList<>();
        for (int i = 0; i < countries.size(); i++) lists.add(new ArrayList<String[]>());
        final int[] left = {countries.size()};
        for (int ci = 0; ci < countries.size(); ci++) {
            final int idx = ci;
            final int limit = ci == 0 ? 30 : 15;
            String url = WCA + "/competitions?country_iso2=" + Uri.encode(countries.get(ci).toUpperCase(Locale.US))
                    + "&start=" + today + "&sort=start_date";
            WcaHttp.getCached(url, 30 * 60 * 1000L, new WcaHttp.Callback() {
                @Override
                public void onSuccess(String body) {
                    try {
                        JSONArray a = new JSONArray(body.trim());
                        for (int i = 0; i < a.length() && lists.get(idx).size() < limit; i++) {
                            JSONObject o = a.optJSONObject(i);
                            if (o == null) continue;
                            lists.get(idx).add(new String[]{o.optString("id"), o.optString("name"),
                                    o.optString("start_date"), o.optString("end_date"), o.optString("country_iso2")});
                        }
                    } catch (Exception ignored) {
                    }
                    one();
                }

                @Override
                public void onError(String message) {
                    one();
                }

                private void one() {
                    if (--left[0] > 0) return;
                    List<String[]> all = new ArrayList<>();
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (List<String[]> l : lists) {
                        for (String[] c : l) if (seen.add(c[0])) all.add(c);
                    }
                    Collections.sort(all, new Comparator<String[]>() {
                        @Override
                        public int compare(String[] x, String[] y) {
                            return x[2].compareTo(y[2]);
                        }
                    });
                    new UpcomingRun(wcaId, all, cb).start();
                }
            });
        }
    }

    /** Checks the competitions three at a time (quick, but never swamping a slow phone or the WCA server). */
    private static final class UpcomingRun {
        private final String wcaId;
        private final List<String[]> comps;
        private final Upcoming cb;
        private final List<String[]> found = new ArrayList<>();
        private int next = 0;
        private int finished = 0;

        UpcomingRun(String wcaId, List<String[]> comps, Upcoming cb) {
            this.wcaId = wcaId;
            this.comps = comps;
            this.cb = cb;
        }

        void start() {
            if (comps.isEmpty()) {
                cb.update(found, 0, 0, true);
                return;
            }
            for (int k = 0; k < 3; k++) launch();
        }

        private void launch() {
            if (next >= comps.size()) return;
            final String[] c = comps.get(next++);
            final String key = wcaId + "|" + c[0];
            Boolean known = REGISTERED.get(key);
            if (known != null) {
                done(c, known);
                return;
            }
            WcaHttp.getCached(WCA + "/competitions/" + Uri.encode(c[0]) + "/wcif/public", 20 * 60 * 1000L, new WcaHttp.Callback() {
                @Override
                public void onSuccess(String body) {
                    boolean reg = false;
                    try {
                        JSONArray ps = new JSONObject(body).optJSONArray("persons");
                        for (int k = 0; ps != null && k < ps.length(); k++) {
                            JSONObject p = ps.optJSONObject(k);
                            if (p == null || !wcaId.equalsIgnoreCase(p.optString("wcaId"))) continue;
                            JSONObject r = p.optJSONObject("registration");
                            reg = r != null && "accepted".equals(r.optString("status"));
                            break;
                        }
                    } catch (Exception ignored) {
                    }
                    REGISTERED.put(key, reg);
                    done(c, reg);
                }

                @Override
                public void onError(String message) {
                    done(c, false);
                }
            });
        }

        private void done(String[] c, boolean reg) {
            if (reg) {
                found.add(c);
                Collections.sort(found, new Comparator<String[]>() {
                    @Override
                    public int compare(String[] x, String[] y) {
                        return x[2].compareTo(y[2]);
                    }
                });
            }
            finished++;
            cb.update(found, finished, comps.size(), finished >= comps.size());
            launch();
        }
    }

    // ---------------------------------------------------------------- how many cubers are ranked

    private static final Map<String, Long> TOTALS = new HashMap<>();
    private static Map<String, String> continents = null;

    /** The continent slug (like "asia") of a country, or "" when it is not known. */
    public static void continentOf(final String iso2, final Str cb) {
        final String key = iso2 == null ? "" : iso2.toUpperCase(Locale.US);
        if (continents != null) {
            String c = continents.get(key);
            cb.got(c == null ? "" : c);
            return;
        }
        WcaHttp.getCached(WCA + "/countries", 7 * 24 * 3600 * 1000L, new WcaHttp.Callback() {
            @Override
            public void onSuccess(String body) {
                Map<String, String> m = new HashMap<>();
                try {
                    JSONArray a = new JSONArray(body.trim());
                    for (int i = 0; i < a.length(); i++) {
                        JSONObject o = a.optJSONObject(i);
                        if (o == null) continue;
                        String id = o.optString("continentId", o.optString("continent_id"));
                        String slug = slugOf(id);
                        String code = o.optString("iso2");
                        if (!slug.isEmpty() && !code.isEmpty()) m.put(code.toUpperCase(Locale.US), slug);
                    }
                } catch (Exception ignored) {
                }
                if (!m.isEmpty()) continents = m;
                String c = m.get(key);
                cb.got(c == null ? "" : c);
            }

            @Override
            public void onError(String message) {
                cb.got("");
            }
        });
    }

    private static String slugOf(String continentId) {
        String t = continentId == null ? "" : continentId.replace("_", "").trim().toLowerCase(Locale.US);
        switch (t) {
            case "africa": return "africa";
            case "asia": return "asia";
            case "europe": return "europe";
            case "north america": return "north-america";
            case "oceania": return "oceania";
            case "south america": return "south-america";
            default: return "";
        }
    }

    /**
     * How many cubers are ranked in a region for an event ("world", a continent slug or a two letter country
     * code; type is "single" or "average"). Comes from the unofficial WCA static API, which is only updated
     * once a day (and may stop updating), so this can be 0 and the caller should then show no percentage.
     */
    public static void fetchTotal(final String region, final String type, final String ev, final Total cb) {
        final String key = region + "|" + type + "|" + ev;
        Long cached = TOTALS.get(key);
        if (cached != null) {
            cb.got(cached);
            return;
        }
        // Remembered on the phone for three days, so most of the time there is nothing to wait for.
        final android.content.SharedPreferences sp = totalsPrefs();
        if (sp != null) {
            String v = sp.getString(key, null);
            if (v != null) {
                try {
                    String[] x = v.split(",");
                    if (System.currentTimeMillis() - Long.parseLong(x[1]) < 3 * 24 * 3600 * 1000L) {
                        long n = Long.parseLong(x[0]);
                        if (n > 0) {
                            TOTALS.put(key, n);
                            cb.got(n);
                            return;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
        List<String> regions = new ArrayList<>();
        regions.add(region);
        if (region.length() == 2) regions.add(region.toLowerCase(Locale.US));
        final List<String> small = new ArrayList<>();
        final List<String> big = new ArrayList<>();
        for (String r : regions) {
            String base = RANK_API + "/rank/" + Uri.encode(r) + "/" + type + "/" + ev;
            small.add(base + "-page-1.json");
            big.add(base + ".json");
        }
        new TotalRace(key, small, big, sp, cb).start();
    }

    private static android.content.SharedPreferences totalsPrefs() {
        try {
            android.content.Context c = com.hatopigeon.cubictimer.CubicTimer.getAppContext();
            return c == null ? null : c.getSharedPreferences("wca_totals", android.content.Context.MODE_PRIVATE);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Asks for the small first-page file and the (very large) full file at the same time-ish and takes whichever
     * answers with a count first. The full file only starts when the small ones fail or are slow.
     */
    private static final class TotalRace {
        private final String key;
        private final List<String> small, big;
        private final android.content.SharedPreferences sp;
        private final Total cb;
        private boolean done = false, bigStarted = false;
        private int pending;
        private int smallLeft;

        TotalRace(String key, List<String> small, List<String> big, android.content.SharedPreferences sp, Total cb) {
            this.key = key;
            this.small = small;
            this.big = big;
            this.sp = sp;
            this.cb = cb;
            this.pending = small.size() + big.size();
            this.smallLeft = small.size();
        }

        void start() {
            for (String u : small) fire(u, true);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    startBig();
                }
            }, 2500);
        }

        private void startBig() {
            if (done || bigStarted) return;
            bigStarted = true;
            for (String u : big) fire(u, false);
        }

        private void fire(String url, final boolean isSmall) {
            WcaHttp.getCached(url, 3 * 24 * 3600 * 1000L, new WcaHttp.Callback() {
                @Override
                public void onSuccess(String body) {
                    long n = done ? 0 : totalOf(body);
                    if (n > 0) {
                        done = true;
                        TOTALS.put(key, n);
                        if (sp != null) sp.edit().putString(key, n + "," + System.currentTimeMillis()).apply();
                        cb.got(n);
                    } else {
                        fail(isSmall);
                    }
                }

                @Override
                public void onError(String message) {
                    fail(isSmall);
                }
            });
        }

        private void fail(boolean isSmall) {
            if (done) return;
            pending--;
            if (isSmall && --smallLeft == 0) startBig();
            if (pending <= 0) {
                done = true;
                cb.got(0);
            }
        }
    }

    private static long totalOf(String body) {
        try {
            JSONObject o = new JSONObject(body.trim());
            JSONObject p = o.optJSONObject("pagination");
            long n = 0;
            if (p != null) n = Math.max(Math.max(p.optLong("total"), p.optLong("totalItems")), p.optLong("count"));
            if (n <= 0) n = Math.max(o.optLong("total"), o.optLong("totalItems"));
            if (n <= 0 && p == null) {
                // The whole list in one file. A typical page size means it is only a page, so that is no count.
                JSONArray items = o.optJSONArray("items");
                int len = items == null ? 0 : items.length();
                if (len > 0 && len != 25 && len != 50 && len != 100 && len != 200 && len != 250
                        && len != 500 && len != 1000) {
                    n = len;
                }
            }
            return n;
        } catch (Exception e) {
            return 0;
        }
    }
}
