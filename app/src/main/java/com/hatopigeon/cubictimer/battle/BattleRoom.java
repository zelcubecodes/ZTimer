package com.hatopigeon.cubictimer.battle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The brain of a Battle room, like the rooms in csTimer. Everybody who joins the same room code gets the
 * same scramble and solves it on their own timer. Times show up for everyone. When everybody has finished
 * (or somebody taps "Next scramble") the room moves on. There are no formats and no host.
 * <p>
 * This class knows nothing about Android or the network: messages go out through {@link Out} and come in
 * through {@link #onMessage}. It speaks exactly the protocol of ztimer-battle.js on the website, so phones and
 * browsers can share a room. Messages are plain maps (strings, numbers, lists, maps).
 */
public class BattleRoom {
    public interface Out {
        void send(Map<String, Object> message);
    }

    public interface ScrambleDone {
        void done(String scramble);
    }

    public interface Gen {
        /** Makes a scramble for the puzzle key and calls back (on the same thread that owns the room). */
        void make(String puzzleKey, ScrambleDone cb);
    }

    public interface Clock {
        long now();
    }

    public interface Listener {
        void changed();
    }

    /** {title, key}. The keys are the same on the website. */
    public static final String[][] PUZZLES = {
            {"3x3x3", "333"}, {"2x2x2", "222"}, {"4x4x4", "444"}, {"5x5x5", "555"}, {"6x6x6", "666"}, {"7x7x7", "777"},
            {"Megaminx", "mega"}, {"Pyraminx", "pyra"}, {"Skewb", "skewb"}, {"Clock", "clock"}, {"Square-1", "sq1"},
            {"3x3x3 one-handed", "333oh"}, {"3x3x3 blindfolded", "333bld"}, {"4x4x4 blindfolded", "444bld"},
            {"5x5x5 blindfolded", "555bld"}, {"FTO", "fto"}
    };

    public static String titleOf(String key) {
        for (String[] p : PUZZLES) if (p[1].equals(key)) return p[0];
        return key;
    }

    public static boolean knownPuzzle(String key) {
        for (String[] p : PUZZLES) if (p[1].equals(key)) return true;
        return false;
    }

    public static boolean validCode(String c) {
        return c != null && c.matches("[0-9a-zA-Z]{3,20}");
    }

    public static final long HOLD_MS = 500;
    static final long PRESENT_MS = 15000;
    static final long AWAY_MS = 60000;
    static final long PING_MS = 4000;
    static final long HELLO_MS = 1500;
    static final long START_MS = 2500;
    /** A creator listens this long for an existing room with the same code before starting a new one. */
    static final long CREATE_WAIT_MS = 1000;
    static final long AUTO_MS = 3000;
    static final long ADOPT_MS = 1500;
    static final int KEEP = 60;

    public static class Res {
        public long ms;
        public int p2;
        public int dnf;

        Res(long ms, int p2, int dnf) {
            this.ms = ms;
            this.p2 = p2;
            this.dnf = dnf;
        }

        public long eff() {
            return dnf != 0 ? Long.MAX_VALUE : ms + (p2 != 0 ? 2000 : 0);
        }

        public String text() {
            return dnf != 0 ? "DNF" : fmt(eff()) + (p2 != 0 ? " (+2)" : "");
        }
    }

    public static class Round {
        public int n;
        public String sc;
        public String pz;
        public final Map<String, Res> res = new HashMap<>();
    }

    public static class Cur {
        public int n;
        public String sc;
        public String pz;
        public String by;
    }

    /** My own timer state. */
    public static class My {
        public int n;
        public String sc = "";
        public String st = "idle"; // idle, inspect, hold, armed, run, done
        /** The hold started from the inspection, so letting go too early goes back to the inspection. */
        public boolean insp;
        public long t0;
        public long holdAt;
        public long ms;
        public int p2;
        public int dnf;
        public long doneAt;
    }

    private static class Player {
        String st = "ready";
        long seen;
    }

    public static class Row {
        public String id;
        public String name;
        public boolean me;
        public boolean away;
        public int wins;
        public boolean host;
        public String st;
        public Res res;
        public Res last;
    }

    public static class HistLine {
        public int n;
        public String sc = "";
        public String pz = "";
        public List<HistEntry> list = new ArrayList<>();
    }

    public static class HistEntry {
        public String id;
        public String name;
        public boolean me;
        public Res res;
    }

    // ---------------------------------------------------------------- state

    public final String code;
    public final String id;
    public final String name;
    public final String startPuzzle;
    /** I made this room (I am the host unless I leave). */
    public final boolean creator;
    /** The id of the host as far as I know. */
    public String hostId = "";
    /** A joiner found nobody in the room: there is no such room. */
    public boolean missing = false;
    /** I tried to create a room whose code is already in use by another room. */
    public boolean taken = false;

    /** "connecting", "open", "lost" or "error". */
    public String link = "connecting";
    public String note = "";
    public Cur cur = null;
    public My my = new My();
    public final Map<Integer, Round> rounds = new HashMap<>();
    public long autoAt = 0;

    private final Map<String, Player> players = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    private final Out out;
    private final Gen gen;
    private final Clock clock;
    private final Listener listener;
    private boolean closed = false;
    private boolean proposing = false;
    private long openedAt, lastPing, lastHello, lastResync;

    public BattleRoom(String code, String id, String name, String puzzleKey, boolean host, Out out, Gen gen, Clock clock, Listener listener) {
        this.code = code;
        this.creator = host;
        if (host) this.hostId = id;
        this.id = id;
        String n = name == null || name.trim().isEmpty() ? "Cuber" : name.trim();
        this.name = n.length() > 16 ? n.substring(0, 16) : n;
        this.startPuzzle = knownPuzzle(puzzleKey) ? puzzleKey : "333";
        this.out = out;
        this.gen = gen;
        this.clock = clock;
        this.listener = listener;
        names.put(id, this.name);
    }

    // ---------------------------------------------------------------- helpers

    public static String fmt(long ms) {
        if (ms == Long.MAX_VALUE) return "DNF";
        double t = (ms / 10) / 100.0;
        if (t >= 60) {
            int m = (int) (t / 60);
            return String.format(java.util.Locale.US, "%d:%05.2f", m, t - m * 60);
        }
        return String.format(java.util.Locale.US, "%.2f", t);
    }

    private static String str(Object o) {
        return o instanceof String ? (String) o : "";
    }

    private static double num(Object o) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof Boolean) return ((Boolean) o) ? 1 : 0;
        try {
            return o == null ? 0 : Double.parseDouble(o.toString());
        } catch (Exception e) {
            return 0;
        }
    }

    private static int inum(Object o) {
        double d = num(o);
        return Double.isNaN(d) || Double.isInfinite(d) ? 0 : (int) Math.floor(d);
    }

    private void changed() {
        if (listener != null) listener.changed();
    }

    private void send(Map<String, Object> m) {
        m.put("v", 2);
        m.put("from", id);
        m.put("name", name);
        if (out != null && "open".equals(link)) {
            try {
                out.send(m);
            } catch (Exception ignored) {
            }
        }
    }

    private Map<String, Object> msg(String t) {
        Map<String, Object> m = new HashMap<>();
        m.put("t", t);
        return m;
    }

    public String myStat() {
        switch (my.st) {
            case "run":
                return "solving";
            case "done":
                return "solved";
            case "inspect":
                return "inspect";
            case "hold":
            case "armed":
                return my.insp ? "inspect" : "ready"; // holding the timer without inspection is not inspecting
            default:
                return "ready";
        }
    }

    private void pushStat() {
        Map<String, Object> m = msg("stat");
        m.put("st", myStat());
        send(m);
    }

    private void sendHello() {
        lastHello = clock.now();
        send(msg("hello"));
    }

    private static boolean validStat(String s) {
        return "ready".equals(s) || "inspect".equals(s) || "solving".equals(s) || "solved".equals(s);
    }

    // ---------------------------------------------------------------- the connection

    /** Why the connection is not working, when it is not: shown on the screen so the cause can be seen. */
    public String linkDetail = "";

    public void onLink(String st) {
        onLink(st, "");
    }

    public void onLink(String st, String detail) {
        if (closed) return;
        link = st;
        linkDetail = detail == null ? "" : detail;
        if ("open".equals(st)) {
            openedAt = clock.now();
            lastPing = openedAt;
            sendHello();
            if (cur != null && my.n == cur.n && "done".equals(my.st)) setMyRes();
        }
        changed();
    }

    // ---------------------------------------------------------------- who is here

    public List<String> presentIds() {
        long t = clock.now();
        List<String> ids = new ArrayList<>();
        ids.add(id);
        for (Map.Entry<String, Player> e : players.entrySet()) {
            if (t - e.getValue().seen <= PRESENT_MS) ids.add(e.getKey());
        }
        Collections.sort(ids);
        return ids;
    }

    public String nameOf(String pid) {
        String n = names.get(pid);
        return n == null ? "Cuber" : n;
    }

    public boolean allDone() {
        if (cur == null) return false;
        Round r = rounds.get(cur.n);
        for (String pid : presentIds()) {
            if (r == null || !r.res.containsKey(pid)) return false;
        }
        return true;
    }

    /** The host made the room. If the host is gone, the lowest id still here takes over. */
    public String hostNow() {
        List<String> ids = presentIds();
        return !hostId.isEmpty() && ids.contains(hostId) ? hostId : ids.get(0);
    }

    public boolean isHost() {
        return hostNow().equals(id);
    }

    public int waitingFor() {
        if (cur == null) return 0;
        Round r = rounds.get(cur.n);
        int k = 0;
        for (String pid : presentIds()) if (r == null || !r.res.containsKey(pid)) k++;
        return k;
    }

    public Res myResult() {
        if (cur == null) return null;
        Round r = rounds.get(cur.n);
        return r == null ? null : r.res.get(id);
    }

    // ---------------------------------------------------------------- rounds

    private Round addRound(int n, String sc, String pz) {
        Round r = rounds.get(n);
        if (r == null || !r.sc.equals(sc)) {
            r = new Round();
            r.n = n;
            r.sc = sc;
            r.pz = pz;
            rounds.put(n, r);
        }
        return r;
    }

    private void prune() {
        if (cur == null) return;
        List<Integer> drop = new ArrayList<>();
        for (Integer k : rounds.keySet()) if (k < cur.n - KEEP) drop.add(k);
        for (Integer k : drop) rounds.remove(k);
    }

    private void setCur(int n, String sc, String pz, String by) {
        Cur c = new Cur();
        c.n = n;
        c.sc = sc;
        c.pz = pz;
        c.by = by;
        cur = c;
        missing = false;
        addRound(n, sc, pz);
        autoAt = 0;
        note = "";
        prune();
        syncMy();
        changed();
    }

    private void syncMy() {
        if (cur == null) return;
        if (my.n == cur.n && my.sc.equals(cur.sc)) return;
        if ("run".equals(my.st)) return; // finish this solve first
        if ("done".equals(my.st) && clock.now() - my.doneAt < ADOPT_MS) return; // let me see my time
        my = new My();
        my.n = cur.n;
        my.sc = cur.sc;
        pushStat();
    }

    private void adoptScr(int n, String sc, String pzIn, String by, String host) {
        if (n < 1 || sc == null || sc.isEmpty() || sc.length() > 5000) return;
        String pz = knownPuzzle(pzIn) ? pzIn : "333";
        if (cur == null || n > cur.n) {
            if (hostId.isEmpty() && host != null && !host.isEmpty()) hostId = host;
            setCur(n, sc, pz, by);
            return;
        }
        if (n == cur.n) {
            if (sc.equals(cur.sc)) {
                if (by.compareTo(cur.by) < 0) cur.by = by;
                return;
            }
            // two people started the same round at the same moment: the lower id wins, if I have not started yet
            if (by.compareTo(cur.by) < 0 && (my.n != n || "idle".equals(my.st))) {
                rounds.remove(n);
                my = new My();
                if (host != null && !host.isEmpty()) hostId = host;
                setCur(n, sc, pz, by);
            }
        }
    }

    private void propose(final int n, String pzOver) {
        if (proposing) return;
        proposing = true;
        note = "Getting a scramble…";
        changed();
        final String pz = knownPuzzle(pzOver) ? pzOver : (cur != null ? cur.pz : startPuzzle);
        gen.make(pz, sc -> {
            proposing = false;
            note = "";
            if (closed) return;
            if (sc == null || sc.trim().isEmpty()) {
                note = "Could not make a scramble. Try again.";
                changed();
                return;
            }
            if (cur != null && cur.n >= n) { // somebody else was faster
                changed();
                return;
            }
            if (hostId.isEmpty()) hostId = id;
            Map<String, Object> m = msg("scr");
            m.put("n", n);
            m.put("sc", sc.trim());
            m.put("pz", pz);
            m.put("host", hostId);
            send(m);
            setCur(n, sc.trim(), pz, id);
        });
    }

    /** The host can always move on; everybody else only once the whole room is done (the room does it by itself anyway). */
    public boolean canNext() {
        return cur != null && my.n == cur.n && "done".equals(my.st) && (isHost() || allDone());
    }

    public boolean next() {
        if (!canNext()) return false;
        my.doneAt = 0;
        propose(cur.n + 1, null);
        return true;
    }

    /** The host changes the puzzle: the room gets a new scramble of that puzzle right away. */
    public boolean changePuzzle(String pz) {
        if (cur == null || !isHost() || !knownPuzzle(pz) || "run".equals(my.st) || proposing) return false;
        my.doneAt = 0;
        propose(cur.n + 1, pz);
        return true;
    }

    /** A time typed in by hand (input method "Typing"). */
    public boolean enter(long ms) {
        if (!"idle".equals(my.st) || cur == null || my.n != cur.n || ms <= 0) return false;
        my.t0 = 0;
        finish(ms);
        return true;
    }

    // ---------------------------------------------------------------- results

    private void setMyRes() {
        Round r = rounds.get(my.n);
        if (r == null || !r.sc.equals(my.sc)) return;
        r.res.put(id, new Res(my.ms, my.p2, my.dnf));
        Map<String, Object> m = msg("res");
        m.put("n", my.n);
        m.put("sc", my.sc);
        m.put("ms", my.ms);
        m.put("p2", my.p2);
        m.put("dnf", my.dnf);
        send(m);
        changed();
    }

    private Res readRes(Object o) {
        double ms, p2, dnf;
        if (o instanceof List) {
            List<?> l = (List<?>) o;
            if (l.size() < 3) return null;
            ms = num(l.get(0));
            p2 = num(l.get(1));
            dnf = num(l.get(2));
        } else if (o instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) o;
            ms = num(m.get("ms"));
            p2 = num(m.get("p2"));
            dnf = num(m.get("dnf"));
        } else {
            return null;
        }
        if (Double.isNaN(ms) || ms < 0 || ms > 86400000d) return null;
        return new Res(Math.round(ms), p2 != 0 ? 1 : 0, dnf != 0 ? 1 : 0);
    }

    // ---------------------------------------------------------------- messages from the others

    private void resync() {
        long t = clock.now();
        if (t - lastResync > 3000) {
            lastResync = t;
            sendHello();
        }
    }

    private List<Object> histOut() {
        List<Integer> ns = new ArrayList<>(rounds.keySet());
        Collections.sort(ns, Collections.reverseOrder());
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < ns.size() && i < KEEP; i++) {
            Round r = rounds.get(ns.get(i));
            Map<String, Object> h = new HashMap<>();
            h.put("n", r.n);
            h.put("sc", r.sc);
            h.put("pz", r.pz);
            Map<String, Object> res = new HashMap<>();
            for (Map.Entry<String, Res> e : r.res.entrySet()) {
                List<Object> a = new ArrayList<>();
                a.add(e.getValue().ms);
                a.add(e.getValue().p2);
                a.add(e.getValue().dnf);
                res.put(e.getKey(), a);
            }
            h.put("res", res);
            out.add(h);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public void onMessage(Map<String, Object> m) {
        if (closed || m == null || inum(m.get("v")) != 2) return;
        String from = str(m.get("from"));
        if (from.isEmpty() || from.equals(id)) return;
        Player p = players.get(from);
        if (p == null) {
            p = new Player();
            players.put(from, p);
        }
        p.seen = clock.now();
        String nm = str(m.get("name"));
        if (!nm.isEmpty()) names.put(from, nm.length() > 16 ? nm.substring(0, 16) : nm);
        String t = str(m.get("t"));
        switch (t) {
            case "hello": {
                p.st = "ready";
                Map<String, Object> s = msg("state");
                s.put("to", from);
                s.put("host", hostId);
                if (cur != null) {
                    Map<String, Object> c = new HashMap<>();
                    c.put("n", cur.n);
                    c.put("sc", cur.sc);
                    c.put("pz", cur.pz);
                    c.put("by", cur.by);
                    s.put("cur", c);
                }
                s.put("hist", histOut());
                s.put("names", new HashMap<String, Object>(names));
                send(s);
                break;
            }
            case "state": {
                if (!id.equals(str(m.get("to")))) break;
                Object nmap = m.get("names");
                if (nmap instanceof Map) {
                    for (Map.Entry<?, ?> e : ((Map<?, ?>) nmap).entrySet()) {
                        String k = String.valueOf(e.getKey());
                        if (!k.equals(id) && e.getValue() instanceof String) {
                            String v = (String) e.getValue();
                            names.put(k, v.length() > 16 ? v.substring(0, 16) : v);
                        }
                    }
                }
                String hostIn = str(m.get("host"));
                if (hostId.isEmpty() && !hostIn.isEmpty()) hostId = hostIn;
                if (creator && cur == null && !proposing && m.get("cur") instanceof Map) {
                    taken = true; // somebody is already running a room with this code
                    changed();
                    break;
                }
                Object co = m.get("cur");
                if (co instanceof Map) {
                    Map<String, Object> c = (Map<String, Object>) co;
                    String by = str(c.get("by"));
                    adoptScr(inum(c.get("n")), str(c.get("sc")), str(c.get("pz")), by.isEmpty() ? from : by, hostIn);
                }
                Object ho = m.get("hist");
                if (ho instanceof List) {
                    for (Object x : (List<?>) ho) {
                        if (!(x instanceof Map)) continue;
                        Map<String, Object> h = (Map<String, Object>) x;
                        int n = inum(h.get("n"));
                        String sc = str(h.get("sc"));
                        if (n < 1 || sc.isEmpty() || sc.length() > 5000) continue;
                        if (cur != null && n < cur.n - KEEP) continue;
                        Round r = rounds.get(n);
                        if (r == null) {
                            r = new Round();
                            r.n = n;
                            r.sc = sc;
                            r.pz = knownPuzzle(str(h.get("pz"))) ? str(h.get("pz")) : "333";
                            rounds.put(n, r);
                        }
                        if (!r.sc.equals(sc) || !(h.get("res") instanceof Map)) continue;
                        for (Map.Entry<?, ?> e : ((Map<?, ?>) h.get("res")).entrySet()) {
                            String k = String.valueOf(e.getKey());
                            if (k.equals(id)) continue;
                            Res rr = readRes(e.getValue());
                            if (rr != null) r.res.put(k, rr);
                        }
                    }
                }
                changed();
                break;
            }
            case "scr":
                adoptScr(inum(m.get("n")), str(m.get("sc")), str(m.get("pz")), from, str(m.get("host")));
                break;
            case "res": {
                int n = inum(m.get("n"));
                Res x = readRes(m);
                p.st = "solved";
                if (n < 1 || str(m.get("sc")).isEmpty() || x == null) break;
                if (cur == null || n > cur.n) {
                    resync();
                    break;
                }
                Round r = rounds.get(n);
                if (r == null || !r.sc.equals(str(m.get("sc")))) break;
                r.res.put(from, x);
                changed();
                break;
            }
            case "clr": {
                Round cr = rounds.get(inum(m.get("n")));
                p.st = "ready";
                if (cr != null && cr.sc.equals(str(m.get("sc")))) cr.res.remove(from);
                changed();
                break;
            }
            case "stat":
                if (validStat(str(m.get("st")))) p.st = str(m.get("st"));
                changed();
                break;
            case "ping":
                if (validStat(str(m.get("st")))) p.st = str(m.get("st"));
                if (inum(m.get("n")) > (cur != null ? cur.n : 0)) resync();
                break;
            case "bye":
                players.remove(from);
                changed();
                break;
            default:
                break;
        }
    }

    // ---------------------------------------------------------------- my timer (times come in from the screen)

    /** Returns "stop", "hold" or "". */
    public String pressDown(long t) {
        if ("run".equals(my.st)) {
            finish(t);
            return "stop";
        }
        if (("idle".equals(my.st) || "inspect".equals(my.st)) && cur != null && my.n == cur.n) {
            my.insp = "inspect".equals(my.st);
            my.st = "hold";
            my.holdAt = t;
            pushStat();
            changed();
            return "hold";
        }
        return "";
    }

    public boolean arm(long t) {
        if ("hold".equals(my.st) && t - my.holdAt >= HOLD_MS - 5) {
            my.st = "armed";
            changed();
            return true;
        }
        return false;
    }

    /** Returns "run", "cancel" or "". */
    public String release(long t) {
        if ("armed".equals(my.st)) {
            my.st = "run";
            my.t0 = t;
            pushStat();
            changed();
            return "run";
        }
        if ("hold".equals(my.st)) {
            my.st = my.insp ? "inspect" : "idle";
            pushStat();
            changed();
            return "cancel";
        }
        return "";
    }

    // ---- inspection (the same 15 seconds as on the Timer) and external timers (Bluetooth timer, Stackmat)

    /** The inspection starts: the others see "Getting ready". */
    public boolean startInspection() {
        if (!"idle".equals(my.st) || cur == null || my.n != cur.n) return false;
        my.st = "inspect";
        pushStat();
        changed();
        return true;
    }

    /** Went over the inspection time by more than two seconds: a DNF without solving. */
    public boolean inspectionDnf() {
        if (!"inspect".equals(my.st) && !"hold".equals(my.st) && !"armed".equals(my.st)) return false;
        my.ms = 0;
        my.dnf = 1;
        my.p2 = 0;
        my.st = "done";
        my.doneAt = clock.now();
        pushStat();
        setMyRes();
        changed();
        return true;
    }

    /** Sets the +2 from going over the inspection time (while solving or after). */
    public void setInspectionPlusTwo(boolean on) {
        if (!"run".equals(my.st) && !"done".equals(my.st)) return;
        my.p2 = on ? 1 : 0;
        my.dnf = 0;
        if ("done".equals(my.st)) setMyRes();
    }

    /** "Redo": throw my time away and solve this scramble again. The others see it cleared. */
    public boolean redo() {
        if (!"done".equals(my.st) || cur == null || my.n != cur.n) return false;
        Round r = rounds.get(my.n);
        if (r != null && r.sc.equals(my.sc)) r.res.remove(id);
        int n = my.n;
        String sc = my.sc;
        my = new My();
        my.n = n;
        my.sc = sc;
        autoAt = 0;
        Map<String, Object> m = msg("clr");
        m.put("n", n);
        m.put("sc", sc);
        send(m);
        pushStat();
        changed();
        return true;
    }

    /** Hands on the pads of an external timer. */
    public boolean extHold() {
        if ((!"idle".equals(my.st) && !"inspect".equals(my.st)) || cur == null || my.n != cur.n) return false;
        my.insp = "inspect".equals(my.st);
        my.st = "hold";
        pushStat();
        changed();
        return true;
    }

    /** The external timer says it is ready (green). */
    public boolean extReady() {
        if (!"hold".equals(my.st)) return false;
        my.st = "armed";
        changed();
        return true;
    }

    /** The external timer started. */
    public boolean extStart(long t) {
        if (cur == null || my.n != cur.n || "run".equals(my.st) || "done".equals(my.st)) return false;
        my.st = "run";
        my.t0 = t;
        pushStat();
        changed();
        return true;
    }

    /** The external timer stopped with this exact time. */
    public boolean stopAt(long ms) {
        if (!"run".equals(my.st)) return false;
        my.t0 = 0;
        finish(ms);
        return true;
    }

    /** Hands taken off, or a reset: back to waiting (a running solve is dropped). */
    public boolean extCancel() {
        if ("hold".equals(my.st) || "armed".equals(my.st)) {
            my.st = my.insp ? "inspect" : "idle";
        } else if ("run".equals(my.st)) {
            my.st = "idle";
        } else {
            return false;
        }
        pushStat();
        changed();
        return true;
    }

    private void finish(long t) {
        my.ms = Math.max(0, t - my.t0);
        my.st = "done";
        my.doneAt = clock.now();
        pushStat();
        setMyRes();
        changed();
    }

    /** kind is "p2" or "dnf". */
    public void penalty(String kind) {
        if (!"done".equals(my.st)) return;
        if ("p2".equals(kind)) {
            my.p2 = my.p2 != 0 ? 0 : 1;
            my.dnf = 0;
        } else {
            my.dnf = my.dnf != 0 ? 0 : 1;
            my.p2 = 0;
        }
        setMyRes();
    }

    // ---------------------------------------------------------------- what the screen shows

    private Map<String, Integer> winsMap() {
        Map<String, Integer> w = new HashMap<>();
        boolean open = allDone();
        for (Round r : rounds.values()) {
            if (cur == null || !(r.n < cur.n || (r.n == cur.n && open))) continue;
            if (r.res.size() < 2) continue;
            long best = Long.MAX_VALUE;
            String who = null;
            int ties = 0;
            for (Map.Entry<String, Res> e : r.res.entrySet()) {
                long x = e.getValue().eff();
                if (x < best) {
                    best = x;
                    who = e.getKey();
                    ties = 1;
                } else if (x == best && x != Long.MAX_VALUE) {
                    ties++;
                }
            }
            if (who != null && best != Long.MAX_VALUE && ties == 1) {
                Integer old = w.get(who);
                w.put(who, old == null ? 1 : old + 1);
            }
        }
        return w;
    }

    public List<Row> standings() {
        long t = clock.now();
        Map<String, Integer> wins = winsMap();
        List<String> ids = new ArrayList<>();
        ids.add(id);
        ids.addAll(players.keySet());
        Round curRound = cur == null ? null : rounds.get(cur.n);
        final List<Row> rows = new ArrayList<>();
        for (String pid : ids) {
            boolean me = pid.equals(id);
            Player p = players.get(pid);
            boolean away = !me && p != null && t - p.seen > PRESENT_MS;
            Res res = curRound == null ? null : curRound.res.get(pid);
            Res last = null;
            if (res == null && cur != null) {
                for (int n = cur.n - 1; n >= Math.max(1, cur.n - KEEP) && last == null; n--) {
                    Round rr = rounds.get(n);
                    if (rr != null && rr.res.containsKey(pid)) last = rr.res.get(pid);
                }
            }
            Row row = new Row();
            row.id = pid;
            row.name = nameOf(pid);
            row.me = me;
            row.host = pid.equals(hostNow());
            row.away = away;
            Integer wv = wins.get(pid);
            row.wins = wv == null ? 0 : wv;
            String st = me ? myStat() : (p == null ? "ready" : p.st);
            if (res != null) st = "solved";
            row.st = away ? "away" : st;
            row.res = res;
            row.last = last;
            rows.add(row);
        }
        Collections.sort(rows, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                if (a.away != b.away) return a.away ? 1 : -1;
                if (b.wins != a.wins) return b.wins - a.wins;
                long ea = a.res == null ? Long.MAX_VALUE : a.res.eff();
                long eb = b.res == null ? Long.MAX_VALUE : b.res.eff();
                if (a.res != null && b.res == null) return -1;
                if (a.res == null && b.res != null) return 1;
                if (ea != eb) return ea < eb ? -1 : 1;
                return a.name.compareTo(b.name);
            }
        });
        return rows;
    }

    public List<HistLine> history(int limit) {
        List<HistLine> out = new ArrayList<>();
        if (cur == null) return out;
        for (int n = cur.n - 1; n >= 1 && out.size() < limit; n--) {
            Round r = rounds.get(n);
            if (r == null || r.res.isEmpty()) continue;
            HistLine h = new HistLine();
            h.n = n;
            h.sc = r.sc == null ? "" : r.sc;
            h.pz = r.pz == null ? "" : r.pz;
            for (Map.Entry<String, Res> e : r.res.entrySet()) {
                HistEntry he = new HistEntry();
                he.id = e.getKey();
                he.name = nameOf(e.getKey());
                he.me = e.getKey().equals(id);
                he.res = e.getValue();
                h.list.add(he);
            }
            Collections.sort(h.list, new Comparator<HistEntry>() {
                @Override
                public int compare(HistEntry a, HistEntry b) {
                    long x = a.res.eff(), y = b.res.eff();
                    if (x != y) return x < y ? -1 : 1;
                    return a.name.compareTo(b.name);
                }
            });
            out.add(h);
        }
        return out;
    }

    /** Seconds until the room moves on by itself, or 0. */
    public int autoIn() {
        if (autoAt == 0) return 0;
        return (int) Math.max(1, Math.ceil((autoAt - clock.now()) / 1000.0));
    }

    // ---------------------------------------------------------------- the clock: call once a second

    public void tick() {
        if (closed) return;
        long t = clock.now();
        List<String> gone = new ArrayList<>();
        for (Map.Entry<String, Player> e : players.entrySet()) if (t - e.getValue().seen > AWAY_MS) gone.add(e.getKey());
        for (String g : gone) players.remove(g);
        if ("open".equals(link)) {
            if (t - lastPing >= PING_MS) {
                lastPing = t;
                Map<String, Object> m = msg("ping");
                m.put("st", myStat());
                m.put("n", cur == null ? 0 : cur.n);
                send(m);
            }
            if (cur == null) {
                if (creator) {
                    if (!taken && t - openedAt >= CREATE_WAIT_MS) propose(1, null); // I made this room: I start it, unless the code is taken
                } else {
                    if (t - lastHello >= HELLO_MS) sendHello();
                    if (t - openedAt >= START_MS && !missing) { missing = true; changed(); } // nobody answered: no such room
                }
            }
        }
        syncMy();
        List<String> ids = presentIds();
        if (cur != null && my.n == cur.n && "done".equals(my.st) && ids.size() >= 2 && allDone()) {
            // everybody sees the countdown; only the host starts the next scramble
            if (autoAt == 0) {
                autoAt = t + AUTO_MS;
            } else if (t >= autoAt && isHost()) {
                autoAt = 0;
                next();
            }
        } else {
            autoAt = 0;
        }
        changed();
    }

    /** Tells the others I am leaving. */
    public void close() {
        if (closed) return;
        send(msg("bye"));
        closed = true;
    }
}
