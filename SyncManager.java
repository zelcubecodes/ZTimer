package com.hatopigeon.cubictimer.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;

import com.hatopigeon.cubictimer.CubicTimer;
import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.database.DatabaseHandler;
import com.hatopigeon.cubictimer.items.Solve;
import com.hatopigeon.cubictimer.utils.PuzzleUtils;
import com.hatopigeon.cubictimer.utils.TTIntent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.hatopigeon.cubictimer.utils.TTIntent.ACTION_TIMES_MODIFIED;
import static com.hatopigeon.cubictimer.utils.TTIntent.CATEGORY_TIME_DATA_CHANGES;

/**
 * Keeps the solves in step with the ZTimer website through Supabase. The data that travels is this
 * app's own format: puzzle type, category (subtype), time in ms, penalty 0/1/2, date in ms.
 * A solve is recognised everywhere by its uid, a random id made once when the solve is recorded (see
 * {@link SyncIdentity}), so the same solve is never added twice and editing it never turns it into another solve.
 * A device first downloads and fits what the server has to what it already has ({@link SyncReconciler}), then
 * uploads what changed. Deleted solves travel as tombstones.
 */
public final class SyncManager {
    public interface Callback {
        void done(boolean ok, String message);
    }

    private static final String PREFS = "ztimer_sync";
    private static final String K_CODE = "code", K_NICK = "nick", K_SINCE = "since", K_LAST = "last";
    private static final String STATE_FILE = "sync_state.json";
    private static final int BATCH = 500;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean busy = false;
    private static volatile boolean rerun = false;

    private SyncManager() {
    }

    // ------------------------------------------------------------------ settings

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean configured(Context c) {
        return !c.getString(R.string.sync_supabase_url).trim().isEmpty()
                && !c.getString(R.string.sync_supabase_key).trim().isEmpty();
    }

    public static String getCode(Context c) { return prefs(c).getString(K_CODE, ""); }
    public static String getNick(Context c) { return prefs(c).getString(K_NICK, ""); }
    public static long getLast(Context c) { return prefs(c).getLong(K_LAST, 0); }

    public static String makeCode() {
        String ch = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            sb.append(ch.charAt(r.nextInt(ch.length())));
            if (i % 5 == 4 && i < 19) sb.append('-');
        }
        return sb.toString();
    }

    /** Starts using a code (made here or typed in). Forgets what was synced before. */
    public static boolean setCode(Context c, String code) {
        code = code == null ? "" : code.trim().toUpperCase();
        if (code.length() < 16) return false;
        prefs(c).edit().putString(K_CODE, code).remove(K_SINCE).apply();
        stateFile(c).delete();
        return true;
    }

    public static void signOut(Context c) {
        prefs(c).edit().clear().apply();
        stateFile(c).delete();
    }

    private static File stateFile(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), STATE_FILE);
    }

    // ------------------------------------------------------------------ helpers

    private static String hashOf(String puzzle, String cat, long time, int pen, long date, String scr, String com) {
        return SyncIdentity.fnv(puzzle + "\u0001" + cat + "\u0001" + time + "\u0001" + pen + "\u0001" + date + "\u0001" + (scr == null ? "" : scr)
                + "\u0001" + (com == null ? "" : com));
    }

    /**
     * Compares a solve here with the server's copy. The date counts only to the second, because the website cannot
     * store milliseconds: without this the two would keep "correcting" each other.
     */
    private static String sameHash(String puzzle, String cat, long time, int pen, long date, String scr, String com, boolean history) {
        return SyncIdentity.fnv(puzzle + "\u0001" + cat + "\u0001" + time + "\u0001" + pen + "\u0001" + (date / 1000) + "\u0001"
                + (scr == null ? "" : scr) + "\u0001" + (com == null ? "" : com) + (history ? "\u0001h" : ""));
    }

    private static boolean skip(String puzzle) {
        // multi-blind results are points and moves, not times; they stay on the device they came from
        return PuzzleUtils.TYPE_333MBLD.equals(puzzle);
    }

    private static final class Row {
        long id;
        String uid, hash, same, key, puzzle, category, scramble, comment;
        long time, date;
        int penalty;
        boolean history;
    }

    /** Solves left out of the sync, see {@link #scan(Set)}; their uids are kept out of the "deleted" list too. */
    private static List<Row> scan() {
        return scan(null);
    }

    /**
     * All solves that take part in syncing. A solve that is identical down to the second, the time, the scramble,
     * the penalty and the comment to one before it is not a separate solve (a real solve takes time, two cannot end in
     * the same second with the same scramble): it is a copy made by an old sync bug. Such copies are left out of the
     * sync, neither uploaded nor reported as deleted, and never removed by it. {@code heldUids} (may be null) receives
     * their uids.
     */
    private static List<Row> scan(Set<String> heldUids) {
        Set<String> twins = new HashSet<>();
        List<Row> out = new ArrayList<>();
        Cursor c = CubicTimer.getDBHandler().getAllSolves();
        try {
            while (c.moveToNext()) {
                Row r = new Row();
                r.id = c.getLong(DatabaseHandler.IDX_ID);
                r.puzzle = c.getString(DatabaseHandler.IDX_TYPE);
                if (skip(r.puzzle)) continue;
                String sub = c.getString(DatabaseHandler.IDX_SUBTYPE);
                r.category = sub == null || sub.isEmpty() ? "Normal" : sub;
                r.time = c.getLong(DatabaseHandler.IDX_TIME);
                r.date = c.getLong(DatabaseHandler.IDX_DATE);
                r.scramble = c.getString(DatabaseHandler.IDX_SCRAMBLE);
                r.penalty = Solve.getPenalty(c.getInt(DatabaseHandler.IDX_PENALTY));
                r.comment = c.getString(DatabaseHandler.IDX_COMMENT);
                r.history = c.getInt(DatabaseHandler.IDX_HISTORY) != 0;
                r.uid = c.getString(DatabaseHandler.IDX_UID);
                if (r.uid == null || r.uid.isEmpty()) continue;   // ensureUids() runs before every scan
                r.hash = hashOf(r.puzzle, r.category, r.time, r.penalty, r.date, r.scramble, r.comment) + (r.history ? "h" : "");
                r.same = sameHash(r.puzzle, r.category, r.time, r.penalty, r.date, r.scramble, r.comment, r.history);
                r.key = SyncIdentity.linkKey(r.puzzle, r.category, r.time, r.date, r.scramble);
                if (r.scramble != null && r.scramble.length() >= 5 && r.date > 0) {
                    String sig = r.key + "|" + r.penalty + "|" + (r.comment == null ? "" : r.comment) + "|" + r.history;
                    if (!twins.add(sig)) {
                        if (heldUids != null) heldUids.add(r.uid);
                        continue;
                    }
                }
                out.add(r);
            }
        } finally {
            c.close();
        }
        return out;
    }

    private static Map<String, String> loadState(Context c) {
        Map<String, String> m = new HashMap<>();
        File f = stateFile(c);
        if (!f.exists()) return m;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) m.put(line.substring(0, t), line.substring(t + 1));
            }
        } catch (Exception ignored) {
        }
        return m;
    }

    private static void saveState(Context c, Map<String, String> m) {
        saveStateSafely(c, m);
    }

    /** A failure worth trying again (no connection, timeout, server hiccup). */
    private static final class Transient extends Exception {
        Transient(String m) {
            super(m);
        }
    }

    private static JSONObject rpcOnce(Context c, JSONObject body, String fn) throws Exception {
        String base = c.getString(R.string.sync_supabase_url).trim();
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String key = c.getString(R.string.sync_supabase_key).trim();
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(base + "/rest/v1/rpc/" + fn).openConnection();
            con.setConnectTimeout(15000);
            con.setReadTimeout(40000);
            con.setRequestMethod("POST");
            con.setRequestProperty("Content-Type", "application/json");
            con.setRequestProperty("apikey", key);
            con.setRequestProperty("Authorization", "Bearer " + key);
            con.setDoOutput(true);
            try (OutputStream os = con.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = con.getResponseCode();
            if (code < 200 || code >= 300) {
                // say what the server really said, not only the number
                String msg = "";
                try (BufferedReader br = new BufferedReader(new InputStreamReader(con.getErrorStream(), StandardCharsets.UTF_8))) {
                    StringBuilder eb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null && eb.length() < 2000) eb.append(line);
                    JSONObject j = new JSONObject(eb.toString());
                    msg = j.optString("message", j.optString("error", ""));
                } catch (Exception ignored) {
                    // no readable message
                }
                String text = "Server answered " + code + (msg.isEmpty() ? "" : ": " + (msg.length() > 120 ? msg.substring(0, 120) : msg));
                if (code >= 500 || code == 429 || code == 408) throw new Transient(text);
                throw new Exception(text);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(con.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            return new JSONObject(sb.toString());
        } catch (java.io.IOException e) {
            throw new Transient(e instanceof java.net.SocketTimeoutException
                    ? "The server took too long to answer." : "No connection to the sync server.");
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** Like rpcOnce, but a hiccup is tried again twice (after 1.2 s, then 2.4 s) before giving up. */
    static JSONObject rpcPublic(Context c, JSONObject body, String fn) throws Exception {
        return rpc(c, body, fn);
    }

    private static JSONObject rpc(Context c, JSONObject body) throws Exception {
        return rpc(c, body, "zt_sync");
    }

    private static JSONObject rpc(Context c, JSONObject body, String fn) throws Exception {
        for (int tries = 1; ; tries++) {
            try {
                return rpcOnce(c, body, fn);
            } catch (Transient e) {
                if (tries > 2) throw new Exception(e.getMessage());
                Thread.sleep(1200L * tries);
            }
        }
    }

    private static void saveStateSafely(Context c, Map<String, String> m) {
        // written to a temporary file first, so a crash in the middle can never leave a half-written state
        File f = stateFile(c), tmp = new File(f.getPath() + ".tmp");
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> e : m.entrySet()) w.write(e.getKey() + "\t" + e.getValue() + "\n");
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
        }
    }

    // ------------------------------------------------------------------ the sync

    /** Runs a full round in the background: send what changed here, get what changed elsewhere. */
    public static void sync(final Context context, final String nickOrNull, final Callback cb) {
        final Context c = context.getApplicationContext();
        if (!configured(c)) {
            post(cb, false, "The sync server is not set up yet. See supabase/README.md.");
            return;
        }
        final String code = getCode(c);
        if (code.isEmpty()) {
            post(cb, false, "Create or enter a sync code first.");
            return;
        }
        if (busy) {
            rerun = true;   // something changed while syncing: go again as soon as this round ends
            post(cb, false, "Already syncing.");
            return;
        }
        busy = true;
        new Thread(() -> {
            try {
                String msg = run(c, code, nickOrNull);
                post(cb, true, msg);
            } catch (Exception e) {
                post(cb, false, e.getMessage() == null ? "Could not sync." : e.getMessage());
            } finally {
                busy = false;
                if (rerun) {
                    rerun = false;
                    scheduleSoon(c, 3000);
                }
            }
        }).start();
    }

    /** What one call to the server gave back. */
    private static final class Exchange {
        final List<JSONObject> pulled = new ArrayList<>();
        String since;
        String nick;
    }

    /**
     * Sends {@code items} (may be empty) in batches and downloads whatever changed on the server since {@code since},
     * following the server's paging until everything has arrived.
     */
    private static Exchange exchange(Context c, String code, String nick, String since, JSONArray items) throws Exception {
        Exchange ex = new Exchange();
        ex.since = since;
        String nickToSend = nick;
        int offset = 0;
        while (true) {
            JSONArray batch = new JSONArray();
            for (int k = offset; k < Math.min(items.length(), offset + BATCH); k++) batch.put(items.get(k));
            offset += batch.length();
            JSONObject body = new JSONObject();
            body.put("p_code", code);
            body.put("p_nick", nickToSend == null || nickToSend.isEmpty() ? JSONObject.NULL : nickToSend);
            body.put("p_since", ex.since == null ? JSONObject.NULL : ex.since);
            body.put("p_solves", batch);
            JSONObject r = rpc(c, body);
            if (r.has("error")) {
                String e = r.optString("error");
                if ("nick_taken".equals(e)) throw new Exception("That nickname is already taken.");
                if ("bad_nick".equals(e)) throw new Exception("Nicknames are 3 to 20 letters, numbers or _.");
                if ("too_many".equals(e)) throw new Exception("Too many solves in one go, please try again.");
                if ("server".equals(e)) {
                    String d = r.optString("detail", "");
                    throw new Exception("The server had a problem" + (d.isEmpty() ? "." : ": " + d));
                }
                throw new Exception("The server refused the sync code.");
            }
            nickToSend = null;
            if (!r.isNull("nick")) ex.nick = r.optString("nick");
            ex.since = r.optString("server_time", ex.since);
            JSONArray got = r.optJSONArray("solves");
            if (got != null) for (int k = 0; k < got.length(); k++) ex.pulled.add(got.getJSONObject(k));
            // Keep going while there is more to download or more to send
            if (!r.optBoolean("more", false) && offset >= items.length()) break;
        }
        return ex;
    }

    private static String run(Context c, String code, String nick) throws Exception {
        CubicTimer.getDBHandler().ensureUids();
        Map<String, String> state = loadState(c);
        String savedNick = null;

        // 1. Download first and fit it to what is here: a solve that is already here is recognised (and linked to
        //    the server's id) instead of being added a second time, and deletions are carried out.
        Exchange down = exchange(c, code, nick, prefs(c).getString(K_SINCE, null), new JSONArray());
        if (down.nick != null) savedNick = down.nick;
        int applied = applyPulled(down.pulled, state);
        saveState(c, state);
        prefs(c).edit().putString(K_SINCE, down.since).apply();
        int received = down.pulled.size();

        // 2. Upload what changed here, including deletions. The state file is what makes a deletion made while
        //    offline survive until the next sync: a solve that was synced once and is gone now is a deletion.
        Set<String> held = new HashSet<>();
        List<Row> rows = scan(held);
        Set<String> present = new HashSet<>(held);
        List<Row> push = new ArrayList<>();
        for (Row r : rows) {
            present.add(r.uid);
            if (!r.hash.equals(state.get(r.uid))) push.add(r);
        }
        List<String> gone = new ArrayList<>();
        for (String u : state.keySet()) if (!present.contains(u)) gone.add(u);

        if (!push.isEmpty() || !gone.isEmpty()) {
            JSONArray items = new JSONArray();
            for (Row r : push) {
                JSONObject o = new JSONObject();
                o.put("uid", r.uid);
                o.put("puzzle", r.puzzle);
                o.put("category", r.category);
                o.put("time", r.time);
                o.put("penalty", r.penalty);
                o.put("date", r.date);
                o.put("scramble", r.scramble == null ? "" : r.scramble);
                o.put("comment", r.comment == null ? "" : r.comment);
                o.put("history", r.history);
                items.put(o);
            }
            for (String u : gone) {
                JSONObject o = new JSONObject();
                o.put("uid", u);
                o.put("deleted", true);
                o.put("puzzle", "other");
                o.put("time", 0);
                o.put("date", 0);
                items.put(o);
            }
            Exchange up = exchange(c, code, null, down.since, items);
            // Our own changes are now on the server
            for (Row r : push) state.put(r.uid, r.hash);
            for (String u : gone) state.remove(u);
            // whatever other devices changed while we were sending
            applied += applyPulled(up.pulled, state);
            received += up.pulled.size();
            saveState(c, state);
            prefs(c).edit().putString(K_SINCE, up.since).apply();
        }
        prefs(c).edit().putLong(K_LAST, System.currentTimeMillis())
                .putString(K_NICK, savedNick != null ? savedNick : getNick(c)).apply();

        // theme, colours and timer options travel along; a problem here never breaks the solve sync
        try {
            SettingsSync.exchange(c, code);
        } catch (Exception ignored) {
            // the settings try again on the next sync
        }
        if (applied > 0) {
            // tell the screens, but do not let that tell us to sync again
            suppressUntil = System.currentTimeMillis() + 5000L;
            MAIN.post(() -> TTIntent.broadcast(CATEGORY_TIME_DATA_CHANGES, ACTION_TIMES_MODIFIED));
        }
        return "Sent " + (push.size() + gone.size()) + ", received " + received + (applied > 0 ? " (" + applied + " changes applied)" : "") + ".";
    }

    /** A solve as the server describes it. */
    private static final class Remote {
        String puzzle, category, scramble, comment;
        long time, date;
        int penalty;
        boolean history;
    }

    /**
     * Fits what the server sent to the solves on this phone, following {@link SyncReconciler}'s plan, all in one
     * database transaction. Returns how many solves were really changed (added, edited or deleted).
     */
    private static int applyPulled(final List<JSONObject> pulled, final Map<String, String> state) {
        if (pulled.isEmpty()) return 0;
        final List<Row> rows = scan();
        final Map<Long, Row> rowById = new HashMap<>();
        List<SyncReconciler.Local> locals = new ArrayList<>();
        for (Row r : rows) {
            rowById.put(r.id, r);
            locals.add(new SyncReconciler.Local(r.id, r.uid, r.key, r.same, state.containsKey(r.uid)));
        }
        List<SyncReconciler.Remote> remotes = new ArrayList<>();
        for (JSONObject p : pulled) {
            try {
                String uid = p.getString("uid");
                String puzzle = p.optString("puzzle", "other");
                if (skip(puzzle)) continue;
                if (p.optBoolean("deleted", false)) {
                    remotes.add(new SyncReconciler.Remote(uid, true, null, null, null));
                    continue;
                }
                Remote m = new Remote();
                m.puzzle = puzzle;
                m.category = p.optString("category", "Normal");
                if (m.category.isEmpty()) m.category = "Normal";
                m.time = p.optLong("time");
                m.date = p.optLong("date");
                m.penalty = p.optInt("penalty");
                m.scramble = p.isNull("scramble") ? "" : p.optString("scramble", "");
                m.comment = p.isNull("comment") ? "" : p.optString("comment", "");
                m.history = p.optBoolean("history", false);
                remotes.add(new SyncReconciler.Remote(uid, false,
                        SyncIdentity.linkKey(m.puzzle, m.category, m.time, m.date, m.scramble),
                        sameHash(m.puzzle, m.category, m.time, m.penalty, m.date, m.scramble, m.comment, m.history), m));
            } catch (Exception ignored) {
                // one bad row from the server must not stop the others
            }
        }
        final List<SyncReconciler.Op> ops = SyncReconciler.plan(locals, remotes);
        final int[] applied = {0};
        CubicTimer.getDBHandler().runInTransaction(() -> {
            DatabaseHandler db = CubicTimer.getDBHandler();
            for (SyncReconciler.Op op : ops) {
                try {
                    String uid = op.remote.uid;
                    switch (op.type) {
                        case DELETE:
                            db.deleteSolveByID(op.local.id);
                            state.remove(uid);
                            applied[0]++;
                            break;
                        case KEEP:
                            state.put(uid, rowById.get(op.local.id).hash);
                            break;
                        case UPDATE:
                        case LINK: {
                            Row mine = rowById.get(op.local.id);
                            Remote m = (Remote) op.remote.payload;
                            if (op.type == SyncReconciler.Type.LINK) db.setSolveUid(mine.id, uid);
                            if (!op.remote.hash.equals(mine.same)) {
                                // keep this phone's exact time of day when the server only differs in the milliseconds
                                long date = m.date / 1000 == mine.date / 1000 ? mine.date : m.date;
                                Solve s = new Solve(m.time, m.puzzle, m.category, date, m.scramble, m.penalty, m.comment, m.history);
                                s.setId(mine.id);
                                db.updateSolve(s);
                                state.put(uid, hashOf(m.puzzle, m.category, m.time, m.penalty, date, m.scramble, m.comment) + (m.history ? "h" : ""));
                                applied[0]++;
                            } else {
                                state.put(uid, mine.hash);
                            }
                            break;
                        }
                        case INSERT: {
                            Remote m = (Remote) op.remote.payload;
                            Solve s = new Solve(m.time, m.puzzle, m.category, m.date, m.scramble, m.penalty, m.comment, m.history);
                            s.setUid(uid);
                            db.addSolve(s);
                            state.put(uid, hashOf(m.puzzle, m.category, m.time, m.penalty, m.date, m.scramble, m.comment) + (m.history ? "h" : ""));
                            applied[0]++;
                            break;
                        }
                    }
                } catch (Exception ignored) {
                    // one bad row from the server must not stop the others
                }
            }
        });
        // a deletion for a solve that is not here any more still means "forget it"
        for (SyncReconciler.Remote r : remotes) if (r.deleted) state.remove(r.uid);
        return applied[0];
    }

    private static void post(final Callback cb, final boolean ok, final String msg) {
        if (cb != null) MAIN.post(() -> cb.done(ok, msg));
    }

    // ------------------------------------------------------------------ automatic sync

    private static final long MIN_GAP_OPEN = 30 * 1000L;      // when the app comes to the front
    private static final long AFTER_SOLVE = 1500L;        // a few seconds after a solve changes
    private static final long EVERY = 2 * 60 * 1000L;         // while the app stays open
    private static volatile long suppressUntil = 0;
    private static volatile boolean foreground = false;
    private static boolean watching = false;
    private static int failures = 0;
    private static volatile String lastError = "";

    /** The last problem an automatic sync ran into (empty when the last one worked). */
    public static String getLastError() {
        return lastError;
    }

    private static final Runnable PERIODIC = new Runnable() {
        @Override
        public void run() {
            if (!foreground) return;
            Context c = CubicTimer.getAppContext();
            if (c != null) trySync(c);
            MAIN.postDelayed(this, EVERY);
        }
    };

    private static final long POLL_EVERY = 7 * 1000L;     // while the app is open: "did anything change?"
    private static volatile boolean polling = false;

    /** The live part: a tiny question every few seconds. Only when the answer is yes is a real sync started. */
    private static final Runnable POLL = new Runnable() {
        @Override
        public void run() {
            if (!foreground) return;
            Context c = CubicTimer.getAppContext();
            if (c != null && ready(c) && online(c) && !busy && failures == 0) pollOnce(c);
            MAIN.postDelayed(this, POLL_EVERY);
        }
    };

    private static void pollOnce(final Context c) {
        if (polling) return;
        polling = true;
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("p_code", getCode(c));
                String since = prefs(c).getString(K_SINCE, null);
                body.put("p_since", since == null ? JSONObject.NULL : since);
                body.put("p_settings_at", SettingsSync.lastAt(c));
                JSONObject r = rpcOnce(c, body, "zt_poll");
                if (r.optBoolean("changed", false)) MAIN.post(() -> trySync(c));
            } catch (Exception ignored) {
                // a missed question does not matter, the next one is a few seconds away
            } finally {
                polling = false;
            }
        }).start();
    }

    private static boolean ready(Context c) {
        return configured(c) && !getCode(c).isEmpty();
    }

    /** True when the phone has a working internet connection (or when we cannot tell). */
    private static boolean online(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            android.net.Network n = cm.getActiveNetwork();
            if (n == null) return false;
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            return nc == null || nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    private static boolean netWatching = false;

    /** Syncs again a moment after the internet comes back, so changes made offline are not left waiting. */
    private static synchronized void watchNetwork(final Context c) {
        if (netWatching) return;
        netWatching = true;
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            cm.registerDefaultNetworkCallback(new android.net.ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(android.net.Network network) {
                    MAIN.post(() -> scheduleSoon(c, 2500));
                }
            });
        } catch (Exception ignored) {
            // no network watching on this phone, the timers still work
        }
    }

    /** One quiet round in the background. A failure is tried again later, a little later each time. */
    private static void trySync(final Context c) {
        if (!ready(c)) return;
        if (!online(c)) return;   // offline: the network callback brings us back when it returns
        sync(c, null, (ok, msg) -> {
            if (ok) {
                failures = 0;
                lastError = "";
            } else if (!"Already syncing.".equals(msg)) {
                lastError = msg == null ? "" : msg;
                // a wrong sync code will not fix itself, so do not keep asking
                if (msg != null && msg.contains("refused the sync code")) return;
                failures = Math.min(failures + 1, 5);
                scheduleSoon(c, Math.min(5 * 60 * 1000L, 10 * 1000L * (1L << failures)));
            }
        });
    }

    private static final Runnable SOON = () -> {
        Context c = CubicTimer.getAppContext();
        if (c != null) trySync(c);
    };

    /** Syncs once, after {@code delayMs}. Asking again before then just moves the time (so a burst of solves is one sync). */
    public static void scheduleSoon(Context c, long delayMs) {
        if (!ready(c.getApplicationContext())) return;
        MAIN.removeCallbacks(SOON);
        MAIN.postDelayed(SOON, delayMs);
    }

    /**
     * Starts listening for changes to the solves, so they are sent a few seconds later. Call once when the
     * app starts.
     */
    public static synchronized void watch() {
        if (watching) return;
        watching = true;
        Context app = CubicTimer.getAppContext();
        if (app != null) watchNetwork(app.getApplicationContext());
        TTIntent.registerReceiver(new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context context, android.content.Intent intent) {
                String a = intent == null ? null : intent.getAction();
                if (a == null || System.currentTimeMillis() < suppressUntil) return;
                if (a.equals(TTIntent.ACTION_TIME_ADDED) || a.equals(TTIntent.ACTION_TIMES_MODIFIED)
                        || a.equals(TTIntent.ACTION_TIMES_MOVED_TO_HISTORY) || a.equals(TTIntent.ACTION_COMMENT_ADDED)) {
                    scheduleSoon(context, AFTER_SOLVE);
                }
            }
        }, CATEGORY_TIME_DATA_CHANGES);
    }

    /** Called when the app comes to the front: syncs quietly if a code is set, then every couple of minutes while it stays open. */
    public static void autoSync(Context c) {
        Context app = c.getApplicationContext();
        foreground = true;
        if (!ready(app)) return;
        if (System.currentTimeMillis() - getLast(app) >= MIN_GAP_OPEN) trySync(app);
        MAIN.removeCallbacks(PERIODIC);
        MAIN.postDelayed(PERIODIC, EVERY);
        MAIN.removeCallbacks(POLL);
        MAIN.postDelayed(POLL, 2000L);
    }

    /** Called when the app goes to the background: stops the timer, and sends anything waiting. */
    public static void background(Context c) {
        foreground = false;
        MAIN.removeCallbacks(PERIODIC);
        MAIN.removeCallbacks(POLL);
        Context app = c.getApplicationContext();
        if (ready(app)) {
            MAIN.removeCallbacks(SOON);
            trySync(app);
        }
    }
}
