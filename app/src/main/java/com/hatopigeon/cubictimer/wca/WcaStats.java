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

    public interface Upcoming {
        /** Called with the competitions found so far ({id, name, start, end, iso}) and whether the search is done. */
        void update(List<String[]> found, int checked, int total, boolean done);
    }

    private static final Map<String, Boolean> REGISTERED = new HashMap<>();

    /**
     * Upcoming competitions a competitor is registered for. The WCA has no public list of that, so this looks at
     * the next competitions in the competitor's country and checks each one's public registration list. Competitions
     * in other countries are not found.
     */
    public static void upcoming(final String wcaId, final String iso, final Upcoming cb) {
        if (wcaId == null || wcaId.isEmpty() || iso == null || iso.length() != 2) {
            cb.update(new ArrayList<String[]>(), 0, 0, true);
            return;
        }
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
        String url = WCA + "/competitions?country_iso2=" + Uri.encode(iso.toUpperCase(Locale.US))
                + "&start=" + today + "&sort=start_date";
        WcaHttp.get(url, new WcaHttp.Callback() {
            @Override
            public void onSuccess(String body) {
                final List<String[]> comps = new ArrayList<>();
                try {
                    JSONArray a = new JSONArray(body.trim());
                    for (int i = 0; i < a.length() && comps.size() < 30; i++) {
                        JSONObject o = a.optJSONObject(i);
                        if (o == null) continue;
                        comps.add(new String[]{o.optString("id"), o.optString("name"),
                                o.optString("start_date"), o.optString("end_date"), o.optString("country_iso2")});
                    }
                } catch (Exception ignored) {
                }
                new UpcomingRun(wcaId, comps, cb).next();
            }

            @Override
            public void onError(String message) {
                cb.update(new ArrayList<String[]>(), 0, 0, true);
            }
        });
    }

    /** Checks the competitions one after another (small steps, so a slow phone is never swamped). */
    private static final class UpcomingRun {
        private final String wcaId;
        private final List<String[]> comps;
        private final Upcoming cb;
        private final List<String[]> found = new ArrayList<>();
        private int i = 0;

        UpcomingRun(String wcaId, List<String[]> comps, Upcoming cb) {
            this.wcaId = wcaId;
            this.comps = comps;
            this.cb = cb;
        }

        void next() {
            if (i >= comps.size()) {
                cb.update(found, comps.size(), comps.size(), true);
                return;
            }
            final String[] c = comps.get(i);
            final String key = wcaId + "|" + c[0];
            Boolean known = REGISTERED.get(key);
            if (known != null) {
                done(c, known);
                return;
            }
            WcaHttp.get(WCA + "/competitions/" + Uri.encode(c[0]) + "/wcif/public", new WcaHttp.Callback() {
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
            if (reg) found.add(c);
            i++;
            cb.update(found, i, comps.size(), i >= comps.size());
            if (i < comps.size()) next();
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
        WcaHttp.get(WCA + "/countries", new WcaHttp.Callback() {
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
        List<String> regions = new ArrayList<>();
        regions.add(region);
        if (region.length() == 2) regions.add(region.toLowerCase(Locale.US));
        List<String> urls = new ArrayList<>();
        for (String r : regions) {
            String base = RANK_API + "/rank/" + Uri.encode(r) + "/" + type + "/" + ev;
            urls.add(base + ".json");
            urls.add(base + "-page-1.json");
        }
        tryUrls(urls, 0, key, cb);
    }

    private static void tryUrls(final List<String> urls, final int i, final String key, final Total cb) {
        if (i >= urls.size()) {
            cb.got(0);
            return;
        }
        WcaHttp.get(urls.get(i), new WcaHttp.Callback() {
            @Override
            public void onSuccess(String body) {
                long n = totalOf(body);
                if (n > 0) {
                    TOTALS.put(key, n);
                    cb.got(n);
                } else {
                    tryUrls(urls, i + 1, key, cb);
                }
            }

            @Override
            public void onError(String message) {
                tryUrls(urls, i + 1, key, cb);
            }
        });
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
