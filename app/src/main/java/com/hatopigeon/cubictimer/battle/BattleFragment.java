package com.hatopigeon.cubictimer.battle;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.inputmethod.EditorInfo;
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
import com.hatopigeon.cubictimer.sync.SyncDialog;
import com.hatopigeon.cubictimer.sync.SyncManager;
import com.hatopigeon.cubictimer.utils.Prefs;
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
    private String lobbyCode = "";
    private String lobbyPuzzle = PuzzleUtils.TYPE_333;

    // ---- views of the room screen (null while the lobby is showing)
    private TextView vCode, vSub, vNet, vScr, vTime, vMsg, vAuto;
    private EditText vTyped;
    private LinearLayout vPad, vAct, vTable, vHist, vHistCard;
    private TextView bP2, bDnf, bNext, bPuz;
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
        lobbyCode = "";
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

    /** The name in a room is the nickname from Sync. */
    private String syncNick() {
        try {
            String n = SyncManager.getNick(requireContext());
            n = n == null ? "" : n.trim();
            return n.length() > 16 ? n.substring(0, 16) : n;
        } catch (Exception e) {
            return "";
        }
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

    private void join(String code, String puzzleKey, boolean host) {
        leave(true);
        String url = getString(R.string.sync_supabase_url);
        String key = getString(R.string.sync_supabase_key);
        String nick = syncNick();
        final BattleRoom r = new BattleRoom(code, meId, nick.isEmpty() ? "Cuber" : nick, puzzleKey, host,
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
            if (room != null) main.postDelayed(this, 1000);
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
            if (Prefs.getBoolean(R.string.pk_hold_to_start_enabled, true)) {
                main.postDelayed(holdArm, BattleRoom.HOLD_MS);
            } else {
                room.arm(SystemClock.elapsedRealtime() + BattleRoom.HOLD_MS); // no wait: ready as soon as you touch
            }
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
        vCode = vSub = vNet = vScr = vTime = vMsg = vAuto = null;
        vTyped = null;
        vPad = vAct = vTable = vHist = vHistCard = null;
        bP2 = bDnf = bNext = bPuz = null;
        sigRows = "";
        sigHist = "";
        lastScr = "";
    }

    private void buildLobby() {
        if (content == null) return;
        clearRoomViews();
        content.removeAllViews();

        // ---- who I am: the Sync nickname
        LinearLayout who = ui.card(false);
        content.addView(who, gap());
        who.addView(ui.text("PLAYING AS", 11, true, 0.7f));
        String nick = syncNick();
        TextView nm = ui.text(nick.isEmpty() ? "Cuber" : nick, 24, true, 1f);
        nm.setPadding(0, ui.dp(2), 0, ui.dp(4));
        who.addView(nm);
        if (nick.isEmpty()) {
            who.addView(sub("Your name in rooms is your Sync nickname. Pick one in Sync so the others know who you are."));
            who.addView(button("Open Sync", false, v -> {
                if (getActivity() != null) SyncDialog.show(getActivity());
            }), ui.matchWrap(0, 0, 0, 0));
        } else {
            who.addView(sub("This is your Sync nickname. You can change it in Sync."));
        }

        // ---- create a room (I am the host)
        LinearLayout c1 = ui.card(false);
        content.addView(c1, gap());
        c1.addView(ui.text("Create a room", 18, true, 1f));
        TextView s1 = sub("You are the host. You get a room code to give to your friends, you choose the puzzle, and everyone gets the same scramble.");
        s1.setPadding(0, ui.dp(4), 0, ui.dp(10));
        c1.addView(s1);
        c1.addView(ui.label("Puzzle", 12, true));
        final TextView puzzle = button(BattleRoom.titleOf(lobbyPuzzle), false, null);
        puzzle.setOnClickListener(v -> pickPuzzle(key -> {
            lobbyPuzzle = key;
            puzzle.setText(BattleRoom.titleOf(key));
        }));
        c1.addView(puzzle, ui.matchWrap(0, ui.dp(4), 0, ui.dp(12)));
        c1.addView(button("Create room", true, v -> {
            savePref("ztBattlePuzzle", lobbyPuzzle);
            join(newCode(), lobbyPuzzle, true);
        }), ui.matchWrap(0, 0, 0, 0));

        // ---- join a room (someone else is the host)
        LinearLayout c2 = ui.card(false);
        content.addView(c2, gap());
        c2.addView(ui.text("Join a room", 18, true, 1f));
        TextView s2 = sub("Type the code the host gave you.");
        c2.addView(s2);
        final EditText codeIn = ui.input("ROOM CODE");
        codeIn.setText(lobbyCode);
        codeIn.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        codeIn.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(), new android.text.InputFilter.LengthFilter(20)});
        codeIn.setGravity(Gravity.CENTER);
        codeIn.setLetterSpacing(0.2f);
        codeIn.addTextChangedListener(watcher(v -> lobbyCode = v));
        c2.addView(codeIn, ui.matchWrap(0, ui.dp(4), 0, ui.dp(12)));
        c2.addView(button("Join room", true, v -> {
            String code = lobbyCode.trim().toUpperCase(Locale.US);
            if (!BattleRoom.validCode(code)) {
                Toast.makeText(requireContext(), "Room codes are 3 to 20 letters or numbers", Toast.LENGTH_SHORT).show();
                return;
            }
            join(code, lobbyPuzzle, false);
        }), ui.matchWrap(0, 0, 0, 0));
    }

    private interface TextCb {
        void on(String value);
    }

    private interface KeyCb {
        void on(String key);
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

    private void pickPuzzle(final KeyCb cb) {
        final String[] titles = new String[BattleRoom.PUZZLES.length];
        for (int i = 0; i < titles.length; i++) titles[i] = BattleRoom.PUZZLES[i][0];
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle("Puzzle")
                .setItems(titles, (d, which) -> cb.on(BattleRoom.PUZZLES[which][1]))
                .show();
    }

    /** "1234" is 12.34, "123456" is 1:23.45, "12.34" and "1:23.45" work too. 0 means it could not be read. */
    private static long parseTyped(String raw) {
        String t = raw == null ? "" : raw.trim();
        try {
            if (t.matches("\\d+")) {
                long n = Long.parseLong(t);
                long cs = n % 100, sec = (n / 100) % 100, min = n / 10000;
                return ((min * 60 + sec) * 100 + cs) * 10;
            }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:(\\d+):)?(\\d+(?:\\.\\d+)?)$").matcher(t);
            if (m.matches()) {
                double mins = m.group(1) == null ? 0 : Double.parseDouble(m.group(1));
                return Math.round((mins * 60 + Double.parseDouble(m.group(2))) * 1000);
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    /** Same sizes as the real timer: 76sp, bigger or smaller with the advanced timer size setting. */
    private float timerSp() {
        float scale = Prefs.getBoolean(R.string.pk_advanced_timer_settings_enabled, false)
                ? Math.max(10, Prefs.getInt(R.string.pk_timer_text_size, 100)) / 100f : 1f;
        return Math.min(120f, 76f * scale);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void buildRoom() {
        if (content == null || room == null) return;
        clearRoomViews();
        content.removeAllViews();

        // ---- the room: code and tools
        LinearLayout top = new LinearLayout(requireContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(requireContext());
        left.setOrientation(LinearLayout.VERTICAL);
        vCode = ui.text(room.code, 22, true, 1f);
        vCode.setLetterSpacing(0.1f);
        left.addView(vCode);
        vSub = ui.text("", 12, false, 0.7f);
        left.addView(vSub);
        top.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.setMargins(ui.dp(4), 0, 0, 0);
        top.addView(button("Share", false, v -> {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, "Race me on ZTimer! Room " + room.code + "  " + link());
            startActivity(Intent.createChooser(i, "Share room"));
        }), tl);
        bPuz = button("Puzzle", false, v -> pickPuzzle(key -> {
            if (room == null) return;
            if (room.changePuzzle(key)) Toast.makeText(requireContext(), "New scramble for " + BattleRoom.titleOf(key), Toast.LENGTH_SHORT).show();
            else Toast.makeText(requireContext(), "Finish your solve first", Toast.LENGTH_SHORT).show();
        }));
        top.addView(bPuz, tl);
        top.addView(button("Leave", false, v -> leave(false)), tl);
        content.addView(top, gap());
        vNet = ui.text("", 12, true, 0.85f);
        vNet.setGravity(Gravity.CENTER);
        content.addView(vNet, gap());

        // ---- the scramble, like the timer
        vScr = ui.text("", 18, false, 1f);
        vScr.setGravity(Gravity.CENTER);
        vScr.setLineSpacing(0, 1.15f);
        vScr.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        content.addView(vScr, gap());

        // ---- the time, like the timer: the big area is the button
        vPad = new LinearLayout(requireContext());
        vPad.setOrientation(LinearLayout.VERTICAL);
        vPad.setGravity(Gravity.CENTER);
        vPad.setMinimumHeight(ui.dp(230));
        vTime = ui.text("0.00", 76, true, 1f);
        vTime.setGravity(Gravity.CENTER);
        vTime.setIncludeFontPadding(false);
        vMsg = ui.text("", 14, false, 0.7f);
        vMsg.setGravity(Gravity.CENTER);
        vPad.addView(vTime, ui.matchWrap(0, 0, 0, 0));
        vPad.addView(vMsg, ui.matchWrap(0, ui.dp(6), 0, 0));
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

        // ---- typed times (when "enter times manually" is on)
        vTyped = ui.input("Type your time, then Done");
        vTyped.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        vTyped.setImeOptions(EditorInfo.IME_ACTION_DONE);
        vTyped.setGravity(Gravity.CENTER);
        vTyped.setOnEditorActionListener((tv, actionId, ev) -> {
            if (room == null) return true;
            long ms = parseTyped(tv.getText().toString());
            if (ms <= 0) {
                Toast.makeText(requireContext(), "Type a time like 12.34 or 1234", Toast.LENGTH_SHORT).show();
                return true;
            }
            if (room.enter(ms)) tv.setText("");
            return true;
        });
        content.addView(vTyped, gap());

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

        // ---- the others, live
        LinearLayout cubers = ui.card(false);
        content.addView(cubers, gap());
        cubers.addView(ui.text("Cubers", 14, true, 0.85f));
        vTable = new LinearLayout(requireContext());
        vTable.setOrientation(LinearLayout.VERTICAL);
        cubers.addView(vTable, ui.matchWrap(0, ui.dp(6), 0, 0));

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

    private LinearLayout tableRow(String n, String name, boolean host, String wins, String st, String time, boolean me, boolean old, boolean head) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(4), ui.dp(head ? 2 : 6), ui.dp(4), ui.dp(head ? 2 : 6));
        if (me) row.setBackground(ui.rounded((ui.accent & 0x00FFFFFF) | 0x26000000, ui.dp(WcaUi.inner(WcaUi.R_CARD, 0))));
        float sp = head ? 11 : 14;
        float a = head ? 0.6f : 1f;
        row.addView(cell(n, sp, head, a, Gravity.START), new LinearLayout.LayoutParams(ui.dp(22), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(cell(name + (host ? "  ★" : ""), sp, !head, a, Gravity.START), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
        if (r.missing && !r.creator) {
            String c = r.code;
            leave(true);
            buildLobby();
            Toast.makeText(requireContext(), "There is no room with the code " + c, Toast.LENGTH_LONG).show();
            return;
        }
        BattleRoom.Cur cur = r.cur;
        BattleRoom.My my = r.my;
        int n = r.presentIds().size();
        boolean host = r.isHost();

        vSub.setText(BattleRoom.titleOf(cur != null ? cur.pz : r.startPuzzle) + " · " + n + (n == 1 ? " cuber" : " cubers"));
        bPuz.setVisibility(host ? View.VISIBLE : View.GONE);
        String net = "";
        int netColor = ui.text;
        if ("open".equals(r.link)) {
            if (n == 1) net = "Waiting for others. Give them the code " + r.code + " or tap Share.";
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
        vNet.setVisibility(net.isEmpty() ? View.GONE : View.VISIBLE);

        // ---- scramble, sized and backed like the timer's
        String sc = cur == null ? "" : cur.sc;
        vScr.setText(sc.isEmpty() ? (r.note.isEmpty() ? (r.creator ? "Making the first scramble…" : "Looking for the room…") : r.note) : sc);
        vScr.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.min(40f, 18f * Math.max(10, Prefs.getInt(R.string.pk_scramble_text_size, 100)) / 100f));
        if (Prefs.getBoolean(R.string.pk_show_scramble_background, false)) {
            vScr.setBackground(ui.rounded(ui.itemBg, ui.dp(WcaUi.R_CARD)));
        } else {
            vScr.setBackground(null);
        }
        if (!sc.isEmpty() && !sc.equals(lastScr)) {
            lastScr = sc;
            vScr.setAlpha(0.3f);
            vScr.animate().alpha(1f).setDuration(300).start();
        }

        // ---- the time
        String st = my.st;
        boolean late = cur != null && my.n != cur.n;
        boolean manual = Prefs.getBoolean(R.string.pk_enable_manual_entry, false);
        String time = "0.00";
        String msg = "";
        if (cur == null) {
            time = "…";
        } else if ("idle".equals(st)) {
            msg = manual ? "" : "Hold, then release to start";
        } else if ("run".equals(st)) {
            time = BattleRoom.fmt(SystemClock.elapsedRealtime() - my.t0);
            msg = late ? "A new scramble is ready. Finish this solve first." : "";
        } else if ("done".equals(st)) {
            BattleRoom.Round mr = r.rounds.get(my.n);
            BattleRoom.Res res = mr == null ? null : mr.res.get(r.id);
            time = res != null ? res.text() : BattleRoom.fmt(my.ms);
            int wait = r.waitingFor();
            msg = late ? "New scramble coming up…" : (wait > 0 && n > 1 ? "Waiting for " + wait + (wait == 1 ? " other" : " others") + "…" : n > 1 ? "Everybody is done" : "");
        }
        vTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, timerSp());
        if (!"run".equals(st)) vTime.setText(time);
        vMsg.setText(msg);
        vTime.setTextColor("hold".equals(st) ? RED : ("armed".equals(st) ? GREEN : ui.text));
        vTime.setAlpha(cur == null ? 0.5f : 1f);
        if ("run".equals(st)) {
            main.removeCallbacks(clockTick);
            main.post(clockTick);
        }
        vTyped.setVisibility(manual && cur != null && "idle".equals(st) && !late ? View.VISIBLE : View.GONE);

        // ---- buttons
        boolean done = "done".equals(st) && !late;
        vAct.setVisibility(done ? View.VISIBLE : View.GONE);
        ui.stylePill(bP2, my.p2 != 0);
        ui.stylePill(bDnf, my.dnf != 0);
        bP2.setText(my.p2 != 0 ? "+2 on" : "+2");
        bDnf.setText(my.dnf != 0 ? "DNF on" : "DNF");
        bNext.setVisibility(r.canNext() ? View.VISIBLE : View.GONE);
        bNext.setText(host && r.waitingFor() > 0 && n > 1 ? "Skip waiting" : "Next scramble");
        int ai = r.autoIn();
        String auto = "";
        if (done && ai > 0) auto = "Next scramble in " + ai + "…";
        else if (done && !r.canNext() && r.waitingFor() > 0 && n > 1) auto = "The host starts the next scramble when everybody is done";
        vAuto.setText(auto);
        vAuto.setVisibility(auto.isEmpty() ? View.GONE : View.VISIBLE);

        // ---- cubers (rebuilt only when something changed)
        List<BattleRoom.Row> rows = r.standings();
        StringBuilder sig = new StringBuilder();
        for (BattleRoom.Row x : rows) {
            sig.append(x.id).append('|').append(x.name).append('|').append(x.wins).append('|').append(x.st).append('|').append(x.host).append('|')
                    .append(x.res == null ? "" : x.res.text()).append('|').append(x.last == null ? "" : x.last.text()).append(';');
        }
        if (!sig.toString().equals(sigRows)) {
            sigRows = sig.toString();
            vTable.removeAllViews();
            vTable.addView(tableRow("#", "Name", false, "Wins", "Status", "Time", false, false, true));
            int i = 1;
            for (BattleRoom.Row x : rows) {
                String t = x.res != null ? x.res.text() : (x.last != null ? x.last.text() : "–");
                LinearLayout row = tableRow(String.valueOf(i++), x.name + (x.me ? " (you)" : ""), x.host, String.valueOf(x.wins), statText(x.st), t,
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
