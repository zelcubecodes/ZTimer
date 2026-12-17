package com.hatopigeon.cubictimer.battle;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Battle rooms, like the rooms in csTimer. Type a room code and join: everybody in the same room gets the
 * same scramble and solves it on their own timer, and you all see each other's times as they come in.
 * There are no formats and no host. The same rooms work in the website (the app and the browser speak the
 * same messages, see {@link BattleRoom}).
 */
public class BattleFragment extends Fragment implements BattleTransport.Listener {
    /** Space for the top bar above, and the tab bar below. */
    private static final int TOP_PAD_DP = 80;
    private static final int BOTTOM_PAD_DP = 84;
    private static final int GREEN = 0xFF2FB35B;
    private static final int RED = 0xFFE0455A;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final String meId = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    private WcaUi ui;
    private ScrollView scroll;
    private LinearLayout content;

    // ---- room state (lives as long as the fragment, so swiping to another tab does not drop you out)
    private BattleRoom room;
    private BattleTransport tp;
    private boolean touching = false;

    // ---- lobby choices that survive redraws
    private String lobbyName = "";
    private String lobbyCode = "";
    private String lobbyPuzzle = PuzzleUtils.TYPE_333;

    // ---- views of the room screen (null while the lobby is showing)
    private TextView vCode, vSub, vNet, vScrTitle, vScr, vTime, vMsg, vAuto;
    private LinearLayout vPad, vAct, vTable, vHist, vHistCard, vScrCard;
    private TextView bP2, bDnf, bNext;
    private String sigRows = "", sigHist = "", lastScr = "";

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
        lobbyName = savedName();
        lobbyCode = pref("ztBattleRoom", "");
        lobbyPuzzle = startPuzzle();
        if (room != null) buildRoom(); else buildLobby();
        return scroll;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        main.removeCallbacks(holdArm);
        main.removeCallbacks(clockTick);
        touching = false;
        content = null;
        scroll = null;
        vCode = null;
        vPad = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        leave(true);
    }

    // ------------------------------------------------------------------------------ small helpers

    private String pref(String key, String def) {
        try {
            String v = PreferenceManager.getDefaultSharedPreferences(requireContext()).getString(key, def);
            return v == null ? def : v;
        } catch (Exception e) {
            return def;
        }
    }

    private void savePref(String key, String value) {
        try {
            PreferenceManager.getDefaultSharedPreferences(requireContext()).edit().putString(key, value).apply();
        } catch (Exception ignored) {
        }
    }

    private String savedName() {
        String n = pref("ztBattleName", "").trim();
        return n.isEmpty() ? "" : n;
    }

    /** The puzzle of the Timer tab if rooms support it, else 3x3x3. A saved choice wins. */
    private String startPuzzle() {
        String saved = pref("ztBattlePuzzle", "");
        if (BattleRoom.knownPuzzle(saved)) return saved;
        try {
            Fragment parent = getParentFragment();
            if (parent instanceof TimerFragmentMain) {
                String pz = ((TimerFragmentMain) parent).getBattlePuzzle();
                if (BattleRoom.knownPuzzle(pz)) return pz;
            }
        } catch (Exception ignored) {
        }
        return PuzzleUtils.TYPE_333;
    }

    private static String newCode() {
        String a = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append(a.charAt((int) (Math.random() * a.length())));
        return sb.toString();
    }

    private static Object fromJson(Object o) {
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            Map<String, Object> m = new HashMap<>();
            Iterator<String> it = j.keys();
            while (it.hasNext()) {
                String k = it.next();
                m.put(k, fromJson(j.opt(k)));
            }
            return m;
        }
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            List<Object> l = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) l.add(fromJson(a.opt(i)));
            return l;
        }
        if (o == JSONObject.NULL) return null;
        return o;
    }

    private static Object toJsonValue(Object o) throws org.json.JSONException {
        if (o instanceof Map) {
            JSONObject j = new JSONObject();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) j.put(String.valueOf(e.getKey()), toJsonValue(e.getValue()));
            return j;
        }
        if (o instanceof List) {
            JSONArray a = new JSONArray();
            for (Object x : (List<?>) o) a.put(toJsonValue(x));
            return a;
        }
        return o;
    }

    private String link() {
        return "https://zelcubecodes.github.io/ZTimer/?room=" + (room == null ? "" : room.code);
    }

    // ------------------------------------------------------------------------------ joining and leaving

    private void join(String code, String name, String puzzleKey) {
        leave(true);
        String url = getString(R.string.sync_supabase_url);
        String key = getString(R.string.sync_supabase_key);
        final BattleRoom r = new BattleRoom(code, meId, name, puzzleKey,
                m -> {
                    BattleTransport t = tp;
                    if (t == null) return;
                    try {
                        t.send((JSONObject) toJsonValue(m));
                    } catch (Exception ignored) {
                    }
                },
                (pz, cb) -> makeScramble(pz, cb),
                SystemClock::elapsedRealtime,
                this::refresh);
        room = r;
        if (url.trim().isEmpty() || key.trim().isEmpty()) {
            r.onLink("error");
        } else {
            tp = new BattleTransport(url, key, code, this);
        }
        main.removeCallbacks(ticker);
        main.postDelayed(ticker, 1000);
        buildRoom();
    }

    private void leave(boolean silent) {
        main.removeCallbacks(ticker);
        main.removeCallbacks(holdArm);
        main.removeCallbacks(clockTick);
        if (room != null) {
            room.close();
            room = null;
        }
        if (tp != null) {
            tp.close();
            tp = null;
        }
        if (!silent && content != null && isAdded()) buildLobby();
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (room == null) return;
            room.tick();
            main.postDelayed(this, 1000);
        }
    };

    @Override
    public void onStatus(String s) {
        if (room != null) room.onLink(s);
    }

    @Override
    public void onMessage(JSONObject message) {
        if (room == null || message == null) return;
        Object o = fromJson(message);
        if (o instanceof Map) {
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) o;
            room.onMessage(m);
        }
    }

    /** Makes a scramble for a room puzzle off the main thread, then hands it back on the main thread. */
    private void makeScramble(final String key, final BattleRoom.ScrambleDone cb) {
        new Thread(() -> {
            String s;
            try {
                ScrambleGenerator g = new ScrambleGenerator(key);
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
            main.post(() -> cb.done(result));
        }).start();
    }

    // ------------------------------------------------------------------------------ the timer

    private final Runnable holdArm = () -> {
        if (room != null && room.arm(SystemClock.elapsedRealtime())) refresh();
    };

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            if (room != null && "run".equals(room.my.st) && vTime != null) {
                vTime.setText(BattleRoom.fmt(SystemClock.elapsedRealtime() - room.my.t0));
                main.postDelayed(this, 30);
            }
        }
    };

    private void padDown() {
        if (room == null) return;
        touching = true;
        String a = room.pressDown(SystemClock.elapsedRealtime());
        if ("hold".equals(a)) {
            main.removeCallbacks(holdArm);
            main.postDelayed(holdArm, BattleRoom.HOLD_MS);
        }
    }

    private void padUp() {
        if (room == null || !touching) return;
        touching = false;
        main.removeCallbacks(holdArm);
        room.release(SystemClock.elapsedRealtime());
    }

    // ------------------------------------------------------------------------------ building the screens

    private LinearLayout.LayoutParams gap() {
        return ui.matchWrap(0, 0, 0, ui.dp(10));
    }

    private TextView button(String label, boolean primary, View.OnClickListener l) {
        TextView t = ui.pill(label, primary);
        t.setOnClickListener(l);
        return t;
    }

    private TextView sub(String s) {
        TextView t = ui.text(s, 13, false, 0.75f);
        t.setPadding(0, ui.dp(2), 0, ui.dp(6));
        return t;
    }

    private void clearRoomViews() {
        vCode = vSub = vNet = vScrTitle = vScr = vTime = vMsg = vAuto = null;
        vPad = vAct = vTable = vHist = vHistCard = vScrCard = null;
        bP2 = bDnf = bNext = null;
        sigRows = "";
        sigHist = "";
        lastScr = "";
    }

    private void buildLobby() {
        if (content == null) return;
        clearRoomViews();
        content.removeAllViews();
        LinearLayout c = ui.card(false);
        content.addView(c, gap());
        c.addView(ui.text("Battle room", 18, true, 1f));
        TextView s = sub("Join a room with other cubers. Everybody in the room gets the same scramble, and you see each other's times as they come in.");
        s.setPadding(0, ui.dp(4), 0, ui.dp(10));
        c.addView(s);

        c.addView(ui.label("Your name", 12, true));
        final EditText name = ui.input("Your name");
        name.setText(lobbyName);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)});
        c.addView(name, ui.matchWrap(0, ui.dp(4), 0, ui.dp(10)));
        name.addTextChangedListener(watcher(v -> lobbyName = v));

        c.addView(ui.label("Room code", 12, true));
        LinearLayout codeRow = new LinearLayout(requireContext());
        codeRow.setOrientation(LinearLayout.HORIZONTAL);
        codeRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText codeIn = ui.input("ROOM");
        codeIn.setText(lobbyCode);
        codeIn.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        codeIn.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(), new android.text.InputFilter.LengthFilter(20)});
        codeIn.addTextChangedListener(watcher(v -> lobbyCode = v));
        codeRow.addView(codeIn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView dice = button("Random", false, v -> codeIn.setText(newCode()));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.setMargins(ui.dp(8), 0, 0, 0);
        codeRow.addView(dice, dlp);
        c.addView(codeRow, ui.matchWrap(0, ui.dp(4), 0, 0));
        TextView hint = ui.text("Letters and numbers, 3 to 20 characters. Share the code and your friends type the same one. A room that does not exist yet is created when you join.", 12, false, 0.7f);
        hint.setPadding(0, ui.dp(6), 0, ui.dp(10));
        c.addView(hint);

        c.addView(ui.label("Puzzle", 12, true));
        final TextView puzzle = button(BattleRoom.titleOf(lobbyPuzzle), false, null);
        puzzle.setOnClickListener(v -> {
            final String[] titles = new String[BattleRoom.PUZZLES.length];
            for (int i = 0; i < titles.length; i++) titles[i] = BattleRoom.PUZZLES[i][0];
            new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                    .setTitle("Puzzle")
                    .setItems(titles, (d, which) -> {
                        lobbyPuzzle = BattleRoom.PUZZLES[which][1];
                        puzzle.setText(BattleRoom.titleOf(lobbyPuzzle));
                    })
                    .show();
        });
        c.addView(puzzle, ui.matchWrap(0, ui.dp(4), 0, 0));
        TextView hint2 = ui.text("Only used if you are the first one in the room. After that the room keeps its puzzle.", 12, false, 0.7f);
        hint2.setPadding(0, ui.dp(6), 0, ui.dp(12));
        c.addView(hint2);

        c.addView(button("Join room", true, v -> {
            String code = lobbyCode.trim().toUpperCase(Locale.US);
            if (!BattleRoom.validCode(code)) {
                Toast.makeText(requireContext(), "Room codes are 3 to 20 letters or numbers", Toast.LENGTH_SHORT).show();
                return;
            }
            String n = lobbyName.trim();
            savePref("ztBattleName", n);
            savePref("ztBattleRoom", code);
            savePref("ztBattlePuzzle", lobbyPuzzle);
            join(code, n.isEmpty() ? "Cuber" : n, lobbyPuzzle);
        }), ui.matchWrap(0, 0, 0, 0));
    }

    private interface TextCb {
        void on(String value);
    }

    private android.text.TextWatcher watcher(final TextCb cb) {
        return new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                cb.on(s.toString());
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        };
    }

    @SuppressLint("ClickableViewAccessibility")
    private void buildRoom() {
        if (content == null || room == null) return;
        clearRoomViews();
        content.removeAllViews();

        // ---- header
        LinearLayout head = ui.card(false);
        content.addView(head, gap());
        LinearLayout top = new LinearLayout(requireContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout left = new LinearLayout(requireContext());
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(ui.text("ROOM", 11, true, 0.7f));
        vCode = ui.text(room.code, 32, true, 1f);
        vCode.setLetterSpacing(0.08f);
        left.addView(vCode);
        vSub = ui.text("", 13, false, 0.75f);
        left.addView(vSub);
        top.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView leaveBtn = button("Leave", false, v -> leave(false));
        top.addView(leaveBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        head.addView(top, ui.matchWrap(0, 0, 0, 0));
        vNet = ui.text("", 12, true, 0.85f);
        vNet.setPadding(0, ui.dp(6), 0, ui.dp(8));
        head.addView(vNet);
        head.addView(button("Share link", false, v -> {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, "Race me on ZTimer! Room " + room.code + "  " + link());
            startActivity(Intent.createChooser(i, "Share room"));
        }), ui.matchWrap(0, 0, 0, 0));

        // ---- scramble
        vScrCard = ui.card(false);
        content.addView(vScrCard, gap());
        vScrTitle = ui.text("Scramble", 12, true, 0.8f);
        vScrCard.addView(vScrTitle);
        vScr = ui.text("", 19, true, 1f);
        vScr.setGravity(Gravity.CENTER);
        vScr.setLineSpacing(0, 1.2f);
        vScr.setPadding(0, ui.dp(8), 0, ui.dp(4));
        vScrCard.addView(vScr);

        // ---- timer pad
        vPad = ui.card(false);
        vPad.setGravity(Gravity.CENTER);
        vPad.setMinimumHeight(ui.dp(200));
        vTime = ui.text("0.00", 64, true, 1f);
        vTime.setGravity(Gravity.CENTER);
        vTime.setTextColor(ui.safe);
        vMsg = ui.text("", 14, false, 0.8f);
        vMsg.setGravity(Gravity.CENTER);
        vMsg.setTextColor(ui.safe);
        vPad.addView(vTime, ui.matchWrap(0, 0, 0, 0));
        vPad.addView(vMsg, ui.matchWrap(0, ui.dp(4), 0, 0));
        vPad.setOnTouchListener((v, ev) -> {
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
        content.addView(vPad, gap());

        // ---- +2, DNF, next
        vAct = new LinearLayout(requireContext());
        vAct.setOrientation(LinearLayout.VERTICAL);
        LinearLayout pen = new LinearLayout(requireContext());
        pen.setOrientation(LinearLayout.HORIZONTAL);
        bP2 = button("+2", false, v -> room.penalty("p2"));
        bDnf = button("DNF", false, v -> room.penalty("dnf"));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l1.setMargins(0, 0, ui.dp(4), 0);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l2.setMargins(ui.dp(4), 0, 0, 0);
        pen.addView(bP2, l1);
        pen.addView(bDnf, l2);
        vAct.addView(pen, ui.matchWrap(0, 0, 0, ui.dp(8)));
        bNext = button("Next scramble", true, v -> room.next());
        vAct.addView(bNext, ui.matchWrap(0, 0, 0, 0));
        content.addView(vAct, gap());
        vAuto = ui.text("", 13, true, 0.7f);
        vAuto.setGravity(Gravity.CENTER);
        content.addView(vAuto, gap());

        // ---- cubers
        LinearLayout cubers = ui.card(false);
        content.addView(cubers, gap());
        cubers.addView(ui.text("Cubers", 14, true, 0.85f));
        vTable = new LinearLayout(requireContext());
        vTable.setOrientation(LinearLayout.VERTICAL);
        cubers.addView(vTable, ui.matchWrap(0, ui.dp(6), 0, 0));

        // ---- earlier scrambles
        vHistCard = ui.card(false);
        content.addView(vHistCard, gap());
        vHistCard.addView(ui.text("Earlier scrambles", 14, true, 0.85f));
        vHist = new LinearLayout(requireContext());
        vHist.setOrientation(LinearLayout.VERTICAL);
        vHistCard.addView(vHist, ui.matchWrap(0, ui.dp(6), 0, 0));

        refresh();
    }

    // ------------------------------------------------------------------------------ keeping the room screen up to date

    private static String statText(String st) {
        switch (st) {
            case "inspect":
                return "Getting ready";
            case "solving":
                return "Solving…";
            case "solved":
                return "Solved";
            case "away":
                return "Away";
            default:
                return "Ready";
        }
    }

    private TextView cell(String s, float sp, boolean bold, float alpha, int gravity) {
        TextView t = ui.text(s, sp, bold, alpha);
        t.setGravity(gravity);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    private LinearLayout tableRow(String n, String name, String wins, String st, String time, boolean me, boolean old, boolean head) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(4), ui.dp(head ? 2 : 6), ui.dp(4), ui.dp(head ? 2 : 6));
        if (me) row.setBackground(ui.rounded((ui.accent & 0x00FFFFFF) | 0x26000000, ui.dp(6)));
        float sp = head ? 11 : 14;
        float a = head ? 0.6f : 1f;
        row.addView(cell(n, sp, head, a, Gravity.START), new LinearLayout.LayoutParams(ui.dp(22), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(cell(name, sp, !head, a, Gravity.START), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(cell(wins, sp, false, a, Gravity.END), new LinearLayout.LayoutParams(ui.dp(34), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView stv = cell(st, head ? 11 : 12, false, head ? 0.6f : 0.8f, Gravity.START);
        stv.setPadding(ui.dp(8), 0, 0, 0);
        row.addView(stv, new LinearLayout.LayoutParams(ui.dp(92), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(cell(time, sp, !old && !head, old ? 0.6f : a, Gravity.END), new LinearLayout.LayoutParams(ui.dp(66), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void refresh() {
        final BattleRoom r = room;
        if (r == null || vPad == null || content == null || !isAdded()) return;
        BattleRoom.Cur cur = r.cur;
        BattleRoom.My my = r.my;
        int n = r.presentIds().size();

        vSub.setText(BattleRoom.titleOf(cur != null ? cur.pz : r.startPuzzle) + " · " + n + (n == 1 ? " cuber" : " cubers"));
        String net;
        int netColor = ui.text;
        if ("open".equals(r.link)) {
            net = n == 1 ? "Connected. Waiting for others to join with this code…" : "Connected";
            netColor = GREEN;
        } else if ("lost".equals(r.link)) {
            net = "Connection lost, trying to reconnect…";
            netColor = RED;
        } else if ("error".equals(r.link)) {
            net = "Could not reach the battle server. Check your connection.";
            netColor = RED;
        } else {
            net = "Connecting…";
        }
        vNet.setText(net);
        vNet.setTextColor(netColor);

        // ---- scramble
        String sc = cur == null ? "" : cur.sc;
        vScrTitle.setText(cur == null ? "Scramble" : BattleRoom.titleOf(cur.pz) + " · scramble " + cur.n);
        vScr.setText(sc.isEmpty() ? (r.note.isEmpty() ? "Looking for the room…" : r.note) : sc);
        if (!sc.isEmpty() && !sc.equals(lastScr)) {
            lastScr = sc;
            vScrCard.setAlpha(0.4f);
            vScrCard.animate().alpha(1f).setDuration(300).start();
        }

        // ---- pad
        String st = my.st;
        boolean late = cur != null && my.n != cur.n;
        String time = "0.00";
        String msg = "";
        if (cur == null) {
            time = "…";
            msg = r.note.isEmpty() ? "Waiting for a scramble" : r.note;
        } else if ("idle".equals(st)) {
            msg = "Hold, then release to start";
        } else if ("hold".equals(st)) {
            msg = "Keep holding…";
        } else if ("armed".equals(st)) {
            msg = "Release!";
        } else if ("run".equals(st)) {
            time = BattleRoom.fmt(SystemClock.elapsedRealtime() - my.t0);
            msg = late ? "A new scramble is ready. Finish this solve first." : "Tap to stop";
        } else {
            BattleRoom.Round mr = r.rounds.get(my.n);
            BattleRoom.Res res = mr == null ? null : mr.res.get(r.id);
            time = res != null ? res.text() : BattleRoom.fmt(my.ms);
            int wait = r.waitingFor();
            msg = late ? "New scramble coming up…" : (wait > 0 && n > 1 ? "Waiting for " + wait + (wait == 1 ? " other" : " others") + "…" : n > 1 ? "Everybody is done" : "");
        }
        if (!"run".equals(st)) vTime.setText(time);
        vMsg.setText(msg);
        int padColor = "hold".equals(st) ? RED : ("armed".equals(st) ? GREEN : 0);
        if (padColor != 0) {
            GradientDrawable g = ui.rounded((padColor & 0x00FFFFFF) | 0x44000000, ui.dp(8));
            g.setStroke(ui.dp(2), padColor);
            vPad.setBackground(g);
        } else {
            GradientDrawable g = ui.rounded(ui.itemBg, ui.dp(8));
            if ("run".equals(st)) g.setStroke(ui.dp(2), ui.accent);
            vPad.setBackground(g);
        }
        if ("run".equals(st)) {
            main.removeCallbacks(clockTick);
            main.post(clockTick);
        }

        // ---- buttons
        boolean done = "done".equals(st) && !late;
        vAct.setVisibility(done ? View.VISIBLE : View.GONE);
        ui.stylePill(bP2, my.p2 != 0);
        ui.stylePill(bDnf, my.dnf != 0);
        bP2.setText(my.p2 != 0 ? "+2 on" : "+2");
        bDnf.setText(my.dnf != 0 ? "DNF on" : "DNF");
        bNext.setText(r.waitingFor() > 0 && n > 1 ? "Skip waiting, next scramble" : "Next scramble");
        int ai = r.autoIn();
        vAuto.setText(done && ai > 0 ? "Next scramble in " + ai + "…" : "");
        vAuto.setVisibility(done && ai > 0 ? View.VISIBLE : View.GONE);

        // ---- cubers (rebuilt only when something changed)
        List<BattleRoom.Row> rows = r.standings();
        StringBuilder sig = new StringBuilder();
        for (BattleRoom.Row x : rows) {
            sig.append(x.id).append('|').append(x.name).append('|').append(x.wins).append('|').append(x.st).append('|')
                    .append(x.res == null ? "" : x.res.text()).append('|').append(x.last == null ? "" : x.last.text()).append(';');
        }
        if (!sig.toString().equals(sigRows)) {
            sigRows = sig.toString();
            vTable.removeAllViews();
            vTable.addView(tableRow("#", "Name", "Wins", "Status", "Time", false, false, true));
            int i = 1;
            for (BattleRoom.Row x : rows) {
                String t = x.res != null ? x.res.text() : (x.last != null ? x.last.text() : "–");
                LinearLayout row = tableRow(String.valueOf(i++), x.name + (x.me ? " (you)" : ""), String.valueOf(x.wins), statText(x.st), t,
                        x.me, x.res == null, false);
                if (x.away) row.setAlpha(0.5f);
                vTable.addView(row);
            }
        }

        // ---- earlier scrambles
        List<BattleRoom.HistLine> hs = r.history(5);
        StringBuilder hsig = new StringBuilder();
        for (BattleRoom.HistLine h : hs) {
            hsig.append(h.n).append(':');
            for (BattleRoom.HistEntry e : h.list) hsig.append(e.id).append('=').append(e.res.text()).append(',');
            hsig.append(';');
        }
        if (!hsig.toString().equals(sigHist)) {
            sigHist = hsig.toString();
            vHist.removeAllViews();
            for (BattleRoom.HistLine h : hs) {
                StringBuilder line = new StringBuilder();
                for (int k = 0; k < h.list.size(); k++) {
                    BattleRoom.HistEntry e = h.list.get(k);
                    if (k > 0) line.append("   ");
                    line.append(e.name).append(' ').append(e.res.text());
                }
                LinearLayout row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
                row.addView(ui.text("#" + h.n, 13, true, 0.6f), new LinearLayout.LayoutParams(ui.dp(34), ViewGroup.LayoutParams.WRAP_CONTENT));
                row.addView(ui.text(line.toString(), 13, false, 1f), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                vHist.addView(row);
            }
        }
        vHistCard.setVisibility(hs.isEmpty() ? View.GONE : View.VISIBLE);
    }
}
