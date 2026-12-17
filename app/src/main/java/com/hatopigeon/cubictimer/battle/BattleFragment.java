package com.hatopigeon.cubictimer.battle;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.CubicTimer;
import com.hatopigeon.cubictimer.fragment.TimerFragmentMain;
import com.hatopigeon.cubictimer.utils.PuzzleUtils;
import com.hatopigeon.cubictimer.utils.ScrambleGenerator;
import com.hatopigeon.cubictimer.wca.WcaUi;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Battle: race another cuber head to head. One player creates a battle and shares the code, the other
 * joins with it. The host's scramble goes to both players, each solves with their own timer, and the
 * two times are compared. It talks the same protocol as the website's Battle page.
 */
public class BattleFragment extends Fragment implements BattleTransport.Listener {
    private static final int PHASE_ROOM = 0;
    private static final int PHASE_PLAY = 1;

    private static final int ST_IDLE = 0;
    private static final int ST_HOLD = 1;
    private static final int ST_ARMED = 2;
    private static final int ST_RUN = 3;
    private static final int ST_DONE = 4;

    /** Space for the top bar above, and the tab bar below. */
    private static final int TOP_PAD_DP = 80;
    private static final int BOTTOM_PAD_DP = 84;

    private static class Res {
        long ms;
        boolean p2;
        boolean dnf;

        Res(long ms, boolean p2, boolean dnf) {
            this.ms = ms;
            this.p2 = p2;
            this.dnf = dnf;
        }

        long eff() {
            return dnf ? Long.MAX_VALUE : ms + (p2 ? 2000 : 0);
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final String meId = Long.toString(Double.doubleToLongBits(Math.random()), 36);

    private WcaUi ui;
    private ScrollView scroll;
    private LinearLayout content;
    private TextView timeView;

    // ---- match state
    private boolean inMatch = false;
    private BattleTransport tp;
    private String role = "host";
    private String code = "";
    private String myName = "Cuber";
    private String oppName = null;
    private String oppId = null;
    private int rounds = 3;
    private int round = 0;
    private int phase = PHASE_ROOM;
    private String scramble = "";
    private String puzzleType = PuzzleUtils.TYPE_333;
    private String puzzleTitle = "3x3x3";
    private final Map<Integer, Res> mine = new HashMap<>();
    private final Map<Integer, Res> theirs = new HashMap<>();
    private boolean readyMe = false;
    private boolean readyOpp = false;
    private long countdownAt = 0;
    private int st = ST_IDLE;
    private long t0 = 0;
    private long ms = 0;
    private boolean p2 = false;
    private boolean dnf = false;
    private boolean myDone = false;
    private String status = "connecting";
    private String note = "";
    private int joinTries = 0;
    private long lastSeen = 0;
    private boolean offline = false;

    // lobby choices that survive redraws
    private int lobbyRounds = 3;
    private String lobbyName = "";
    private String lobbyCode = "";

    public static BattleFragment newInstance() {
        return new BattleFragment();
    }

    // ------------------------------------------------------------------------------ lifecycle

    @Nullable
    @Override
    public View onCreateView(@NonNull android.view.LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        try {
            return buildView();
        } catch (Throwable t) {
            // the Battle tab must never take the whole app down
            TextView oops = new TextView(requireContext());
            oops.setText("Battle could not start: " + t);
            oops.setPadding(40, 240, 40, 40);
            return oops;
        }
    }

    private View buildView() {
        ui = new WcaUi(requireContext());
        scroll = new ScrollView(requireContext());
        scroll.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setPadding(ui.dp(12), ui.dp(TOP_PAD_DP), ui.dp(12), ui.dp(BOTTOM_PAD_DP));
        content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        myName = savedName();
        lobbyName = myName.equals("Cuber") ? "" : myName;
        draw();
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        main.removeCallbacks(ticker);
        main.postDelayed(ticker, 1000);
    }

    @Override
    public void onPause() {
        super.onPause();
        main.removeCallbacks(ticker);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        main.removeCallbacksAndMessages(null);
        if (inMatch) leave(true);
        timeView = null;
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!isAdded()) return;
            if (inMatch && tp != null) {
                if ("guest".equals(role) && oppName == null) {
                    joinTries++;
                    if (joinTries % 2 == 0) sendJoin();
                }
                JSONObject ping = base("ping");
                tp.send(ping);
                if (phase == PHASE_PLAY && countdownAt > 0 && st == ST_IDLE) draw();
                long now = System.currentTimeMillis();
                if (oppName != null && now - lastSeen > 20000 && !offline) {
                    offline = true;
                    draw();
                } else if (offline && now - lastSeen <= 20000) {
                    offline = false;
                    draw();
                }
            }
            main.postDelayed(this, 1000);
        }
    };

    // ------------------------------------------------------------------------------ helpers

    private String savedName() {
        try {
            String n = PreferenceManager.getDefaultSharedPreferences(requireContext()).getString("ztBattleName", "");
            return n == null || n.trim().isEmpty() ? "Cuber" : n.trim();
        } catch (Exception e) {
            return "Cuber";
        }
    }

    private void saveName(String n) {
        try {
            PreferenceManager.getDefaultSharedPreferences(requireContext()).edit().putString("ztBattleName", n).apply();
        } catch (Exception ignored) {
        }
    }

    private static String fmt(long ms) {
        if (ms == Long.MAX_VALUE) return "DNF";
        double t = (ms / 10) / 100.0;
        if (t >= 60) {
            int m = (int) (t / 60);
            return String.format(Locale.US, "%d:%05.2f", m, t - m * 60);
        }
        return String.format(Locale.US, "%.2f", t);
    }

    private static String fmtRes(Res r) {
        if (r == null) return "";
        return r.dnf ? "DNF" : fmt(r.eff()) + (r.p2 ? " (+2)" : "");
    }

    private int need() {
        return (rounds + 1) / 2;
    }

    /** 1 if I won the round, -1 if the opponent did, 0 for a tie, and 2 while a result is missing. */
    private int winnerOf(int n) {
        Res a = mine.get(n), b = theirs.get(n);
        if (a == null || b == null) return 2;
        long x = a.eff(), y = b.eff();
        if (x == y) return 0;
        return x < y ? 1 : -1;
    }

    private int[] score() {
        int me = 0, opp = 0;
        for (Integer n : mine.keySet()) {
            int w = winnerOf(n);
            if (w == 1) me++;
            else if (w == -1) opp++;
        }
        return new int[]{me, opp};
    }

    private boolean matchOver() {
        int[] s = score();
        return s[0] >= need() || s[1] >= need() || (round >= rounds && winnerOf(round) != 2);
    }

    private JSONObject base(String t) {
        try {
            return new JSONObject().put("t", t).put("from", meId);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private void send(JSONObject o) {
        if (tp != null) tp.send(o);
    }

    private void sendJoin() {
        try {
            send(base("join").put("name", myName));
        } catch (Exception ignored) {
        }
    }

    private void sendRound() {
        try {
            send(base("round").put("n", round).put("scramble", scramble).put("puzzle", puzzleTitle));
        } catch (Exception ignored) {
        }
    }

    private void announce() {
        try {
            send(base("result").put("n", round).put("ms", ms).put("p2", p2).put("dnf", dnf));
        } catch (Exception ignored) {
        }
    }

    private void recordMine() {
        mine.put(round, new Res(ms, p2, dnf));
    }

    // ------------------------------------------------------------------------------ match flow

    private void connect(String r, String c, int n) {
        leave(true);
        role = r;
        code = c;
        rounds = n;
        inMatch = true;
        phase = PHASE_ROOM;
        round = 0;
        mine.clear();
        theirs.clear();
        oppName = null;
        oppId = null;
        note = "";
        status = "connecting";
        joinTries = 0;
        lastSeen = System.currentTimeMillis();
        offline = false;
        myName = lobbyName.trim().isEmpty() ? "Cuber" : lobbyName.trim();
        saveName(myName);
        Fragment parent = getParentFragment();
        if (parent instanceof TimerFragmentMain) {
            String pz = ((TimerFragmentMain) parent).getBattlePuzzle();
            if (pz != null) puzzleType = pz;
        }
        try {
            puzzleTitle = PuzzleUtils.getPuzzleTitle(requireContext(), puzzleType);
        } catch (Exception e) {
            puzzleTitle = puzzleType;
        }
        String url = getString(R.string.sync_supabase_url);
        String key = getString(R.string.sync_supabase_key);
        if (url.trim().isEmpty() || key.trim().isEmpty()) {
            status = "error";
            note = "The battle server is not set up.";
            draw();
            return;
        }
        tp = new BattleTransport(url, key, code, this);
        draw();
    }

    private void leave(boolean silent) {
        if (tp != null) {
            if (!silent) send(base("leave"));
            tp.close();
            tp = null;
        }
        inMatch = false;
        st = ST_IDLE;
        main.removeCallbacks(clockTick);
        if (!silent) draw();
    }

    @Override
    public void onStatus(String s) {
        if (!inMatch || !isAdded()) return;
        status = s;
        if ("open".equals(s) && "guest".equals(role)) sendJoin();
        draw();
    }

    @Override
    public void onMessage(JSONObject m) {
        if (!inMatch || !isAdded() || m == null) return;
        String from = m.optString("from");
        if (meId.equals(from)) return;
        lastSeen = System.currentTimeMillis();
        String t = m.optString("t");
        switch (t) {
            case "join":
                if (!"host".equals(role)) break;
                if (oppId != null && !oppId.equals(from)) {
                    try {
                        send(base("full").put("to", from));
                    } catch (Exception ignored) {
                    }
                    break;
                }
                oppId = from;
                oppName = m.optString("name", "Cuber");
                try {
                    send(base("welcome").put("to", from).put("name", myName).put("rounds", rounds).put("puzzle", puzzleTitle));
                } catch (Exception ignored) {
                }
                if (round > 0) sendRound();
                draw();
                break;
            case "full":
                if (meId.equals(m.optString("to"))) {
                    note = "This battle already has two players.";
                    status = "full";
                    draw();
                }
                break;
            case "welcome":
                if (!"guest".equals(role) || !meId.equals(m.optString("to"))) break;
                oppId = from;
                oppName = m.optString("name", "Cuber");
                rounds = m.optInt("rounds", 3);
                puzzleTitle = m.optString("puzzle", puzzleTitle);
                note = "";
                draw();
                break;
            case "round":
                if (!"guest".equals(role)) break;
                String to = m.optString("to", "");
                if (!to.isEmpty() && !to.equals(meId)) break;
                int n = m.optInt("n", 0);
                String scr = m.optString("scramble", "");
                if (n == round && scr.equals(scramble)) break;
                newRound(n, scr, m.optString("puzzle", puzzleTitle));
                break;
            case "ready":
                if (m.optInt("n", -1) == round) {
                    readyOpp = true;
                    maybeCountdown();
                    draw();
                }
                break;
            case "result":
                int rn = m.optInt("n", -1);
                if (rn == round || theirs.containsKey(rn) || mine.containsKey(rn)) {
                    theirs.put(rn, new Res(m.optLong("ms", 0), m.optBoolean("p2", false), m.optBoolean("dnf", false)));
                    draw();
                } else if ("guest".equals(role)) {
                    send(base("resync"));
                }
                break;
            case "resync":
                if ("host".equals(role) && round > 0) sendRound();
                break;
            case "rematch":
                mine.clear();
                theirs.clear();
                round = 0;
                phase = PHASE_ROOM;
                scramble = "";
                draw();
                break;
            case "leave":
                oppName = null;
                oppId = null;
                note = "Your opponent left the battle.";
                if (phase != PHASE_ROOM) phase = PHASE_ROOM;
                draw();
                break;
            default:
                break;
        }
    }

    private void newRound(int n, String scr, String puzzle) {
        round = n;
        scramble = scr;
        puzzleTitle = puzzle;
        phase = PHASE_PLAY;
        readyMe = false;
        readyOpp = false;
        st = ST_IDLE;
        ms = 0;
        p2 = false;
        dnf = false;
        countdownAt = 0;
        note = "";
        myDone = false;
        draw();
    }

    private void maybeCountdown() {
        if (readyMe && readyOpp && countdownAt == 0 && st == ST_IDLE) {
            countdownAt = System.currentTimeMillis();
            phase = PHASE_PLAY;
        }
    }

    /** The host makes a fresh scramble for the puzzle on the Timer tab and sends the round to the guest. */
    private void hostStartRound() {
        if (!"host".equals(role) || oppName == null) return;
        final int n = round + 1;
        note = "Getting a scramble…";
        draw();
        final String type = puzzleType;
        new Thread(() -> {
            String s;
            try {
                String t = PuzzleUtils.TYPE_333MBLD.equals(type) ? PuzzleUtils.TYPE_333 : type;
                ScrambleGenerator g = new ScrambleGenerator(t);
                if (g.isCsPuzzle()) {
                    s = g.generateCsScramble(CubicTimer.getAppContext());
                } else {
                    s = g.getPuzzle().generateScramble();
                }
                if (s == null) s = "";
            } catch (Throwable e) {
                s = "";
            }
            final String result = s.trim();
            main.post(() -> {
                if (!isAdded() || !inMatch) return;
                if (result.isEmpty()) {
                    note = "Could not make a scramble. Try again.";
                    draw();
                    return;
                }
                newRound(n, result, puzzleTitle);
                sendRound();
            });
        }).start();
    }

    // ------------------------------------------------------------------------------ the timer

    private final Runnable holdArm = () -> {
        if (st == ST_HOLD) {
            st = ST_ARMED;
            draw();
        }
    };

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            if (st == ST_RUN && timeView != null) {
                timeView.setText(fmt(SystemClock.elapsedRealtime() - t0));
                main.postDelayed(this, 30);
            }
        }
    };

    private void padDown() {
        if (!inMatch || phase != PHASE_PLAY) return;
        if (st == ST_RUN) {
            ms = SystemClock.elapsedRealtime() - t0;
            st = ST_DONE;
            myDone = true;
            main.removeCallbacks(clockTick);
            recordMine();
            announce();
            draw();
            return;
        }
        if (st == ST_IDLE && countdownAt > 0 && System.currentTimeMillis() - countdownAt >= 3000 && !myDone) {
            st = ST_HOLD;
            draw();
            main.postDelayed(holdArm, 300);
        }
    }

    private void padUp() {
        if (st == ST_ARMED) {
            st = ST_RUN;
            t0 = SystemClock.elapsedRealtime();
            main.post(clockTick);
            draw();
        } else if (st == ST_HOLD) {
            main.removeCallbacks(holdArm);
            st = ST_IDLE;
            draw();
        }
    }

    // ------------------------------------------------------------------------------ screens

    private LinearLayout.LayoutParams gap() {
        return ui.matchWrap(0, 0, 0, ui.dp(10));
    }

    private TextView button(String label, boolean primary, View.OnClickListener l) {
        TextView t = ui.pill(label, primary);
        t.setOnClickListener(l);
        return t;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void draw() {
        if (content == null || !isAdded()) return;
        timeView = null;
        content.removeAllViews();
        if (!inMatch) {
            drawLobby();
            return;
        }

        LinearLayout top = ui.card(false);
        content.addView(top, gap());
        if ("error".equals(status)) top.addView(warn("Could not reach the battle server. Check your connection and try again."));
        if ("lost".equals(status)) top.addView(warn("Connection lost, trying to reconnect…"));
        if (!note.isEmpty()) top.addView(warn(note));
        if (offline) top.addView(warn("Your opponent seems to be offline."));
        top.addView(scoreBar());

        if (phase == PHASE_ROOM) {
            drawRoom();
            return;
        }
        drawPlay();
    }

    private TextView warn(String s) {
        TextView t = ui.text(s, 13, true, 1f);
        t.setTextColor(0xFFD1404F);
        t.setPadding(0, 0, 0, ui.dp(6));
        return t;
    }

    private View scoreBar() {
        int[] s = score();
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(player(myName, s[0]), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView vs = ui.text(round > 0 ? "Round " + Math.min(round, rounds) + " / " + rounds : "First to " + need(), 12, true, 0.7f);
        vs.setGravity(Gravity.CENTER);
        row.addView(vs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(player(oppName == null ? "…" : oppName, s[1]), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private View player(String name, int wins) {
        LinearLayout p = new LinearLayout(requireContext());
        p.setOrientation(LinearLayout.VERTICAL);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView n = ui.text(name, 13, true, 1f);
        n.setSingleLine(true);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView w = ui.text(String.valueOf(wins), 34, true, 1f);
        p.addView(n);
        p.addView(w);
        return p;
    }

    private void drawLobby() {
        LinearLayout c1 = ui.card(false);
        content.addView(c1, gap());
        c1.addView(ui.text("Battle another cuber", 18, true, 1f));
        TextView sub = ui.text("Both of you get the same scramble. Whoever solves it faster wins the round.", 13, false, 0.75f);
        sub.setPadding(0, ui.dp(4), 0, ui.dp(10));
        c1.addView(sub);
        c1.addView(ui.label("Your name", 12, true));
        final EditText name = ui.input("Your name");
        name.setText(lobbyName);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)});
        c1.addView(name, ui.matchWrap(0, ui.dp(4), 0, 0));
        name.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                lobbyName = s.toString();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });

        LinearLayout c2 = ui.card(false);
        content.addView(c2, gap());
        c2.addView(ui.text("Start a battle", 16, true, 1f));
        TextView sub2 = ui.text("You are the host. The puzzle is the one on your Timer tab.", 13, false, 0.75f);
        sub2.setPadding(0, ui.dp(4), 0, ui.dp(8));
        c2.addView(sub2);
        LinearLayout fm = new LinearLayout(requireContext());
        fm.setOrientation(LinearLayout.HORIZONTAL);
        final int[] opts = {1, 3, 5, 7};
        final String[] labels = {"Single", "Best of 3", "Best of 5", "Best of 7"};
        final TextView[] pills = new TextView[4];
        for (int i = 0; i < 4; i++) {
            final int k = i;
            pills[i] = ui.pill(labels[i], opts[i] == lobbyRounds);
            pills[i].setTextSize(12);
            pills[i].setPadding(ui.dp(8), 0, ui.dp(8), 0);
            pills[i].setOnClickListener(v -> {
                lobbyRounds = opts[k];
                for (int j = 0; j < 4; j++) ui.stylePill(pills[j], opts[j] == lobbyRounds);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(i == 0 ? 0 : ui.dp(4), 0, 0, 0);
            fm.addView(pills[i], lp);
        }
        c2.addView(fm, ui.matchWrap(0, 0, 0, ui.dp(10)));
        c2.addView(button("Create battle", true, v -> {
            String c = newCode();
            connect("host", c, lobbyRounds);
        }), ui.matchWrap(0, 0, 0, 0));

        LinearLayout c3 = ui.card(false);
        content.addView(c3, gap());
        c3.addView(ui.text("Join a battle", 16, true, 1f));
        final EditText codeIn = ui.input("CODE");
        codeIn.setText(lobbyCode);
        codeIn.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        codeIn.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(), new android.text.InputFilter.LengthFilter(5)});
        c3.addView(codeIn, ui.matchWrap(0, ui.dp(8), 0, ui.dp(10)));
        codeIn.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                lobbyCode = s.toString();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });
        c3.addView(button("Join", true, v -> {
            String c = codeIn.getText().toString().trim().toUpperCase(Locale.US);
            if (c.length() < 4) {
                Toast.makeText(requireContext(), "Type the battle code first", Toast.LENGTH_SHORT).show();
                return;
            }
            connect("guest", c, 3);
        }), ui.matchWrap(0, 0, 0, 0));
    }

    private static String newCode() {
        String a = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append(a.charAt((int) (Math.random() * a.length())));
        return sb.toString();
    }

    private String link() {
        return "https://zelcubecodes.github.io/ZTimer/?battle=" + code;
    }

    private void drawRoom() {
        LinearLayout rc = ui.card(false);
        content.addView(rc, gap());
        rc.addView(ui.text("Battle code", 16, true, 1f));
        TextView big = ui.text(code, 38, true, 1f);
        big.setGravity(Gravity.CENTER);
        big.setLetterSpacing(0.2f);
        big.setPadding(0, ui.dp(8), 0, ui.dp(6));
        rc.addView(big, ui.matchWrap(0, 0, 0, 0));
        if ("host".equals(role)) {
            TextView sub = ui.text("Send this code, or the link, to your opponent. It also works in the website.", 13, false, 0.75f);
            sub.setGravity(Gravity.CENTER);
            rc.addView(sub, ui.matchWrap(0, 0, 0, ui.dp(10)));
            rc.addView(button("Share link", false, v -> {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, "Battle me on ZTimer! Code " + code + "  " + link());
                startActivity(Intent.createChooser(i, "Share battle"));
            }), ui.matchWrap(0, 0, 0, ui.dp(8)));
            TextView stat = ui.text(oppName != null ? oppName + " joined." : "Waiting for your opponent…", 14, true, 1f);
            stat.setGravity(Gravity.CENTER);
            rc.addView(stat, ui.matchWrap(0, 0, 0, ui.dp(8)));
            if (oppName != null) {
                rc.addView(button(round > 0 ? "Rematch" : "Start the battle", true, v -> {
                    if (round > 0) {
                        send(base("rematch"));
                        mine.clear();
                        theirs.clear();
                        round = 0;
                    }
                    hostStartRound();
                }), ui.matchWrap(0, 0, 0, 0));
            }
        } else {
            String msg = oppName != null ? "Joined " + oppName + "'s battle. Waiting for the host to start…"
                    : ("full".equals(status) ? "" : (joinTries > 4 ? "No battle found with this code yet. Still trying…" : "Looking for the battle…"));
            TextView stat = ui.text(msg, 14, true, 1f);
            stat.setGravity(Gravity.CENTER);
            rc.addView(stat, ui.matchWrap(0, ui.dp(4), 0, 0));
        }
        content.addView(button("Leave battle", false, v -> leave(false)), gap());
    }

    @SuppressLint("ClickableViewAccessibility")
    private void drawPlay() {
        LinearLayout pc = ui.card(false);
        content.addView(pc, gap());
        pc.addView(ui.text(puzzleTitle + " · scramble", 12, true, 0.8f));
        TextView scr = ui.text(scramble, 19, true, 1f);
        scr.setGravity(Gravity.CENTER);
        scr.setLineSpacing(0, 1.2f);
        scr.setPadding(0, ui.dp(8), 0, ui.dp(4));
        pc.addView(scr);

        LinearLayout pad = ui.card(st == ST_ARMED);
        pad.setGravity(Gravity.CENTER);
        pad.setMinimumHeight(ui.dp(210));
        int padColor = st == ST_HOLD ? 0xFFE0455A : (st == ST_ARMED ? 0xFF2FB35B : 0);
        if (padColor != 0) {
            android.graphics.drawable.GradientDrawable g = ui.rounded(padColor & 0x00FFFFFF | 0x44000000, ui.dp(8));
            g.setStroke(ui.dp(2), padColor);
            pad.setBackground(g);
        }
        timeView = ui.text("", 64, true, 1f);
        timeView.setGravity(Gravity.CENTER);
        timeView.setTextColor(ui.safe);
        TextView msg = ui.text("", 14, false, 0.8f);
        msg.setGravity(Gravity.CENTER);
        msg.setTextColor(ui.safe);
        pad.addView(timeView, ui.matchWrap(0, 0, 0, 0));
        pad.addView(msg, ui.matchWrap(0, ui.dp(4), 0, 0));

        Res r = mine.get(round), o = theirs.get(round);
        boolean both = r != null && o != null;
        long cdLeft = countdownAt > 0 ? 3 - ((System.currentTimeMillis() - countdownAt) / 1000) : 0;
        if (!readyMe) {
            timeView.setText("Ready?");
            msg.setText("Read the scramble, then press Ready");
        } else if (!readyOpp) {
            timeView.setText("Ready");
            msg.setText("Waiting for " + (oppName == null ? "your opponent" : oppName) + "…");
        } else if (st == ST_IDLE && cdLeft > 0) {
            timeView.setText(String.valueOf(cdLeft));
            msg.setText("Get ready");
        } else if (st == ST_IDLE) {
            timeView.setText("0.00");
            msg.setText("Hold the timer, release to start");
        } else if (st == ST_HOLD) {
            timeView.setText("0.00");
            msg.setText("Keep holding…");
        } else if (st == ST_ARMED) {
            timeView.setText("0.00");
            msg.setText("Release!");
        } else if (st == ST_RUN) {
            timeView.setText(fmt(SystemClock.elapsedRealtime() - t0));
            msg.setText("Tap to stop");
        } else {
            timeView.setText(r != null ? fmtRes(r) : fmt(ms));
            msg.setText(both ? "" : "Waiting for " + (oppName == null ? "your opponent" : oppName) + "…");
        }
        pad.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    padDown();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    padUp();
                    return true;
                default:
                    return true;
            }
        });
        content.addView(pad, gap());

        if (!readyMe) {
            content.addView(button("Ready", true, v -> {
                readyMe = true;
                try {
                    send(base("ready").put("n", round));
                } catch (Exception ignored) {
                }
                maybeCountdown();
                draw();
            }), gap());
        }
        if (st == ST_DONE) {
            LinearLayout act = new LinearLayout(requireContext());
            act.setOrientation(LinearLayout.HORIZONTAL);
            TextView b1 = button(p2 ? "+2 on" : "+2", p2, v -> {
                p2 = !p2;
                recordMine();
                announce();
                draw();
            });
            TextView b2 = button(dnf ? "DNF on" : "DNF", dnf, v -> {
                dnf = !dnf;
                recordMine();
                announce();
                draw();
            });
            LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            l1.setMargins(0, 0, ui.dp(4), 0);
            LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            l2.setMargins(ui.dp(4), 0, 0, 0);
            act.addView(b1, l1);
            act.addView(b2, l2);
            content.addView(act, gap());
        }

        if (both) {
            LinearLayout res = ui.card(true);
            content.addView(res, gap());
            res.addView(resLine(myName, fmtRes(r)));
            res.addView(resLine(oppName == null ? "Opponent" : oppName, fmtRes(o)));
            int w = winnerOf(round);
            TextView verdict = ui.text(w == 1 ? "You won this round!" : w == -1 ? (oppName == null ? "Your opponent" : oppName) + " won this round." : "This round is a tie.", 18, true, 1f);
            verdict.setGravity(Gravity.CENTER);
            verdict.setTextColor(w == 1 ? 0xFF2FB35B : w == -1 ? 0xFFE0455A : ui.safe);
            verdict.setPadding(0, ui.dp(8), 0, ui.dp(6));
            res.addView(verdict, ui.matchWrap(0, 0, 0, 0));
            if (matchOver()) {
                int[] s = score();
                TextView fin = ui.text(s[0] > s[1] ? "You won the battle " + s[0] + "–" + s[1]
                        : s[0] < s[1] ? (oppName == null ? "Your opponent" : oppName) + " won the battle " + s[1] + "–" + s[0]
                        : "The battle ends in a tie", 18, true, 1f);
                fin.setGravity(Gravity.CENTER);
                fin.setTextColor(s[0] > s[1] ? 0xFF2FB35B : s[0] < s[1] ? 0xFFE0455A : ui.safe);
                res.addView(fin, ui.matchWrap(0, 0, 0, ui.dp(8)));
                if ("host".equals(role)) {
                    res.addView(button("Rematch", true, v -> {
                        send(base("rematch"));
                        mine.clear();
                        theirs.clear();
                        round = 0;
                        hostStartRound();
                    }), ui.matchWrap(0, 0, 0, 0));
                } else {
                    res.addView(ui.text("The host can start a rematch.", 13, false, 0.75f));
                }
            } else if ("host".equals(role)) {
                res.addView(button("Next round", true, v -> hostStartRound()), ui.matchWrap(0, 0, 0, 0));
            } else {
                res.addView(ui.text("Waiting for the host to start the next round…", 13, false, 0.75f));
            }
        }
        content.addView(button("Leave battle", false, v -> leave(false)), gap());
    }

    private View resLine(String who, String value) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, ui.dp(3), 0, ui.dp(3));
        TextView a = ui.text(who, 17, false, 1f);
        TextView b = ui.text(value, 17, true, 1f);
        row.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(b);
        return row;
    }
}
