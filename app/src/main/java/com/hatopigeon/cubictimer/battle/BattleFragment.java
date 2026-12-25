package com.hatopigeon.cubictimer.battle;

import com.hatopigeon.cubictimer.fragment.TimerFragment;
import com.hatopigeon.cubictimer.utils.SolveDiff;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.afollestad.materialdialogs.MaterialDialog;
import com.hatopigeon.cubictimer.utils.SolveCard;
import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.CubicTimer;
import com.hatopigeon.cubictimer.fragment.TimerFragmentMain;
import com.hatopigeon.cubictimer.items.Solve;
import com.hatopigeon.cubictimer.layout.ChronometerMilli;
import com.hatopigeon.cubictimer.sync.SyncDialog;
import com.hatopigeon.cubictimer.sync.SyncManager;
import com.hatopigeon.cubictimer.utils.CountdownWarning;
import com.hatopigeon.cubictimer.utils.Prefs;
import com.hatopigeon.cubictimer.utils.PuzzleUtils;
import com.hatopigeon.cubictimer.utils.ScrambleGenerator;
import com.hatopigeon.cubictimer.utils.ThemeUtils;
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
 * Battle rooms, like the rooms in csTimer. The host creates a room and gets a code; everybody who joins with that
 * code gets the same scramble and solves it on their own timer, and you all see each other's times as they come in.
 * <p>
 * The room screen is the Timer: the same scramble box, the same time display (so the digits, the small decimals,
 * the hold colours and the settings all match), the scramble picture, inspection, manual entry, and the Bluetooth
 * timer and Stackmat, which the Timer tab's code hands over while this tab is showing.
 * The same rooms work in the website (see {@link BattleRoom}).
 */
public class BattleFragment extends Fragment implements BattleTransport.Listener {
    private static final int TOP_PAD_DP = 80;
    private static final int BOTTOM_PAD_DP = 84;
    private static final int GREEN = 0xFF2FB35B;
    private static final int RED = 0xFFE0455A;

    /** The Battle tab that is alive, so the top bar's menu button can reach it. */
    private static BattleFragment instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final String meId = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    private WcaUi ui;
    private FrameLayout frame;
    private ScrollView scroll;       // the lobby
    private LinearLayout content;    // inside the lobby
    private View timerRoot;          // the room: the Timer's own layout

    // ---- room state (lives as long as the fragment, so swiping to another tab does not drop you out)
    private BattleRoom room;
    private BattleTransport tp;
    private boolean touching = false;
    private boolean inspecting = false;
    private boolean solving = false;   // the Timer's clean screen is on
    private long inspectStart = 0;
    private int shownRound = -1;
    private String shownSc = "";
    private String shownKey = "";

    // ---- lobby choices that survive redraws
    private String lobbyCode = "";
    private String lobbyPuzzle = PuzzleUtils.TYPE_333;

    // ---- views of the room screen: the Timer's views (null while the lobby is showing)
    private ChronometerMilli chrono;
    private TextView vScrText, vStatus, vInfoLeft, vInfoRight, vConn, vDiff, vInspect;
    private EditText vTyped;
    private ImageView vImg, vExpanded;
    private View vScrBox, vScrNext, vStart, vQa, bRedo, bP2, bDnf, bSave;
    private String sigImg = "", savedKey = "", lastScr = "";
    private CountdownWarning warn1, warn2;
    private android.animation.Animator zoomAnim;

    private final ExternalTimerBridge.Sink externalSink = this::onExternal;

    public static BattleFragment newInstance() {
        return new BattleFragment();
    }

    /** The top bar's menu button (the three dots) opens this. */
    public static void openRoomMenu() {
        BattleFragment f = instance;
        if (f != null && f.isAdded()) f.showRoomMenu();
    }

    // ------------------------------------------------------------------------------ lifecycle

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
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
        frame = new FrameLayout(requireContext());
        frame.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scroll = new ScrollView(requireContext());
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setPadding(ui.dp(12), ui.dp(TOP_PAD_DP), ui.dp(12), ui.dp(BOTTOM_PAD_DP));
        content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        lobbyCode = "";
        lobbyPuzzle = startPuzzle();
        if (room != null) buildRoom(); else buildLobby();
        return frame;
    }

    @Override
    public void onResume() {
        super.onResume();
        ExternalTimerBridge.register(externalSink);
        if (room != null) setHeader(headerSub());
    }

    @Override
    public void onPause() {
        super.onPause();
        ExternalTimerBridge.unregister(externalSink);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        setSolving(false);
        main.removeCallbacks(holdArm);
        main.removeCallbacks(inspectTick);
        main.removeCallbacks(inspectTick);
        cancelWarnings();
        ExternalTimerBridge.unregister(externalSink);
        touching = false;
        if (zoomAnim != null) zoomAnim.cancel();
        content = null;
        scroll = null;
        timerRoot = null;
        frame = null;
        clearRoomViews();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (instance == this) instance = null;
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
            r.onLink("error", "no server address in this build");
        } else {
            tp = new BattleTransport(url, key, code, this);
        }
        main.removeCallbacks(ticker);
        main.postDelayed(ticker, 1000);
        buildRoom();
    }

    private void leave(boolean silent) {
        setSolving(false);
        main.removeCallbacks(ticker);
        main.removeCallbacks(holdArm);
        main.removeCallbacks(inspectTick);
        cancelWarnings();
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
    public void onStatus(String s, String detail) {
        if (room != null) room.onLink(s, detail);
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

    /** The first page: everything on one screen, no scrolling. */
    private void buildLobby() {
        if (content == null || frame == null) return;
        clearRoomViews();
        if (timerRoot != null) {
            frame.removeView(timerRoot);
            timerRoot = null;
        }
        scroll.setVisibility(View.VISIBLE);
        content.removeAllViews();
        setHeader("rooms");
        final int gap = ui.dp(8);

        // ---- who I am: the Sync nickname
        LinearLayout who = new LinearLayout(requireContext());
        who.setOrientation(LinearLayout.HORIZONTAL);
        who.setGravity(Gravity.CENTER_VERTICAL);
        who.setPadding(ui.dp(6), 0, 0, 0);
        who.addView(ui.text("PLAYING AS", 11, true, 0.7f));
        String nick = syncNick();
        TextView nm = ui.text(nick.isEmpty() ? "Cuber" : nick, 16, true, 1f);
        nm.setPadding(ui.dp(8), 0, 0, 0);
        who.addView(nm);
        if (nick.isEmpty()) {
            TextView sync = button("Set a nickname in Sync", false, v -> {
                if (getActivity() != null) SyncDialog.show(getActivity());
            });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.setMargins(ui.dp(10), 0, 0, 0);
            who.addView(sync, sl);
        }
        content.addView(who, ui.matchWrap(0, 0, 0, gap));

        // ---- create a room (I am the host): pick the puzzle, and a code of my own if I want one
        LinearLayout c1 = ui.card(false);
        content.addView(c1, ui.matchWrap(0, 0, 0, gap));
        c1.addView(ui.text("Create a room", 15, true, 1f));
        final TextView puzzle = button(BattleRoom.titleOf(lobbyPuzzle), false, null);
        puzzle.setOnClickListener(v -> pickPuzzle(key -> {
            lobbyPuzzle = key;
            puzzle.setText(BattleRoom.titleOf(key));
        }));
        c1.addView(puzzle, ui.matchWrap(0, ui.dp(6), 0, 0));
        LinearLayout createRow = new LinearLayout(requireContext());
        createRow.setOrientation(LinearLayout.HORIZONTAL);
        createRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText ownCode = codeInput("Own code (optional)");
        createRow.addView(ownCode, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.setMargins(ui.dp(8), 0, 0, 0);
        createRow.addView(button("Create", true, v -> {
            String code = ownCode.getText().toString().replaceAll("\\s+", "").toUpperCase(Locale.US);
            if (!code.isEmpty() && !BattleRoom.validCode(code)) {
                Toast.makeText(requireContext(), "Room codes are 3 to 20 letters or numbers", Toast.LENGTH_SHORT).show();
                return;
            }
            savePref("ztBattlePuzzle", lobbyPuzzle);
            join(code.isEmpty() ? newCode() : code, lobbyPuzzle, true);
        }), bl);
        c1.addView(createRow, ui.matchWrap(0, ui.dp(6), 0, 0));
        c1.addView(sub("Type your own code, or leave it empty to get a random one."), ui.matchWrap(0, ui.dp(6), 0, 0));

        // ---- join a room (someone else is the host)
        LinearLayout c2 = ui.card(false);
        content.addView(c2, ui.matchWrap(0, 0, 0, 0));
        c2.addView(ui.text("Join a room", 15, true, 1f));
        LinearLayout joinRow = new LinearLayout(requireContext());
        joinRow.setOrientation(LinearLayout.HORIZONTAL);
        joinRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText codeIn = codeInput("Room code");
        codeIn.setText(lobbyCode);
        codeIn.addTextChangedListener(watcher(v -> lobbyCode = v));
        joinRow.addView(codeIn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        joinRow.addView(button("Join", true, v -> {
            String code = lobbyCode.replaceAll("\\s+", "").toUpperCase(Locale.US);
            if (!BattleRoom.validCode(code)) {
                Toast.makeText(requireContext(), "Room codes are 3 to 20 letters or numbers", Toast.LENGTH_SHORT).show();
                return;
            }
            join(code, lobbyPuzzle, false);
        }), bl);
        c2.addView(joinRow, ui.matchWrap(0, ui.dp(6), 0, 0));
    }

    private EditText codeInput(String hint) {
        EditText e = ui.input(hint);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(), new android.text.InputFilter.LengthFilter(20)});
        e.setGravity(Gravity.CENTER);
        e.setSingleLine(true);
        return e;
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
        ThemeUtils.roundAndShowDialog(requireContext(), new MaterialDialog.Builder(requireContext())
                .title("Puzzle")
                .items(titles)
                .itemsCallback((d, v, which, text) -> cb.on(BattleRoom.PUZZLES[which][1]))
                .build());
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

    private void clearRoomViews() {
        chrono = null;
        vScrText = vStatus = vInfoLeft = vInfoRight = vConn = vDiff = vInspect = null;
        vTyped = null;
        vImg = vExpanded = null;
        vScrBox = vScrNext = vStart = vQa = bRedo = bP2 = bDnf = bSave = null;
        sigImg = "";
        lastScr = "";
        shownRound = -1;
        shownSc = "";
        shownKey = "";
    }

    /** The top bar says "Battle" and, under it, the room. */
    private void setHeader(String sub) {
        try {
            Fragment parent = getParentFragment();
            if (parent instanceof TimerFragmentMain) ((TimerFragmentMain) parent).setBattleHeader(sub);
        } catch (Exception ignored) {
        }
    }

    private String headerSub() {
        if (room == null) return "rooms";
        return room.code + " · " + BattleRoom.titleOf(room.cur != null ? room.cur.pz : room.startPuzzle);
    }

    /** The three dots in the top bar. */
    private void showRoomMenu() {
        if (room == null || getContext() == null) return;
        final List<String> names = new ArrayList<>();
        names.add("Share room link");
        names.add("Everybody in the room");
        if (room.isHost()) names.add("Change puzzle");
        names.add("Leave room");
        ThemeUtils.roundAndShowDialog(requireContext(), new MaterialDialog.Builder(requireContext())
                .title("Room " + room.code)
                .items(names)
                .itemsCallback((d, v, which, text) -> {
                    String n = names.get(which);
                    if (n.startsWith("Share")) {
                        shareRoom();
                    } else if (n.startsWith("Everybody")) {
                        showRoomPanel();
                    } else if (n.startsWith("Change")) {
                        pickPuzzle(key -> {
                            if (room == null) return;
                            if (room.changePuzzle(key)) Toast.makeText(requireContext(), "New scramble for " + BattleRoom.titleOf(key), Toast.LENGTH_SHORT).show();
                            else Toast.makeText(requireContext(), "Finish your solve first", Toast.LENGTH_SHORT).show();
                        });
                    } else {
                        leave(false);
                    }
                })
                .build());
    }

    private void shareRoom() {
        if (room == null) return;
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, "Race me on ZTimer! Room " + room.code + "  " + link());
        startActivity(Intent.createChooser(i, "Share room"));
    }

    // ------------------------------------------------------------------------------ the timer (the Timer's own time display)

    private boolean inspectionOn() {
        return room != null && room.cur != null && Prefs.getBoolean(R.string.pk_inspection_enabled, false)
                && PuzzleUtils.isInspectionEnabled(room.cur.pz);
    }

    private int inspectionSeconds() {
        return Prefs.getInt(R.string.pk_inspection_time, 15);
    }

    private final Runnable holdArm = () -> {
        if (room != null && room.arm(SystemClock.elapsedRealtime()) && chrono != null) chrono.setHighlighted(true);
        refresh();
    };

    /** Keeps the clock number changing, and counts the inspection down, like the Timer. */
    private final Runnable inspectTick = new Runnable() {
        @Override
        public void run() {
            if (room == null || chrono == null || !inspecting) return;
            String st = room.my.st;
            if (!"inspect".equals(st) && !"hold".equals(st) && !"armed".equals(st)) {
                inspecting = false;
                return;
            }
            long over = (SystemClock.elapsedRealtime() - inspectStart) / 1000 - inspectionSeconds();
            if (over >= 2) { // more than two seconds late: DNF, like the Timer
                inspecting = false;
                cancelWarnings();
                chrono.setHighlighted(false);
                chrono.setText("DNF");
                room.inspectionDnf();
                return;
            }
            if (!"armed".equals(st)) chrono.setHighlighted(false);
            chrono.setText(over >= 0 ? "+2" : String.valueOf(inspectionSeconds() - (SystemClock.elapsedRealtime() - inspectStart) / 1000));
            main.postDelayed(this, 100);
        }
    };

    /** The same 8 and 12 second alerts (vibration, beep or voice) as the Timer, from the same settings. */
    private void startWarnings() {
        cancelWarnings();
        if (!Prefs.getBoolean(R.string.pk_inspection_alert_enabled, false)) return;
        final int t = inspectionSeconds();
        String vibration = getString(R.string.pk_inspection_alert_vibration);
        String sound = getString(R.string.pk_inspection_alert_sound);
        String type = Prefs.getString(R.string.pk_inspection_alert_type, vibration);
        boolean vib = !type.equals(sound);
        boolean snd = !type.equals(vibration);
        String voicePref = Prefs.getString(R.string.pk_inspection_voice, getString(R.string.pk_inspection_voice_none));
        boolean male = voicePref.equals(getString(R.string.pk_inspection_voice_male));
        boolean female = voicePref.equals(getString(R.string.pk_inspection_voice_female));
        int voice8 = male ? R.raw.voice_male_8 : (female ? R.raw.voice_female_8 : 0);
        int voice12 = male ? R.raw.voice_male_12 : (female ? R.raw.voice_female_12 : 0);
        boolean hasVoice = voice8 != 0;
        warn1 = new CountdownWarning.Builder(t == 15 ? 8 : (int) (t * 0.5f))
                .withVibrate(vib).withTone(snd && !hasVoice).voice(voice8)
                .toneCode(ToneGenerator.TONE_CDMA_NETWORK_BUSY_ONE_SHOT).toneDuration(400).vibrateDuration(300).build();
        warn2 = new CountdownWarning.Builder(t == 15 ? 12 : (int) (t * 0.8f))
                .withVibrate(vib).withTone(snd && !hasVoice).voice(voice12)
                .toneCode(ToneGenerator.TONE_CDMA_NETWORK_BUSY).toneDuration(800).vibrateDuration(600).build();
        warn1.start();
        warn2.start();
    }

    private void cancelWarnings() {
        if (warn1 != null) warn1.cancel();
        if (warn2 != null) warn2.cancel();
        warn1 = null;
        warn2 = null;
    }

    private void startInspection() {
        if (room == null || !room.startInspection()) return;
        startWarnings();
        inspecting = true;
        inspectStart = SystemClock.elapsedRealtime();
        chrono.reset();
        main.removeCallbacks(inspectTick);
        main.post(inspectTick);
        refresh(); // clear the screen for the inspection
    }

    /** Puts a finished time on the clock the way the Timer does for an external timer. */
    private void showTime(long ms, int p2, int dnf) {
        if (chrono == null) return;
        chrono.reset();
        chrono.start();
        chrono.setExternalTime(ms);
        chrono.stop();
        chrono.setPenalty(dnf != 0 ? PuzzleUtils.PENALTY_DNF : (p2 != 0 ? PuzzleUtils.PENALTY_PLUSTWO : PuzzleUtils.NO_PENALTY));
    }

    /** Keeps this time in the Timer's solves, for the room's puzzle, like a normal solve. */
    private void saveToSession() {
        if (room == null || !"done".equals(room.my.st)) return;
        BattleRoom.My my = room.my;
        BattleRoom.Round rd = room.rounds.get(my.n);
        if (rd == null) return;
        String key = my.n + ":" + my.ms + ":" + my.p2 + ":" + my.dnf;
        if (key.equals(savedKey)) {
            Toast.makeText(requireContext(), "Already saved", Toast.LENGTH_SHORT).show();
            return;
        }
        int penalty = my.dnf != 0 ? PuzzleUtils.PENALTY_DNF : (my.p2 != 0 ? PuzzleUtils.PENALTY_PLUSTWO : PuzzleUtils.NO_PENALTY);
        long time = my.dnf != 0 ? 0 : my.ms + (my.p2 != 0 ? 2000 : 0); // like the Timer: includes +2, zero for a DNF
        try {
            CubicTimer.getDBHandler().addSolve(new Solve(time, rd.pz, "Normal", System.currentTimeMillis(), rd.sc, penalty, "Battle " + room.code, false));
            savedKey = key;
            Toast.makeText(requireContext(), "Saved to your Timer solves", Toast.LENGTH_SHORT).show();
            refresh();
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Could not save the time", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopSolve() {
        if (room == null || chrono == null) return;
        chrono.stop();
        long ms = chrono.getElapsedTime();
        room.stopAt(ms);
    }

    private void padDown() {
        if (room == null || chrono == null) return;
        String st = room.my.st;
        if ("done".equals(st)) return; // the solve is done; Redo (the cross) or wait for the next scramble
        touching = true;
        if ("run".equals(st)) {
            touching = false;
            stopSolve();
            return;
        }
        if ("idle".equals(st) && inspectionOn() && room.cur != null && room.my.n == room.cur.n) {
            touching = false;
            startInspection();
            return;
        }
        String a = room.pressDown(SystemClock.elapsedRealtime());
        if ("hold".equals(a)) {
            if (!inspecting && !chrono.isStarted()) chrono.holdForStart();
            main.removeCallbacks(holdArm);
            if (Prefs.getBoolean(R.string.pk_hold_to_start_enabled, true)) {
                main.postDelayed(holdArm, BattleRoom.HOLD_MS);
            } else {
                room.arm(SystemClock.elapsedRealtime() + BattleRoom.HOLD_MS); // no wait: ready as soon as you touch
                chrono.setHighlighted(true);
            }
        }
        refresh();
    }

    private void padUp() {
        if (room == null || !touching || chrono == null) return;
        touching = false;
        main.removeCallbacks(holdArm);
        String r = room.release(SystemClock.elapsedRealtime());
        chrono.setHighlighted(false);
        if ("run".equals(r)) {
            long over = inspecting ? (SystemClock.elapsedRealtime() - inspectStart) / 1000 - inspectionSeconds() : -1;
            inspecting = false;
            cancelWarnings();
            main.removeCallbacks(inspectTick);
            chrono.reset();
            chrono.start();
            if (over >= 0) room.setInspectionPlusTwo(true);
        } else if ("cancel".equals(r)) {
            if (!inspecting) chrono.cancelHoldForStart();
        }
        refresh();
    }

    /** Events from the Bluetooth timer or the Stackmat, handed over by the Timer tab's code. */
    private void onExternal(int event, long ms) {
        if (room == null || chrono == null) return;
        String st = room.my.st;
        switch (event) {
            case ExternalTimerBridge.HANDS_ON:
                if (room.extHold() && !inspecting && !chrono.isStarted()) chrono.holdForStart();
                chrono.setHighlighted(false);
                break;
            case ExternalTimerBridge.READY:
                if (room.extReady()) chrono.setHighlighted(true);
                break;
            case ExternalTimerBridge.START:
                if (room.extStart(SystemClock.elapsedRealtime())) {
                    long over = inspecting ? (SystemClock.elapsedRealtime() - inspectStart) / 1000 - inspectionSeconds() : -1;
                    inspecting = false;
                    cancelWarnings();
                    main.removeCallbacks(inspectTick);
                    chrono.setHighlighted(false);
                    chrono.reset();
                    chrono.start();
                    if (over >= 0) room.setInspectionPlusTwo(true);
                }
                break;
            case ExternalTimerBridge.STOP:
                if ("run".equals(st)) {
                    chrono.setExternalTime(ms);
                    chrono.stop();
                    room.stopAt(ms);
                }
                break;
            case ExternalTimerBridge.RESET:
            case ExternalTimerBridge.HANDS_OFF:
                if (room.extCancel()) {
                    chrono.setHighlighted(false);
                    if (chrono.isStarted()) chrono.stop();
                    if ("run".equals(st) || "idle".equals(room.my.st)) chrono.reset();
                    else if (!inspecting) chrono.cancelHoldForStart();
                }
                break;
            default:
                break;
        }
        refresh();
    }

    // ------------------------------------------------------------------------------ the room screen

    /** The Timer's own layout, so the room looks and sits exactly like the Timer. */
    @SuppressLint("ClickableViewAccessibility")
    private void buildRoom() {
        if (frame == null || room == null) return;
        clearRoomViews();
        if (timerRoot != null) frame.removeView(timerRoot);
        timerRoot = LayoutInflater.from(requireContext()).inflate(R.layout.fragment_timer, frame, false);
        frame.addView(timerRoot);
        scroll.setVisibility(View.GONE);
        timerRoot.setKeepScreenOn(true);
        setHeader(headerSub());

        chrono = timerRoot.findViewById(R.id.chronometer);
        vStart = timerRoot.findViewById(R.id.startTimerLayout);
        vImg = timerRoot.findViewById(R.id.scramble_img);
        vExpanded = timerRoot.findViewById(R.id.expanded_image);
        vStatus = timerRoot.findViewById(R.id.congratsText); // where the Timer shows its PB alert
        vDiff = timerRoot.findViewById(R.id.diffText);
        vInspect = timerRoot.findViewById(R.id.inspection_text);
        vInfoLeft = timerRoot.findViewById(R.id.sessionDetailTextOther);
        vInfoRight = timerRoot.findViewById(R.id.sessionRecentResultText);
        // the cubers sit at the bottom right, like the room does at the bottom left (the Timer puts its recent results above the averages, which are hidden here)
        RelativeLayout.LayoutParams rp = (RelativeLayout.LayoutParams) vInfoRight.getLayoutParams();
        RelativeLayout.LayoutParams lp0 = (RelativeLayout.LayoutParams) vInfoLeft.getLayoutParams();
        rp.removeRule(RelativeLayout.ABOVE);
        rp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        rp.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        rp.bottomMargin = lp0.bottomMargin;
        rp.topMargin = 0;
        vInfoRight.setLayoutParams(rp);
        vConn = timerRoot.findViewById(R.id.ble_status_message);
        vQa = timerRoot.findViewById(R.id.qa_layout);
        bRedo = timerRoot.findViewById(R.id.qa_remove);
        bDnf = timerRoot.findViewById(R.id.qa_dnf);
        bP2 = timerRoot.findViewById(R.id.qa_plustwo);
        bSave = timerRoot.findViewById(R.id.qa_comment);

        // the stats and the other things of the Timer are not part of a room
        for (int id : new int[]{R.id.lapTimeText, R.id.detail_average_record_message,
                R.id.sessionDetailTextAverage, R.id.multi_phase_status_message, R.id.serial_status_message, R.id.qa_undo,
                R.id.qa_retry, R.id.progressSpinner}) {
            View v = timerRoot.findViewById(id);
            if (v != null) v.setVisibility(View.GONE);
        }

        // ---- the scramble: the Timer's own scramble box
        vScrBox = timerRoot.findViewById(R.id.scramble_box);
        vScrText = vScrBox.findViewById(R.id.scramble_text);
        for (int id : new int[]{R.id.scramble_button_hint, R.id.scramble_button_settings, R.id.scramble_button_undo,
                R.id.scramble_button_manual_entry, R.id.scramble_button_edit, R.id.scramble_progress}) {
            View v = vScrBox.findViewById(id);
            if (v != null) v.setVisibility(View.GONE);
        }
        vScrNext = vScrBox.findViewById(R.id.scramble_button_reset); // the refresh arrows: the next scramble
        if (vScrNext != null) vScrNext.setOnClickListener(v -> {
            if (room != null && !room.next()) {
                Toast.makeText(requireContext(), room.my.st.equals("done") ? "The host starts the next scramble when everybody is done" : "Finish your solve first", Toast.LENGTH_SHORT).show();
            }
        });
        vScrText.setTextSize(TypedValue.COMPLEX_UNIT_PX, vScrText.getTextSize() * Math.max(10, Prefs.getInt(R.string.pk_scramble_text_size, 100)) / 100f);
        if (!Prefs.getBoolean(R.string.pk_show_scramble_background, false) && vScrBox instanceof CardView) {
            // same as the Timer: no card behind the scramble unless the setting asks for it
            ((CardView) vScrBox).setCardBackgroundColor(Color.TRANSPARENT);
            ((CardView) vScrBox).setCardElevation(0);
            int timerText = ThemeUtils.fetchAttrColor(requireContext(), R.attr.colorTimerText);
            vScrText.setTextColor(timerText);
            if (vScrNext instanceof ImageView) ((ImageView) vScrNext).setColorFilter(timerText);
        }

        // ---- sizes, as the Timer applies them
        if (Prefs.getBoolean(R.string.pk_advanced_timer_settings_enabled, false)) {
            float timerScale = Prefs.getInt(R.string.pk_timer_text_size, 100) / 100f;
            float imgScale = Prefs.getInt(R.string.pk_scramble_image_size, 100) / 100f;
            TypedValue tv = new TypedValue();
            getResources().getValue(R.dimen.timer_text_scale, tv, true);
            float base = 90 * tv.getFloat();
            chrono.setAutoSizeTextTypeUniformWithConfiguration((int) (base * timerScale) / 2, (int) (base * timerScale), 2, TypedValue.COMPLEX_UNIT_SP);
            vImg.getLayoutParams().width *= imgScale;
            vImg.getLayoutParams().height *= imageHeightMultiplier(imgScale);
        }
        vImg.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        vExpanded.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        vImg.setVisibility(Prefs.getBoolean(R.string.pk_show_scramble_image, true) ? View.VISIBLE : View.GONE);
        vImg.setOnClickListener(v -> zoomImage(vImg)); // press the picture to see it big, like on the Timer
        // the touch area fills the screen, like on the Timer
        ViewGroup.MarginLayoutParams sp = (ViewGroup.MarginLayoutParams) vStart.getLayoutParams();
        sp.leftMargin = 0;
        vStart.requestLayout();

        // ---- touching the screen starts and stops the timer
        vStart.setOnTouchListener((v, ev) -> {
            if (vTyped != null && vTyped.getVisibility() == View.VISIBLE) return false;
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
        RelativeLayout.LayoutParams tlp = new RelativeLayout.LayoutParams(ui.dp(240), ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        tlp.addRule(RelativeLayout.BELOW, R.id.chronometer);
        ((ViewGroup) timerRoot).addView(vTyped, tlp);

        // ---- the Timer's quick buttons, doing what is useful in a room
        bRedo.setOnClickListener(v -> {
            if (room != null && room.redo()) Toast.makeText(requireContext(), "Time cleared. Solve this scramble again.", Toast.LENGTH_SHORT).show();
        });
        bP2.setOnClickListener(v -> {
            if (room != null) room.penalty("p2");
        });
        bDnf.setOnClickListener(v -> {
            if (room != null) room.penalty("dnf");
        });
        bSave.setOnClickListener(v -> saveToSession());

        refresh();
    }

    private float imageHeightMultiplier(float m) {
        String t = room != null && room.cur != null ? room.cur.pz : room != null ? room.startPuzzle : PuzzleUtils.TYPE_333;
        switch (t) {
            case PuzzleUtils.TYPE_777:
            case PuzzleUtils.TYPE_666:
            case PuzzleUtils.TYPE_555:
            case PuzzleUtils.TYPE_222:
            case PuzzleUtils.TYPE_444:
            case PuzzleUtils.TYPE_333:
            case PuzzleUtils.TYPE_333OH:
            case PuzzleUtils.TYPE_333BLD:
            case PuzzleUtils.TYPE_444BLD:
            case PuzzleUtils.TYPE_555BLD:
            case PuzzleUtils.TYPE_SKEWB:
                return (m / 4) * 3;
            case PuzzleUtils.TYPE_CLOCK:
            case PuzzleUtils.TYPE_MEGA:
                return m / 2;
            case PuzzleUtils.TYPE_PYRA:
                return (float) (m / Math.sqrt(1.25));
            default:
                return m;
        }
    }

    /** The Timer's zoom: press the scramble picture and it grows to fill the screen; press again to put it back. */
    private void zoomImage(final View thumbView) {
        if (timerRoot == null || vExpanded == null || vScrBox == null) return;
        if (zoomAnim != null) zoomAnim.cancel();
        final long duration = getResources().getInteger(android.R.integer.config_shortAnimTime);
        final Rect startBounds = new Rect();
        final Rect finalBounds = new Rect();
        final Point globalOffset = new Point();
        thumbView.getGlobalVisibleRect(startBounds);
        timerRoot.getGlobalVisibleRect(finalBounds, globalOffset);
        startBounds.offset(-globalOffset.x, -globalOffset.y);
        globalOffset.y -= vScrBox.getHeight();
        finalBounds.offset(-globalOffset.x, -globalOffset.y);
        float startScale;
        if ((float) finalBounds.width() / finalBounds.height() > (float) startBounds.width() / startBounds.height()) {
            startScale = (float) startBounds.height() / finalBounds.height();
            float startWidth = startScale * finalBounds.width();
            float deltaWidth = (startWidth - startBounds.width()) / 2;
            startBounds.left -= deltaWidth;
            startBounds.right += deltaWidth;
        } else {
            startScale = (float) startBounds.width() / finalBounds.width();
            float startHeight = startScale * finalBounds.height();
            float deltaHeight = (startHeight - startBounds.height()) / 2;
            startBounds.top -= deltaHeight;
            startBounds.bottom += deltaHeight;
        }
        thumbView.setAlpha(0f);
        vExpanded.setVisibility(View.VISIBLE);
        vExpanded.setPivotX(0f);
        vExpanded.setPivotY(0f);
        AnimatorSet set = new AnimatorSet();
        set.play(ObjectAnimator.ofFloat(vExpanded, View.X, startBounds.left, finalBounds.left))
                .with(ObjectAnimator.ofFloat(vExpanded, View.Y, startBounds.top, finalBounds.top))
                .with(ObjectAnimator.ofFloat(vExpanded, View.SCALE_X, startScale, 1f))
                .with(ObjectAnimator.ofFloat(vExpanded, View.SCALE_Y, startScale, 1f));
        set.setDuration(duration);
        set.setInterpolator(new DecelerateInterpolator());
        set.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                zoomAnim = null;
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                zoomAnim = null;
            }
        });
        set.start();
        zoomAnim = set;
        final float startScaleFinal = startScale;
        vExpanded.setOnClickListener(view -> {
            if (zoomAnim != null) zoomAnim.cancel();
            AnimatorSet back = new AnimatorSet();
            back.play(ObjectAnimator.ofFloat(vExpanded, View.X, startBounds.left))
                    .with(ObjectAnimator.ofFloat(vExpanded, View.Y, startBounds.top))
                    .with(ObjectAnimator.ofFloat(vExpanded, View.SCALE_X, startScaleFinal))
                    .with(ObjectAnimator.ofFloat(vExpanded, View.SCALE_Y, startScaleFinal));
            back.setDuration(duration);
            back.setInterpolator(new DecelerateInterpolator());
            back.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    thumbView.setAlpha(1f);
                    if (vExpanded != null) vExpanded.setVisibility(View.GONE);
                    zoomAnim = null;
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    thumbView.setAlpha(1f);
                    if (vExpanded != null) vExpanded.setVisibility(View.GONE);
                    zoomAnim = null;
                }
            });
            back.start();
            zoomAnim = back;
        });
    }

    // ------------------------------------------------------------------------------ the room: everybody, and the earlier scrambles

    private static String statText(String st) {
        switch (st) {
            case "inspect":
                return "Inspecting";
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

    /** A row of the table, in the Stats page's style: a rounded block of rows that alternate in tint. */
    private LinearLayout statsRow(int index, boolean head, String name, boolean host, String wins, String status, String time, boolean me, boolean away) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(12), ui.dp(head ? 12 : 14), ui.dp(12), ui.dp(head ? 12 : 14));
        int tintAlpha = head ? 0x00 : (index % 2 == 0 ? 0x1C : 0x0E);
        row.setBackgroundColor((ui.text & 0x00FFFFFF) | (tintAlpha << 24));
        float sp = head ? 14 : 15;
        float a = head ? 0.9f : 1f;
        row.addView(cell(name + (host ? "  ★" : "") + (me ? " (you)" : ""), sp, true, a, head ? Gravity.CENTER : Gravity.START),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(cell(wins, sp, !head, a, Gravity.CENTER), new LinearLayout.LayoutParams(ui.dp(46), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(cell(status, head ? 14 : 12, false, head ? 0.9f : 0.75f, Gravity.CENTER), new LinearLayout.LayoutParams(ui.dp(92), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(cell(time, sp, !head, a, Gravity.CENTER), new LinearLayout.LayoutParams(ui.dp(74), ViewGroup.LayoutParams.WRAP_CONTENT));
        if (away) row.setAlpha(0.5f);
        return row;
    }

    /** Press the cubers in the corner (or the three dots) to see everybody and the earlier scrambles. */
    private void showRoomPanel() {
        final BattleRoom r = room;
        if (r == null || getContext() == null) return;
        ScrollView sv = new ScrollView(requireContext());
        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        sv.addView(col);

        LinearLayout table = new LinearLayout(requireContext());
        table.setOrientation(LinearLayout.VERTICAL);
        table.setBackground(ui.rounded(ThemeUtils.cardSurface(requireContext()), ui.dp(WcaUi.R_CARD)));
        table.setClipToOutline(true);
        table.addView(statsRow(1, true, "Name", false, "Wins", "Status", "Time", false, false));
        int i = 0;
        for (BattleRoom.Row x : r.standings()) {
            String t = x.res != null ? x.res.text() : (x.last != null ? x.last.text() : "–");
            table.addView(statsRow(i++, false, x.name, x.host, String.valueOf(x.wins), statText(x.st), t, x.me, x.away));
        }
        col.addView(table, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final List<BattleRoom.HistLine> hs = r.history(60);
        if (!hs.isEmpty()) {
            TextView title = ui.text("Earlier scrambles", 14, true, 0.9f);
            title.setPadding(ui.dp(6), ui.dp(16), 0, ui.dp(8));
            col.addView(title);
            LinearLayout hist = new LinearLayout(requireContext());
            hist.setOrientation(LinearLayout.VERTICAL);
            hist.setBackground(ui.rounded(ThemeUtils.cardSurface(requireContext()), ui.dp(WcaUi.R_CARD)));
            hist.setClipToOutline(true);
            int k = 0;
            for (BattleRoom.HistLine h : hs) {
                StringBuilder line = new StringBuilder();
                for (int j = 0; j < h.list.size(); j++) {
                    BattleRoom.HistEntry e = h.list.get(j);
                    if (j > 0) line.append("   ");
                    line.append(e.name).append(' ').append(e.res.text());
                }
                LinearLayout row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
                row.setBackgroundColor((ui.text & 0x00FFFFFF) | ((k++ % 2 == 0 ? 0x1C : 0x0E) << 24));
                row.addView(ui.text("Round " + h.n, 14, true, 0.75f));
                TextView sc = ui.text(h.sc, 12, false, 0.7f);
                sc.setTextIsSelectable(true);
                row.addView(sc);
                row.addView(ui.text(line.toString(), 14, false, 1f));
                hist.addView(row);
            }
            col.addView(hist, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        final String code = r.code;
        ThemeUtils.roundAndShowDialog(requireContext(), new MaterialDialog.Builder(requireContext())
                .title("Room " + r.code)
                .customView(sv, false)
                .positiveText("Close")
                .neutralText(hasMyTimes(hs) ? "Share my times" : null)
                .onNeutral((dialog, which) -> shareMyTimes(code, hs))
                .build());
    }

    private static boolean hasMyTimes(List<BattleRoom.HistLine> hs) {
        for (BattleRoom.HistLine h : hs) for (BattleRoom.HistEntry e : h.list) if (e.me) return true;
        return false;
    }

    /** My results of the earlier rounds, oldest first, as a card or as text. */
    private void shareMyTimes(final String code, List<BattleRoom.HistLine> hs) {
        final List<Long> eff = new ArrayList<>();
        final List<String> shown = new ArrayList<>();
        final List<String> scrambles = new ArrayList<>();
        String pz = PuzzleUtils.TYPE_333;
        for (int i = hs.size() - 1; i >= 0; i--) {
            BattleRoom.HistLine h = hs.get(i);
            for (BattleRoom.HistEntry e : h.list) {
                if (!e.me) continue;
                eff.add(e.res.eff());
                shown.add(e.res.text());
                scrambles.add(h.sc);
                if (h.pz != null && !h.pz.isEmpty()) pz = h.pz;
            }
        }
        if (eff.isEmpty()) return;
        long best = Long.MAX_VALUE, sum = 0;
        int ok = 0;
        for (long t : eff) if (t != Long.MAX_VALUE) { ok++; sum += t; if (t < best) best = t; }
        final String bestText = ok == 0 ? "DNF" : BattleRoom.fmt(best);
        final StringBuilder text = new StringBuilder("Generated by ZTimer on ")
                .append(new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date())).append('\n')
                .append("single: ").append(bestText);
        if (eff.size() > 1 && ok > 0) text.append("\nmean: ").append(BattleRoom.fmt(sum / ok));
        for (int n : new int[]{5, 12}) {
            String a = lastAverage(eff, n);
            if (a != null) text.append("\nAo").append(n).append(": ").append(a);
        }
        text.append("\n\nTime List:");
        for (int i = 0; i < shown.size(); i++) {
            text.append('\n').append(i + 1).append(". ").append(shown.get(i));
            if (!scrambles.get(i).isEmpty()) text.append("   ").append(scrambles.get(i));
        }
        final String pzFinal = pz;
        ThemeUtils.roundAndShowDialog(requireContext(), new MaterialDialog.Builder(requireContext())
                .title("Share my times")
                .items("Scramble card", "Text")
                .itemsCallback((dialog, view, which, label) -> {
                    if (which == 0) {
                        SolveCard.showBattle(requireActivity(), pzFinal, code, bestText, shown, scrambles.toArray(new String[0]));
                    } else {
                        Intent send = new Intent(Intent.ACTION_SEND);
                        send.setType("text/plain");
                        send.putExtra(Intent.EXTRA_TEXT, text.toString());
                        startActivity(Intent.createChooser(send, "Share my times"));
                    }
                })
                .negativeText(R.string.action_cancel)
                .build());
    }

    /** The WCA average of the last n results (best and worst dropped), "DNF" if two or more are DNF, null if too few. */
    private static String lastAverage(List<Long> eff, int n) {
        if (eff.size() < n) return null;
        List<Long> last = new ArrayList<>(eff.subList(eff.size() - n, eff.size()));
        java.util.Collections.sort(last);
        if (last.get(n - 2) == Long.MAX_VALUE) return "DNF"; // two or more DNFs
        long sum = 0;
        for (int i = 1; i < n - 1; i++) sum += last.get(i);
        return BattleRoom.fmt(sum / (n - 2));
    }

    /** Makes the scramble picture the way the Timer does, off the main thread. */
    private void loadImage(final String pz, final String sc) {
        if (vImg == null || !Prefs.getBoolean(R.string.pk_show_scramble_image, true)) return;
        new Thread(() -> {
            Drawable d = null;
            try {
                ScrambleGenerator g = new ScrambleGenerator(pz);
                d = g.generateImageFromScramble(PreferenceManager.getDefaultSharedPreferences(CubicTimer.getAppContext()), sc);
            } catch (Throwable ignored) {
            }
            final Drawable fd = d;
            main.post(() -> {
                if (vImg != null && sc.equals(lastScr)) {
                    vImg.setImageDrawable(fd);
                    if (vExpanded != null) vExpanded.setImageDrawable(fd);
                }
            });
        }).start();
    }

    private void tint(View v, boolean on) {
        if (v instanceof ImageView) {
            if (on) ((ImageView) v).setColorFilter(ui.accent);
            else ((ImageView) v).clearColorFilter();
        }
    }

    /**
     * The same clean screen the Timer has from inspection until the time is stopped: the bars, scramble, picture, corners
     * and buttons slide away and the time grows a little.
     */
    private void setSolving(boolean on) {
        if (on == solving || timerRoot == null || chrono == null) return;
        solving = on;
        int duration = Prefs.getInt(R.string.pk_timer_animation_duration, getResources().getInteger(R.integer.defaultAnimationDuration));
        Fragment parent = getParentFragment();
        if (parent instanceof TimerFragmentMain) ((TimerFragmentMain) parent).showTimerChrome(!on);
        if (getActivity() != null) {
            if (on) TimerFragment.lockOrientation(getActivity());
            else TimerFragment.unlockOrientation(getActivity());
        }
        if (on && vExpanded != null) {
            vExpanded.setVisibility(View.GONE);
            vImg.setAlpha(1f);
        }
        chrono.animate().scaleX(on ? 1.15f : 1f).scaleY(on ? 1.15f : 1f).setDuration(duration);
        slide(vScrBox, on, -1, duration);
        slide(vImg, on, 1, duration);
        slide(vInfoLeft, on, 1, duration);
        slide(vInfoRight, on, 1, duration);
    }

    private void slide(View v, boolean away, int direction, int duration) {
        if (v == null) return;
        v.setEnabled(!away);
        v.animate().alpha(away ? 0f : 1f).translationY(away ? direction * v.getHeight() : 0).setDuration(duration);
    }

    /** "(-0.17)" under the time: this round minus my previous one, like the Timer. */
    private String roundDiff(BattleRoom r) {
        BattleRoom.Round before = r.rounds.get(r.my.n - 1);
        BattleRoom.Res p = before == null ? null : before.res.get(meId);
        if (p == null) return "";
        Long d = SolveDiff.diff(r.my.ms, r.my.dnf != 0, p.ms, p.dnf != 0);
        return d == null ? "" : SolveDiff.format(d);
    }

    private void refresh() {
        final BattleRoom r = room;
        if (r == null || chrono == null || timerRoot == null || !isAdded()) return;
        if (r.taken) {
            String c = r.code;
            leave(true);
            buildLobby();
            Toast.makeText(requireContext(), "The code " + c + " is already in use. Pick another one.", Toast.LENGTH_LONG).show();
            return;
        }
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
        setHeader(headerSub());

        // ---- connection: in the corner where the Timer shows its Bluetooth status
        String net = "";
        if ("lost".equals(r.link) || "error".equals(r.link)) {
            net = ("lost".equals(r.link) ? "Connection lost, trying to reconnect" : "Could not reach the battle server")
                    + (r.linkDetail.isEmpty() ? "…" : "\n(" + r.linkDetail + ")");
        } else if ("connecting".equals(r.link)) {
            net = "Connecting…";
        }
        vConn.setText(net);
        vConn.setVisibility(net.isEmpty() ? View.GONE : View.VISIBLE);

        // ---- scramble and its picture
        String sc = cur == null ? "" : cur.sc;
        vScrText.setText(sc.isEmpty() ? (r.note.isEmpty() ? (r.creator ? "Making the first scramble…" : "Looking for the room…") : r.note) : sc);
        if (!sc.isEmpty() && !sc.equals(lastScr)) {
            lastScr = sc;
            vScrText.setAlpha(0.3f);
            vScrText.animate().alpha(1f).setDuration(300).start();
            if (vImg != null) vImg.setImageDrawable(null);
            loadImage(cur.pz, sc);
        }
        if (vScrNext != null) vScrNext.setVisibility(host ? View.VISIBLE : View.GONE); // only the host sees the arrows for the next scramble

        // ---- the clock follows my state
        String st = my.st;
        boolean late = cur != null && my.n != cur.n;
        boolean manual = Prefs.getBoolean(R.string.pk_enable_manual_entry, false);
        if (my.n != shownRound || !my.sc.equals(shownSc)) {
            if (!"run".equals(st) && !"done".equals(st)) {
                shownRound = my.n;
                shownSc = my.sc;
                shownKey = "";
                inspecting = false;
                main.removeCallbacks(inspectTick);
                chrono.setHighlighted(false);
                if (!chrono.isStarted()) chrono.reset();
            }
        }
        if ("idle".equals(st) && !shownKey.isEmpty()) { // a redo: the clock goes back to zero
            shownKey = "";
            chrono.setHighlighted(false);
            if (!chrono.isStarted()) chrono.reset();
        }
        if ("done".equals(st)) {
            String key = my.n + ":" + my.ms + ":" + my.p2 + ":" + my.dnf;
            if (!key.equals(shownKey)) {
                shownKey = key;
                inspecting = false;
                showTime(my.ms, my.p2, my.dnf);
            }
        }
        chrono.setAlpha(cur == null ? 0.5f : 0.95f);

        // ---- the status line, where the Timer shows its PB alert
        String msg = "";
        int ai = r.autoIn();
        if (cur == null) {
            msg = "";
        } else if ("idle".equals(st)) {
            msg = manual ? "" : (inspectionOn() ? "Tap to start the inspection" : (n == 1 && "open".equals(r.link) ? "Waiting for others: room " + r.code : ""));
        } else if ("inspect".equals(st)) {
            msg = "";
        } else if ("run".equals(st)) {
            msg = late ? "A new scramble is ready. Finish this solve first." : "";
        } else if ("done".equals(st)) {
            int wait = r.waitingFor();
            if (late) msg = "New scramble coming up…";
            else if (ai > 0) msg = "Next scramble in " + ai + "…";
            else if (wait > 0 && n > 1) msg = "Waiting for " + wait + (wait == 1 ? " other player" : " other players") + "…";
            else if (n > 1) msg = "Everybody is done";
            else msg = "";
        }
        vStatus.setText(msg);
        vStatus.setVisibility(msg.isEmpty() ? View.GONE : View.VISIBLE);
        boolean busy = "run".equals(st) || inspecting;
        setSolving(busy);
        if (busy) vStatus.setVisibility(View.GONE);
        vInspect.setVisibility(inspecting && !"run".equals(st) ? View.VISIBLE : View.GONE);
        vDiff.setText("done".equals(st) ? roundDiff(r) : "");
        vTyped.setVisibility(manual && cur != null && "idle".equals(st) && !late ? View.VISIBLE : View.GONE);

        // ---- the quick buttons show after a solve, like on the Timer
        boolean done = "done".equals(st) && !late;
        vQa.setVisibility(done ? View.VISIBLE : View.GONE);
        tint(bP2, my.p2 != 0);
        tint(bDnf, my.dnf != 0);
        tint(bSave, savedKey.equals(my.n + ":" + my.ms + ":" + my.p2 + ":" + my.dnf));

        // ---- the room, where the Timer shows its stats
        List<BattleRoom.Row> rows = r.standings();
        BattleRoom.Row hostRow = null, meRow = null;
        for (BattleRoom.Row x : rows) {
            if (x.host) hostRow = x;
            if (x.me) meRow = x;
        }
        vInfoLeft.setText("Room: " + r.code + "\nCubers: " + n
                + "\nHost: " + (hostRow == null ? "–" : hostRow.name) + "\nRound: " + (cur == null ? "–" : String.valueOf(cur.n))
                + (meRow == null ? "" : "\nWins: " + meRow.wins));
        StringBuilder right = new StringBuilder("Cubers:");
        int shown = 0;
        for (BattleRoom.Row x : rows) {
            if (shown++ >= 6) break;
            String t = x.res != null ? x.res.text() : ("solving".equals(x.st) ? "solving…" : "inspect".equals(x.st) ? "Inspecting" : x.away ? "away" : "--");
            right.append('\n').append(x.host ? "★ " : "").append(x.name).append(x.me ? " (you)" : "").append(": ").append(t);
        }
        if (rows.size() > 6) right.append("\n+").append(rows.size() - 6).append(" more");
        vInfoRight.setText(right.toString());
        vInfoRight.setVisibility(View.VISIBLE);
        vInfoRight.setOnClickListener(v -> showRoomPanel());
        vInfoLeft.setVisibility(View.VISIBLE);
    }
}
