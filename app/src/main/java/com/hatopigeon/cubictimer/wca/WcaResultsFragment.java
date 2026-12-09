package com.hatopigeon.cubictimer.wca;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.fragment.app.Fragment;

import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.activity.RecordsActivity;
import com.hatopigeon.cubictimer.fragment.TimerFragmentMain;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * WCA Results page: look up a competitor by WCA ID or name and see their personal records and
 * previous results. Data comes from the WCA website's public API. Each profile you open is saved
 * on this device so it can still be read offline.
 */
public class WcaResultsFragment extends Fragment {
    private static final String WCA = "https://www.worldcubeassociation.org/api/v0";
    private static final Pattern WCA_ID = Pattern.compile("^\\d{4}[A-Za-z]{4}\\d{2}$");
    private static final int PAGE_SIZE = 30;

    public static WcaResultsFragment newInstance() {
        return new WcaResultsFragment();
    }

    /** Top padding in dp. The WCA page passes a larger value to leave room for its top bar switch. */
    public static final String ARG_TOP_PAD_DP = "top_pad_dp";

    /** Which page this is: the Competitors page (people) or the Competitions page (competitions, starred ones). */
    public static final String ARG_MODE = "mode";
    public static final int MODE_COMPETITORS = 0;
    public static final int MODE_COMPETITIONS = 1;

    private boolean compsMode() {
        Bundle a = getArguments();
        return a != null && a.getInt(ARG_MODE, MODE_COMPETITORS) == MODE_COMPETITIONS;
    }

    private int topPadDp() {
        Bundle a = getArguments();
        return a != null ? a.getInt(ARG_TOP_PAD_DP, 80) : 80;
    }

    private WcaUi ui;
    private WcaStore store;
    private WcaExtras extras;
    /** True while the competitor's profile is what is on screen (not a competition summary or a comparison). */
    private boolean onProfile = false;
    private EditText input;
    private LinearLayout suggestBox;
    private Runnable suggestRunnable = () -> { };
    private int suggestToken = 0;
    private boolean quietInput = false;
    private final android.os.Handler uiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private LinearLayout pinnedRow;
    private final java.util.Set<String> pendingComps = new java.util.HashSet<>();
    private final java.util.Set<String> failedComps = new java.util.HashSet<>();
    private boolean compInfoChanged = false;
    private TextView status;
    private LinearLayout body;
    private ScrollView scroll;

    private String openId = null;
    private String profileJson = null;
    private String resultsJson = null;
    private boolean fromCache = false;
    private long dataTime = 0L;
    private int shown = PAGE_SIZE;
    private Map<String, String[]> compInfo = null;
    private String historyEvent = null;
    private String progressEv = null;
    private boolean progressTable = false;
    private boolean compHomeShown = false;
    private String compHomeSig = null;
    private TextView footer;
    private String lastShownId = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        ui = new WcaUi(requireContext());
        store = new WcaStore(requireContext());
        extras = null;
        WcaNames.init(requireContext());

        scroll = new ScrollView(requireContext());
        scroll.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setPadding(ui.dp(12), ui.dp(topPadDp()), ui.dp(12), ui.dp(64));

        LinearLayout page = new LinearLayout(requireContext());
        page.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(page, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));


        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        input = ui.input(compsMode() ? "Search competitions" : "Search competitors");
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                search();
                return true;
            }
            return false;
        });
        row.addView(input, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        ((LinearLayout.LayoutParams) input.getLayoutParams()).weight = 1f;
        TextView go = ui.pill("Search", true);
        go.setMinHeight(ui.dp(48)); // as tall as the box next to it
        go.setOnClickListener(v -> search());
        row.addView(go);
        page.addView(row, ui.matchWrap(0, 0, 0, 8));
        if (compsMode()) page.addView(buildCompFilters(), ui.matchWrap(0, 0, 0, 8));

        suggestBox = new LinearLayout(requireContext());
        suggestBox.setOrientation(LinearLayout.VERTICAL);
        suggestBox.setBackground(ui.rounded(ui.itemBg, ui.dp(WcaUi.R_OUTER)));
        suggestBox.setVisibility(View.GONE);
        page.addView(suggestBox, ui.matchWrap(0, 0, 0, 8));
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence x, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                if (quietInput) return;
                final String q = e.toString().trim();
                uiHandler.removeCallbacks(suggestRunnable);
                if (q.length() < 2) {
                    suggestToken++;
                    suggestBox.removeAllViews();
                    suggestBox.setVisibility(View.GONE);
                    if (q.isEmpty() && !compsMode() && !peopleHomeShown) showPeopleHome();
                    return;
                }
                suggestRunnable = () -> runSuggest(q);
                uiHandler.postDelayed(suggestRunnable, 350);
            }
        });

        pinnedRow = new LinearLayout(requireContext());
        pinnedRow.setOrientation(LinearLayout.HORIZONTAL);

        status = ui.status(13);
        page.addView(status, ui.matchWrap(4, 0, 4, 6));

        body = new LinearLayout(requireContext());
        body.setOrientation(LinearLayout.VERTICAL);
        ui.fadeChildrenIn(body);
        page.addView(body, ui.matchWrap(0, 0, 0, 0));
        footer = ui.status(12);
        page.addView(footer, ui.matchWrap(4, 10, 4, 4));

        if (compsMode()) {
            status.setText("Search for a competition. Star one to keep it here.");
            showCompHome();
        } else {
            showPeopleHome();
            checkPendingPerson();
        }
        return scroll;
    }

    @Override
    public void setUserVisibleHint(boolean isVisibleToUser) {
        super.setUserVisibleHint(isVisibleToUser);
        uiHandler.removeCallbacks(shownRunnable);
        if (isVisibleToUser && input != null) {
            // Wait for the swipe to finish so redrawing does not make it stutter
            uiHandler.postDelayed(shownRunnable, 250);
        }
    }

    private final Runnable shownRunnable = new Runnable() {
        @Override
        public void run() {
            if (isAdded() && input != null && getUserVisibleHint()) {
                renderPinned();
                checkPendingPerson();
            }
        }
    };

    /** What the starred row shows now, so it is only redrawn when it changes. */
    private String pinnedShown = null;

    @Override
    public void onResume() {
        super.onResume();
        // Coming back from Rankings or Records, or after starring someone in WCA Live.
        if (input != null && getUserVisibleHint()) {
            renderPinned();
            checkPendingPerson();
        }
    }

    /** Opens the competitor another tab asked for (for example from the WCA Live pop-up). */
    private void checkPendingPerson() {
        if (compsMode()) return;
        String id = store.takePendingPerson();
        if (id != null) {
            setQuery(id);
            loadPerson(id);
        }
    }

    private void renderPinned() {
        if (compsMode()) {
            refreshCompHome();
        } else {
            refreshPeopleHome();
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) requireContext()
                    .getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- search

    private void hideSuggestions() {
        uiHandler.removeCallbacks(suggestRunnable);
        suggestToken++;
        if (suggestBox != null) {
            suggestBox.removeAllViews();
            suggestBox.setVisibility(View.GONE);
        }
    }

    /** Puts text in the search box without opening the drop-down. */
    private void setQuery(String text) {
        quietInput = true;
        input.setText(text);
        quietInput = false;
        hideSuggestions();
    }

    // ---------------------------------------------------------------- search (competitors + competitions)

    private static final Pattern COMP_ID = Pattern.compile("^[A-Za-z0-9]+20\\d\\d$");

    private static class Hit {
        String id = "", title = "", sub = "", avatar = "", iso = "";
    }

    private interface HitsDone {
        void done(List<Hit> people, List<Hit> comps, boolean failed);
    }

    private void parseComps(String text, List<Hit> out) throws Exception {
        String t = text.trim();
        JSONArray arr;
        if (t.startsWith("[")) {
            arr = new JSONArray(t);
        } else {
            arr = new JSONObject(t).optJSONArray("result");
        }
        if (arr == null) return;
        for (int i = 0; i < arr.length() && out.size() < 25; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Hit h = new Hit();
            h.id = o.optString("id");
            h.title = o.optString("name");
            if (h.id.isEmpty() || h.title.isEmpty()) continue;
            h.iso = WcaFlags.code(o.optString("country_iso2"));
            String city = o.optString("city");
            String when = WcaCompPage.dates(o.optString("start_date"), o.optString("end_date"));
            h.sub = when + (city.isEmpty() ? "" : "  \u00B7  " + city)
                    + (h.iso.isEmpty() ? "" : ", " + WcaCompPage.countryName(h.iso));
            out.add(h);
        }
    }

    private void fetchComps(final String q, final List<Hit> out, final boolean fallback,
                            final Runnable ok, final Runnable fail) {
        String url = fallback ? WCA + "/competitions?q=" + Uri.encode(q) + "&sort=-start_date"
                : WCA + "/search/competitions?q=" + Uri.encode(q);
        WcaHttp.get(url, new WcaHttp.Callback() {
            @Override
            public void onSuccess(String text) {
                try {
                    parseComps(text, out);
                } catch (Exception e) {
                    if (!fallback) {
                        fetchComps(q, out, true, ok, fail);
                        return;
                    }
                }
                ok.run();
            }

            @Override
            public void onError(String message) {
                if (!fallback) fetchComps(q, out, true, ok, fail);
                else fail.run();
            }
        });
    }

    /** Looks up competitors and competitions at the same time, like the search on the WCA website. */
    private void fetchHits(final String q, final HitsDone done) {
        final List<Hit> people = new ArrayList<>();
        final List<Hit> comps = new ArrayList<>();
        final int[] left = {2};
        final int[] failed = {0};
        final Runnable finish = () -> {
            left[0]--;
            if (left[0] == 0) done.done(people, comps, failed[0] == 2);
        };
        WcaHttp.get(WCA + "/search/users?persons_table=true&q=" + Uri.encode(q), new WcaHttp.Callback() {
            @Override
            public void onSuccess(String text) {
                try {
                    JSONArray arr = new JSONObject(text).optJSONArray("result");
                    if (arr != null) {
                        for (int i = 0; i < arr.length() && people.size() < 25; i++) {
                            JSONObject o = arr.getJSONObject(i);
                            Hit h = new Hit();
                            h.id = o.optString("wca_id");
                            if (h.id.isEmpty() || "null".equals(h.id)) continue;
                            h.title = o.optString("name");
                            h.iso = WcaFlags.code(o.optString("country_iso2"));
                            h.sub = h.id;
                            h.avatar = WcaUi.avatarUrl(o, false);
                            store.setAvatar(h.id, h.avatar);
                            people.add(h);
                        }
                    }
                } catch (Exception e) {
                    failed[0]++;
                }
                finish.run();
            }

            @Override
            public void onError(String message) {
                failed[0]++;
                finish.run();
            }
        });
        fetchComps(q, comps, false, finish, () -> {
            failed[0]++;
            finish.run();
        });
    }

    private View hitRow(final Hit h, final boolean comp, boolean inCard) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (!inCard) row.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        if (!comp) {
            row.addView(ui.avatar(h.title, h.avatar, 40), ui.lp(ui.dp(40), ui.dp(40), 0, 0, 12, 0));
        }
        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        String flag = WcaFlags.emoji(h.iso);
        final TextView titleTv = ui.text((flag.isEmpty() ? "" : flag + " ") + h.title, 15, true, 1f);
        col.addView(titleTv);
        if (comp && h.iso.isEmpty()) {
            // A competition's country is not in the search results, so look it up for its flag
            WcaNames.lookupCompCountry(h.id, (cid, cIso) -> {
                if (!isAdded() || cIso == null || cIso.isEmpty()) return;
                String f2 = WcaFlags.emoji(cIso);
                if (!f2.isEmpty()) titleTv.setText(f2 + " " + h.title);
            });
        }
        if (!h.sub.isEmpty()) col.addView(ui.text(h.sub, 12, false, 0.75f));
        row.addView(col, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0));
        ((LinearLayout.LayoutParams) col.getLayoutParams()).weight = 1f;
        if (!comp) {
            // Star a competitor right from the search list
            final android.widget.ImageView starIv = ui.iconButton(store.isPinned(h.id)
                    ? R.drawable.ic_wca_star_filled : R.drawable.ic_wca_star_outline, 24, STAR_YELLOW);
            starIv.setContentDescription("Star this competitor");
            starIv.setOnClickListener(v -> {
                boolean now = store.togglePinned(h.id, h.title);
                if (store.isFavoritePerson(h.id) != now) store.toggleFavoritePerson(h.id);
                starIv.setImageDrawable(ui.tinted(now ? R.drawable.ic_wca_star_filled
                        : R.drawable.ic_wca_star_outline, 24, STAR_YELLOW));
                ui.pop(starIv);
                renderPinned();
            });
            row.addView(starIv);
        }
        row.setOnClickListener(v -> {
            hideKeyboard();
            hideSuggestions();
            if (comp) {
                setQuery("");
                showCompetitionPage(h.id, h.title);
            } else {
                setQuery(h.id);
                loadPerson(h.id);
            }
        });
        return row;
    }

    private void addSection(LinearLayout into, String title, List<Hit> hits, int limit,
                            boolean comp, boolean cards) {
        if (hits.isEmpty()) return;
        TextView label = ui.text(title, 12, true, 0.7f);
        if (cards) {
            into.addView(label, ui.matchWrap(4, 10, 4, 4));
        } else {
            label.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(2));
            into.addView(label);
        }
        for (int i = 0; i < hits.size() && i < limit; i++) {
            View r = hitRow(hits.get(i), comp, cards);
            if (cards) {
                LinearLayout card = ui.card(false);
                card.addView(r);
                into.addView(card, ui.matchWrap(0, 3, 0, 3));
            } else {
                into.addView(r);
            }
        }
    }

    private void hideSuggestionsOnly() {
        suggestBox.removeAllViews();
        suggestBox.setVisibility(View.GONE);
    }

    /** Drop-down under the search box: matching competitors and competitions. */
    private void runSuggest(final String q) {
        if (q.length() < 2 || !isAdded()) return;
        final int tokenNow = ++suggestToken;
        suggestBox.removeAllViews();
        suggestBox.setVisibility(View.VISIBLE);
        suggestBox.addView(ui.text("Searching...", 14, false, 0.8f), ui.matchWrap(14, 12, 14, 12));
        ui.recolor(suggestBox, ui.text, ui.safe);
        fetchHits(q, (people, comps, failed) -> {
            if (!isAdded() || tokenNow != suggestToken) return;
            if (compsMode()) people.clear();
            else comps.clear();
            suggestBox.removeAllViews();
            if (failed) {
                suggestBox.addView(ui.text("Could not reach the WCA website.", 14, false, 0.8f),
                        ui.matchWrap(14, 12, 14, 12));
            } else if (people.isEmpty() && comps.isEmpty()) {
                suggestBox.addView(ui.text("Nothing found.", 14, false, 0.8f),
                        ui.matchWrap(14, 12, 14, 12));
            } else {
                addSection(suggestBox, "COMPETITORS", people, 5, false, false);
                addSection(suggestBox, "COMPETITIONS", comps, 5, true, false);
                suggestBox.addView(new View(requireContext()), ui.matchWrap(0, 0, 0, 6));
            }
            ui.recolor(suggestBox, ui.text, ui.safe);
        });
    }

    // ---------------------------------------------------------------- competition filters (region, time, events)

    private static final String[][] CONTINENT_IDS = {{"_Africa", "Africa"}, {"_Asia", "Asia"}, {"_Europe", "Europe"},
            {"_North America", "North America"}, {"_Oceania", "Oceania"}, {"_South America", "South America"}};
    private static final String[] FILTER_EVENTS = {"333", "222", "444", "555", "666", "777", "333bf", "333fm", "333oh",
            "clock", "minx", "pyram", "skewb", "sq1", "444bf", "555bf", "333mbf", "fto"};
    private static List<String[]> COUNTRY_LIST = null;
    private String compRegion = "";
    private String compTime = "upcoming";
    private final List<String> compEvents = new ArrayList<>();
    private int compFilterToken = 0;
    private TextView compMoreButton = null;

    private boolean compFiltersOn() {
        return !compRegion.isEmpty() || !compEvents.isEmpty() || !compTime.equals("upcoming");
    }

    private View buildCompFilters() {
        final LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(10));
        box.setBackground(ui.rounded(ui.itemBg, ui.dp(WcaUi.R_OUTER)));

        // Region and time, side by side
        LinearLayout sels = new LinearLayout(requireContext());
        sels.setOrientation(LinearLayout.HORIZONTAL);
        // One closed-looking spinner that shows the current region (with the flag); tapping it opens the grouped, searchable list
        final List<String> regionLabels = new ArrayList<>();
        final Runnable[] fillHolder = new Runnable[1];
        final android.widget.Spinner region = new android.widget.Spinner(requireContext()) {
            @Override
            public boolean performClick() {
                showRegionDialog(() -> {
                    if (fillHolder[0] != null) fillHolder[0].run();
                    runCompFilters(1);
                });
                return true;
            }
        };
        final android.widget.ArrayAdapter<String> regionAd = filterAdapter(regionLabels);
        region.setAdapter(regionAd);
        final Runnable fillRegions = () -> {
            regionLabels.clear();
            regionLabels.add(regionLabel(compRegion));
            regionAd.notifyDataSetChanged();
            region.setSelection(0);
        };
        fillHolder[0] = fillRegions;
        fillRegions.run();
        if (COUNTRY_LIST == null) {
            WcaHttp.get(WCA + "/countries", new WcaHttp.Callback() {
                @Override
                public void onSuccess(String text) {
                    try {
                        JSONArray arr = new JSONArray(text);
                        List<String[]> list = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            if (!o.optString("iso2").isEmpty()) list.add(new String[]{o.optString("iso2"), o.optString("name"), o.optString("continentId")});
                        }
                        java.util.Collections.sort(list, (a, b) -> a[1].compareTo(b[1]));
                        COUNTRY_LIST = list;
                        if (isAdded()) fillRegions.run();
                    } catch (Exception ignored) {
                    }
                }

                @Override
                public void onError(String message) {
                }
            });
        }
        final List<String> timeLabels = new ArrayList<>();
        final List<String> timeValues = new ArrayList<>();
        timeLabels.add("Upcoming and ongoing");
        timeValues.add("upcoming");
        timeLabels.add("Past 30 days");
        timeValues.add("recent");
        timeLabels.add("All time");
        timeValues.add("all");
        for (int y = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 1; y >= 2003; y--) {
            timeLabels.add(String.valueOf(y));
            timeValues.add(String.valueOf(y));
        }
        final android.widget.Spinner time = new android.widget.Spinner(requireContext());
        time.setAdapter(filterAdapter(timeLabels));
        time.setSelection(Math.max(0, timeValues.indexOf(compTime)));
        time.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int pos, long id) {
                String v = timeValues.get(pos);
                if (!v.equals(compTime)) {
                    compTime = v;
                    runCompFilters(1);
                }
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        sels.addView(region, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sels.addView(time, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(sels);

        // Events: a competition must hold every event chosen
        box.addView(ui.text("Events (all chosen events must be held)", 12, true, 0.7f), ui.matchWrap(2, 6, 2, 4));
        final android.widget.GridLayout grid = new android.widget.GridLayout(requireContext());
        grid.setColumnCount(isWideScreen() ? 9 : 6);
        final List<android.widget.ImageView> chips = new ArrayList<>();
        for (final String ev : FILTER_EVENTS) {
            final android.widget.ImageView chip = new android.widget.ImageView(requireContext());
            chip.setImageDrawable(ui.eventIcon(ev, 26, ui.safe));
            chip.setScaleType(android.widget.ImageView.ScaleType.CENTER);
            chip.setContentDescription(ev);
            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
            lp.width = ui.dp(46);
            lp.height = ui.dp(46);
            lp.setMargins(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
            chip.setLayoutParams(lp);
            chip.setBackground(ui.rounded(compEvents.contains(ev) ? ((ui.accent & 0x00FFFFFF) | 0x33000000) : 0x00000000, ui.dp(WcaUi.R_OUTER - 8)));
            chip.setOnClickListener(v -> {
                if (compEvents.contains(ev)) compEvents.remove(ev); else compEvents.add(ev);
                chip.setBackground(ui.rounded(compEvents.contains(ev) ? ((ui.accent & 0x00FFFFFF) | 0x33000000) : 0x00000000, ui.dp(WcaUi.R_OUTER - 8)));
                ui.pop(chip);
                runCompFilters(1);
            });
            chips.add(chip);
            grid.addView(chip);
        }
        box.addView(grid);

        TextView clear = ui.pill("Clear filters", false);
        clear.setOnClickListener(v -> {
            compRegion = "";
            compTime = "upcoming";
            compEvents.clear();
            fillRegions.run();
            time.setSelection(0);
            for (android.widget.ImageView c : chips) c.setBackground(ui.rounded(0x00000000, ui.dp(WcaUi.R_OUTER - 8)));
            runCompFilters(1);
        });
        box.addView(clear, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));
        return box;
    }

    /** The text for a region value ("", "c:_Europe", "i:FR"): with the country's flag. */
    private String regionLabel(String value) {
        if (value == null || value.isEmpty()) return "All regions";
        if (value.startsWith("c:")) {
            for (String[] c : CONTINENT_IDS) if (value.equals("c:" + c[0])) return c[1];
            return value.substring(2);
        }
        String iso = value.substring(2), name = null;
        if (COUNTRY_LIST != null) for (String[] c : COUNTRY_LIST) if (c[0].equals(iso)) name = c[1];
        if (name == null) name = new Locale("", iso).getDisplayCountry(Locale.ENGLISH);
        String flag = WcaFlags.emoji(iso);
        return flag.isEmpty() ? name : flag + "  " + name;
    }

    /**
     * The region list: every country once, under its continent (the continent itself can be chosen to filter by the
     * whole continent), with a search field. A continent's name finds all its countries.
     */
    private void showRegionDialog(final Runnable onPicked) {
        final android.content.Context ctx = requireContext();
        final LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(8));
        root.setBackground(ui.rounded(ui.itemBg, ui.dp(WcaUi.R_OUTER)));
        final EditText search = new EditText(ctx);
        search.setHint("Search countries");
        search.setSingleLine(true);
        search.setTextColor(ui.safe);
        search.setHintTextColor((ui.safe & 0x00FFFFFF) | 0x80000000);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        root.addView(search, ui.matchWrap(8, 0, 8, 6));
        final android.widget.ListView listView = new android.widget.ListView(ctx);
        listView.setDivider(null);
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(380)));

        // rows: {kind, value, label, iso, continent}
        final List<String[]> all = new ArrayList<>();
        all.add(new String[]{"all", "", "All regions", "", ""});
        java.util.Set<String> placed = new java.util.HashSet<>();
        for (String[] cont : CONTINENT_IDS) {
            all.add(new String[]{"cont", "c:" + cont[0], cont[1], "", cont[0]});
            if (COUNTRY_LIST != null) {
                for (String[] c : COUNTRY_LIST) {
                    if (c.length > 2 && cont[0].equals(c[2])) {
                        all.add(new String[]{"country", "i:" + c[0], c[1], c[0], cont[0]});
                        placed.add(c[0]);
                    }
                }
            }
        }
        if (COUNTRY_LIST != null) {
            boolean head = false;
            for (String[] c : COUNTRY_LIST) {
                if (placed.contains(c[0])) continue;
                if (!head) { all.add(new String[]{"head", "", "Other", "", "_"}); head = true; }
                all.add(new String[]{"country", "i:" + c[0], c[1], c[0], "_"});
            }
        }
        final List<String[]> shown = new ArrayList<>();
        final android.widget.ArrayAdapter<String[]> ad = new android.widget.ArrayAdapter<String[]>(ctx, android.R.layout.simple_list_item_1, shown) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                TextView v = (TextView) super.getView(position, convertView, parent);
                String[] r = getItem(position);
                boolean country = "country".equals(r[0]);
                String flag = country ? WcaFlags.emoji(r[3]) : "";
                v.setText(WcaFlags.spanify(ctx, flag.isEmpty() ? r[2] : flag + "  " + r[2]));
                v.setTextColor(ui.safe);
                v.setTextSize(country ? 15 : 14);
                v.setTypeface(null, country || "all".equals(r[0]) ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.BOLD);
                v.setPadding(ui.dp(country ? 28 : 14), ui.dp(10), ui.dp(14), ui.dp(10));
                boolean on = !"head".equals(r[0]) && r[1].equals(compRegion);
                v.setBackground(ui.rounded(on ? ((ui.accent & 0x00FFFFFF) | 0x33000000) : 0x00000000, ui.dp(WcaUi.R_OUTER - 8)));
                return v;
            }

            @Override
            public boolean isEnabled(int position) {
                return !"head".equals(getItem(position)[0]);
            }
        };
        listView.setAdapter(ad);
        final Runnable refresh = () -> {
            String t = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            java.util.Set<String> contHit = new java.util.HashSet<>(), countryHit = new java.util.HashSet<>();
            for (String[] r : all) {
                if (!t.isEmpty() && ("cont".equals(r[0]) || "head".equals(r[0])) && r[2].toLowerCase(Locale.ROOT).contains(t)) contHit.add(r[4]);
            }
            for (String[] r : all) {
                if ("country".equals(r[0]) && (t.isEmpty() || r[2].toLowerCase(Locale.ROOT).contains(t) || contHit.contains(r[4]))) countryHit.add(r[4]);
            }
            shown.clear();
            for (String[] r : all) {
                boolean show;
                if ("all".equals(r[0])) show = t.isEmpty();
                else if ("cont".equals(r[0]) || "head".equals(r[0])) show = t.isEmpty() || contHit.contains(r[4]) || countryHit.contains(r[4]);
                else show = t.isEmpty() || r[2].toLowerCase(Locale.ROOT).contains(t) || contHit.contains(r[4]);
                if (show) shown.add(r);
            }
            ad.notifyDataSetChanged();
        };
        refresh.run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { refresh.run(); }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        final androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(ctx).setView(root).create();
        listView.setOnItemClickListener((parent, view, pos, id) -> {
            String[] r = shown.get(pos);
            if ("head".equals(r[0])) return;
            boolean changed = !r[1].equals(compRegion);
            compRegion = r[1];
            dialog.dismiss();
            if (changed) onPicked.run();
        });
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
        dialog.show();
    }

    /** Spinner rows in the card's text colour (the drop-down list keeps the system colours). */
    private android.widget.ArrayAdapter<String> filterAdapter(List<String> items) {
        android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_item, items) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(ui.safe);
                    ((TextView) v).setSingleLine(true);
                    ((TextView) v).setText(WcaFlags.spanify(requireContext(), getItem(position)));
                }
                return v;
            }

            @Override
            public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                View v = super.getDropDownView(position, convertView, parent);
                if (v instanceof TextView) {
                    // a country's flag picture next to its name
                    ((TextView) v).setText(WcaFlags.spanify(requireContext(), getItem(position)));
                }
                return v;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return ad;
    }

    private String compIndexUrl(String q, int page) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
        java.util.Date now = new java.util.Date();
        StringBuilder u = new StringBuilder(WCA + "/competition_index?page=" + page);
        u.append("&sort=").append(compTime.equals("upcoming") ? "start_date" : "-start_date");
        if (!q.isEmpty()) u.append("&q=").append(Uri.encode(q));
        if (compRegion.startsWith("c:")) u.append("&continent=").append(Uri.encode(compRegion.substring(2)));
        else if (compRegion.startsWith("i:")) u.append("&country_iso2=").append(Uri.encode(compRegion.substring(2)));
        for (String ev : compEvents) u.append("&event_ids%5B%5D=").append(Uri.encode(ev));
        if (compTime.equals("upcoming")) {
            u.append("&ongoing_and_future=").append(f.format(now));
        } else if (compTime.equals("recent")) {
            u.append("&start=").append(f.format(new java.util.Date(now.getTime() - 30L * 86400000L))).append("&end=").append(f.format(now));
        } else if (compTime.matches("\\d{4}")) {
            u.append("&start=").append(compTime).append("-01-01&end=").append(compTime).append("-12-31");
        }
        return u.toString();
    }

    private void runCompFilters(final int page) {
        if (!compsMode() || body == null) return;
        final String q = input.getText().toString().trim();
        if (!compFiltersOn() && q.length() < 2) {
            if (page == 1) {
                status.setText("Search for a competition. Star one to keep it here.");
                showCompHome();
            }
            return;
        }
        compHomeShown = false;
        final int my = ++compFilterToken;
        if (page == 1) {
            body.removeAllViews();
            status.setText("Searching...");
            body.addView(ui.loadingBlock(WcaUi.SK_RECORDS), ui.matchWrap(0, 0, 0, 0));
        }
        WcaHttp.get(compIndexUrl(q.length() >= 2 ? q : "", page), new WcaHttp.Callback() {
            @Override
            public void onSuccess(String text) {
                if (!isAdded() || my != compFilterToken) return;
                try {
                    JSONArray arr = new JSONArray(text);
                    if (page == 1) body.removeAllViews();
                    if (compMoreButton != null && compMoreButton.getParent() == body) body.removeView(compMoreButton);
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        Hit h = new Hit();
                        h.id = o.optString("id");
                        h.title = o.optString("name");
                        if (h.id.isEmpty() || h.title.isEmpty()) continue;
                        h.iso = WcaFlags.code(o.optString("country_iso2"));
                        String start = o.optString("start_date"), end = o.optString("end_date");
                        h.sub = start + (end.isEmpty() || end.equals(start) ? "" : " - " + end)
                                + (o.optString("city").isEmpty() ? "" : "  \u00B7  " + o.optString("city"));
                        LinearLayout card = ui.card(false);
                        card.addView(hitRow(h, true, true));
                        addAdaptive(body, card);
                    }
                    if (body.getChildCount() == 0) {
                        status.setText("No competitions found.");
                        return;
                    }
                    status.setText("Tap a competition to open it.");
                    if (arr.length() >= 25) {
                        compMoreButton = ui.pill("Show more", false);
                        compMoreButton.setOnClickListener(v -> {
                            ((TextView) v).setText("Loading...");
                            runCompFilters(page + 1);
                        });
                        body.addView(compMoreButton, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 8));
                    }
                    ui.recolor(body, ui.text, ui.safe);
                } catch (Exception e) {
                    status.setText("Can't read the competition list.");
                }
            }

            @Override
            public void onError(String message) {
                if (!isAdded() || my != compFilterToken) return;
                status.setText("Can't reach WCA. Check your connection.");
            }
        });
    }

    private void search() {
        hideKeyboard();
        hideSuggestions();
        if (compsMode() && compFiltersOn()) {
            runCompFilters(1);
            return;
        }
        String q = input.getText().toString().trim();
        if (q.isEmpty()) {
            status.setText(compsMode() ? "Type the name of a competition." : "Type a name or WCA ID.");
            ui.shake(input);
            return;
        }
        if (!compsMode() && WCA_ID.matcher(q).matches()) {
            loadPerson(q.toUpperCase(Locale.US));
        } else if (compsMode() && COMP_ID.matcher(q).matches()) {
            showCompetitionPage(q, q);
        } else {
            searchAll(q);
        }
    }

    private void searchAll(String q) {
        status.setText("Searching...");
        footer.setText("");
        body.removeAllViews();
        body.addView(ui.loadingBlock(WcaUi.SK_RECORDS), ui.matchWrap(0, 0, 0, 0));
        openId = null;
        compHomeShown = false;
        peopleHomeShown = false;
        fetchHits(q, (people, comps, failed) -> {
            if (!isAdded()) return;
            if (compsMode()) people.clear();
            else comps.clear();
            body.removeAllViews();
            if (failed) {
                status.setText("Can't reach WCA. Check your connection.");
                return;
            }
            addSection(body, "COMPETITORS", people, 25, false, true);
            addSection(body, "COMPETITIONS", comps, 25, true, true);
            status.setText(people.isEmpty() && comps.isEmpty()
                    ? "Nothing found."
                    : "Tap a result to open it.");
        });
    }

    // ---------------------------------------------------------------- profile

    private WcaExtras extras() {
        if (extras == null) {
            extras = new WcaExtras(requireContext(), ui, store, new WcaExtras.Host() {
                @Override
                public void back() {
                    if (isAdded()) render();
                }

                @Override
                public void openComp(String cid, String name) {
                    if (isAdded()) showCompetitionPage(cid, name);
                }

                @Override
                public String compName(String cid) {
                    return WcaResultsFragment.this.compName(cid);
                }

                @Override
                public boolean alive() {
                    return isAdded();
                }
            });
        }
        return extras;
    }

    /**
     * Adds a card to a list. On a phone it is one card per row; on a tablet or in landscape the cards go two to a row
     * (an odd last card keeps half the width instead of stretching). Cards keep their order, left to right, top to bottom.
     */
    private void addAdaptive(LinearLayout into, View card) {
        if (!isWideScreen()) {
            into.addView(card, ui.matchWrap(0, 3, 0, 3));
            return;
        }
        int n = into.getChildCount();
        if (n > 0 && "pair".equals(into.getChildAt(n - 1).getTag())) {
            LinearLayout last = (LinearLayout) into.getChildAt(n - 1);
            if (last.getChildCount() == 2 && "spacer".equals(last.getChildAt(1).getTag())) {
                last.removeViewAt(1);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = ui.dp(4);
                last.addView(card, lp);
                return;
            }
        }
        LinearLayout pair = new LinearLayout(requireContext());
        pair.setOrientation(LinearLayout.HORIZONTAL);
        pair.setBaselineAligned(false);
        pair.setTag("pair");
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        first.rightMargin = ui.dp(4);
        pair.addView(card, first);
        View spacer = new View(requireContext());
        spacer.setTag("spacer");
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);
        sp.leftMargin = ui.dp(4);
        pair.addView(spacer, sp);
        into.addView(pair, ui.matchWrap(0, 3, 0, 3));
    }

    // ---------------------------------------------------------------- arranging the competitor page

    /** True while the competitor page is being arranged (see {@link #renderEditor()}). */
    private boolean editing;
    private View draggedTile;
    private float dragScreenY;
    private boolean autoScrolling;

    /** How many columns the competitor page has on this screen: 1 on a phone, 2 on a tablet, 3 on a wide screen. */
    private int layoutColumns() {
        int w = getResources().getConfiguration().screenWidthDp;
        return w >= 960 ? 3 : w >= 720 ? 2 : 1;
    }

    private WcaLayoutModel loadLayoutModel() {
        java.util.Map<String, String> cols = new java.util.HashMap<>();
        try {
            org.json.JSONObject o = new org.json.JSONObject(layoutPrefs().getString("col", "{}"));
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                cols.put(k, o.optString(k, null));
            }
        } catch (Exception ignored) {
        }
        return new WcaLayoutModel(layoutOrder(), layoutHidden(), cols, layoutPrefs().getInt("hidden_v", 0) >= 2);
    }

    private void saveLayoutModel(WcaLayoutModel m) {
        org.json.JSONObject col = new org.json.JSONObject();
        try {
            for (java.util.Map.Entry<String, String> e : m.columns().entrySet()) col.put(e.getKey(), e.getValue());
        } catch (Exception ignored) {
        }
        layoutPrefs().edit().putString("order", android.text.TextUtils.join(",", m.order()))
                .putString("hidden", android.text.TextUtils.join(",", m.hidden()))
                .putString("col", col.toString()).putInt("hidden_v", 2).apply();
        // the arrangement travels to the website and the other devices with the next sync
        com.hatopigeon.cubictimer.sync.SyncManager.scheduleSoon(requireContext(), 2500);
    }

    private String sectionTitle(String sid) {
        for (String[] sec : SECTIONS) if (sec[0].equals(sid)) return sec[1];
        return sid;
    }

    private String sectionHint(String sid) {
        switch (sid) {
            case "card": return "Name, WCA ID, country, medals and records";
            case "top": return "Where you stand in the world, your continent and country";
            case "upcoming": return "Competitions coming up";
            case "history": return "Results, records, podiums, graph and table";
            case "pr": return "Your single and average in every event";
            case "progress": return "Your results over time";
            case "kinch": return "Kinch score across events";
            case "sor": return "Sum of ranks";
            default: return "";
        }
    }

    /**
     * The page while it is being arranged, like a phone's home screen in edit mode: every part is a tile. Press and hold
     * a tile, then drag it to another place or column; tap the eye to hide it, and tap a hidden tile to bring it back.
     * Everything is saved the moment you let go, and "Done" returns to the page.
     */
    private void renderEditor() {
        final WcaLayoutModel model = loadLayoutModel();
        final int columns = layoutColumns();
        final LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        body.addView(root, ui.matchWrap(0, 0, 0, 0));

        // A clear banner: you are arranging, here is how, and here is the way out
        LinearLayout banner = new LinearLayout(requireContext());
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(12));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor((ui.accent & 0x00FFFFFF) | 0x26000000);
        bg.setStroke(ui.dp(2), ui.accent);
        bg.setCornerRadius(ui.dp(WcaUi.R_OUTER));
        banner.setBackground(bg);
        banner.addView(ui.text("Arranging your page", 18, true, 1f));
        banner.addView(ui.text(columns == 1
                ? "Press and hold a part, then drag it up or down. Tap the eye to hide it."
                : "Press and hold a part, then drag it to another place or column. Tap the eye to hide it.", 13, false, 0.85f), ui.matchWrap(0, 4, 0, 10));
        LinearLayout buttons = new LinearLayout(requireContext());
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        TextView reset = ui.pill("Reset", false);
        reset.setOnClickListener(v -> {
            layoutPrefs().edit().clear().apply();
            com.hatopigeon.cubictimer.sync.SyncManager.scheduleSoon(requireContext(), 2500);
            render();
        });
        buttons.addView(reset, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        TextView done = ui.pill("Done", true);
        done.setOnClickListener(v -> {
            editing = false;
            render();
            scroll.post(() -> scroll.scrollTo(0, 0));
        });
        buttons.addView(done);
        banner.addView(buttons, ui.matchWrap(0, 0, 0, 0));
        root.addView(banner, ui.matchWrap(0, 4, 0, 8));

        // the columns (the same ones the page uses), then the tray of hidden parts
        final LinearLayout colsRow = new LinearLayout(requireContext());
        colsRow.setOrientation(LinearLayout.HORIZONTAL);
        colsRow.setBaselineAligned(false);
        final String[] letters = columns == 1 ? new String[]{"L"} : columns == 2 ? new String[]{"L", "R"} : new String[]{"L", "M", "R"};
        final String[] titles = columns == 1 ? new String[]{""} : columns == 2 ? new String[]{"Left", "Right"} : new String[]{"Left", "Middle", "Right"};
        final java.util.Map<String, LinearLayout> zones = new java.util.LinkedHashMap<>();
        final java.util.Map<String, LinearLayout> zoneBoxes = new java.util.LinkedHashMap<>();
        for (int i = 0; i < letters.length; i++) {
            LinearLayout box = new LinearLayout(requireContext());
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
            if (!titles[i].isEmpty()) {
                TextView t = ui.text(titles[i].toUpperCase(Locale.ROOT), 11, true, 0.7f);
                t.setPadding(ui.dp(8), ui.dp(2), 0, ui.dp(4));
                box.addView(t);
            }
            LinearLayout zone = new LinearLayout(requireContext());
            zone.setOrientation(LinearLayout.VERTICAL);
            zone.setMinimumHeight(ui.dp(96));
            zone.setTag(letters[i]);
            box.addView(zone, ui.matchWrap(0, 0, 0, 0));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            blp.leftMargin = i == 0 ? 0 : ui.dp(6);
            colsRow.addView(box, blp);
            zones.put(letters[i], zone);
            zoneBoxes.put(letters[i], box);
        }
        root.addView(colsRow, ui.matchWrap(0, 0, 0, 0));
        TextView trayTitle = ui.text("HIDDEN", 11, true, 0.7f);
        trayTitle.setPadding(ui.dp(14), ui.dp(10), 0, ui.dp(2));
        root.addView(trayTitle);
        final LinearLayout tray = new LinearLayout(requireContext());
        tray.setOrientation(LinearLayout.VERTICAL);
        tray.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(6));
        tray.setMinimumHeight(ui.dp(64));
        tray.setTag("H");
        root.addView(tray, ui.matchWrap(0, 0, 0, 12));

        final Runnable[] refill = new Runnable[1];
        final android.view.View.OnDragListener listener = (v, ev) -> {
            String zoneTag = v.getTag() instanceof String ? (String) v.getTag() : "";
            switch (ev.getAction()) {
                case android.view.DragEvent.ACTION_DRAG_STARTED:
                    return ev.getClipDescription() != null && "ztimer-part".equals(ev.getClipDescription().getLabel());
                case android.view.DragEvent.ACTION_DRAG_ENTERED:
                    dropGlow(v, true);
                    return true;
                case android.view.DragEvent.ACTION_DRAG_LOCATION: {
                    int[] loc = new int[2];
                    v.getLocationOnScreen(loc);
                    dragScreenY = loc[1] + ev.getY();
                    if (!"H".equals(zoneTag)) moveDropLine((LinearLayout) v, ev.getY());
                    return true;
                }
                case android.view.DragEvent.ACTION_DRAG_EXITED:
                    dropGlow(v, false);
                    removeDropLine((LinearLayout) v);
                    return true;
                case android.view.DragEvent.ACTION_DROP: {
                    String sid = ev.getClipData().getItemAt(0).getText().toString();
                    LinearLayout zone = (LinearLayout) v;
                    if ("H".equals(zoneTag)) {
                        model.hide(sid);
                    } else {
                        int at = dropLineIndex(zone, ev.getY());
                        String before = null;
                        int seen = 0;
                        for (int i = 0; i < zone.getChildCount(); i++) {
                            Object t = zone.getChildAt(i).getTag();
                            if (!(t instanceof String) || zone.getChildAt(i) == draggedTile) continue;
                            if (seen == at) { before = (String) t; break; }
                            seen++;
                        }
                        model.move(sid, columns == 1 ? null : zoneTag, before);
                    }
                    removeDropLine(zone);
                    dropGlow(v, false);
                    saveLayoutModel(model);
                    return true;
                }
                case android.view.DragEvent.ACTION_DRAG_ENDED:
                    dropGlow(v, false);
                    removeDropLine((LinearLayout) v);
                    if (draggedTile != null) draggedTile.setAlpha(1f);
                    draggedTile = null;
                    autoScrolling = false;
                    if (refill[0] != null && ev.getResult()) {
                        body.removeCallbacks(refill[0]);
                        body.post(refill[0]);
                    }
                    return true;
                default:
                    return false;
            }
        };
        for (LinearLayout z : zones.values()) z.setOnDragListener(listener);
        tray.setOnDragListener(listener);

        refill[0] = () -> {
            for (String letter : letters) {
                LinearLayout zone = zones.get(letter);
                zone.removeAllViews();
                List<String> ids = model.visibleIn(letter, columns);
                for (String sid : ids) zone.addView(editorTile(sid, false, model, refill), ui.matchWrap(0, 3, 0, 3));
                if (ids.isEmpty()) {
                    TextView empty = ui.text("Drop a part here", 13, false, 0.6f);
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(0, ui.dp(30), 0, ui.dp(30));
                    zone.addView(empty, ui.matchWrap(0, 0, 0, 0));
                }
            }
            tray.removeAllViews();
            List<String> off = model.hiddenList();
            for (String sid : off) tray.addView(editorTile(sid, true, model, refill), ui.matchWrap(0, 3, 0, 3));
            if (off.isEmpty()) {
                TextView none = ui.text("Nothing is hidden. Drag a part here to hide it.", 13, false, 0.6f);
                none.setGravity(Gravity.CENTER);
                none.setPadding(ui.dp(8), ui.dp(16), ui.dp(8), ui.dp(16));
                tray.addView(none, ui.matchWrap(0, 0, 0, 0));
            }
        };
        refill[0].run();
    }

    /** One part as a tile: a round badge, its name and what it shows, and an eye to hide it (or a plus to bring it back). */
    private View editorTile(final String sid, final boolean hiddenTile, final WcaLayoutModel model, final Runnable[] refill) {
        LinearLayout tile = new LinearLayout(requireContext());
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(ui.dp(10), ui.dp(10), ui.dp(6), ui.dp(10));
        tile.setTag(sid);
        // the tile sits in a box with 6dp of padding, so its corners are the box's radius minus that padding
        tile.setBackground(ui.rounded((ui.safe & 0x00FFFFFF) | (hiddenTile ? 0x10000000 : 0x22000000), ui.dp(Math.max(6, (int) WcaUi.R_OUTER - 6))));
        tile.setAlpha(hiddenTile ? 0.75f : 1f);
        TextView badge = ui.text(sectionTitle(sid).substring(0, 1), 16, true, 1f);
        badge.setGravity(Gravity.CENTER);
        badge.setTextColor(0xFFFFFFFF);
        badge.setBackground(ui.rounded(ui.accent, ui.dp(18)));
        tile.addView(badge, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)));
        LinearLayout text = new LinearLayout(requireContext());
        text.setOrientation(LinearLayout.VERTICAL);
        text.addView(ui.text(sectionTitle(sid), 15, true, 1f));
        text.addView(ui.text(sectionHint(sid), 12, false, 0.75f));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = ui.dp(10);
        tile.addView(text, tlp);
        TextView action = ui.text(hiddenTile ? "+" : "\uD83D\uDC41", 20, true, 1f);   // plus, or an eye
        action.setGravity(Gravity.CENTER);
        action.setContentDescription(hiddenTile ? "Show " + sectionTitle(sid) : "Hide " + sectionTitle(sid));
        action.setOnClickListener(v -> {
            if (hiddenTile) model.show(sid); else model.hide(sid);
            saveLayoutModel(model);
            refill[0].run();
        });
        tile.addView(action, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        tile.setOnLongClickListener(v -> {
            draggedTile = v;
            dragScreenY = 0;
            android.content.ClipData data = android.content.ClipData.newPlainText("ztimer-part", sid);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            if (v.startDragAndDrop(data, new View.DragShadowBuilder(v), v, 0)) {
                v.setAlpha(0.3f);
                startAutoScroll();
                return true;
            }
            draggedTile = null;
            return false;
        });
        return tile;
    }

    /** A soft glow on the column or tray a part is being dragged over. */
    private void dropGlow(View zone, boolean on) {
        zone.setBackground(on ? ui.rounded((ui.accent & 0x00FFFFFF) | 0x33000000, ui.dp(Math.max(6, (int) WcaUi.R_OUTER - 6))) : null);
    }

    /** The thin line that shows where a dragged part will land. */
    private static final String DROP_LINE = "dropline";

    private void removeDropLine(LinearLayout zone) {
        for (int i = zone.getChildCount() - 1; i >= 0; i--) {
            if (DROP_LINE.equals(zone.getChildAt(i).getTag())) zone.removeViewAt(i);
        }
    }

    /** The place in a column (counting only its parts) where a part dropped at height {@code y} would go. */
    private int dropLineIndex(LinearLayout zone, float y) {
        int lineH = 0;
        int linePos = -1;
        for (int i = 0; i < zone.getChildCount(); i++) {
            if (DROP_LINE.equals(zone.getChildAt(i).getTag())) {
                linePos = zone.getChildAt(i).getTop();
                lineH = zone.getChildAt(i).getHeight() + ui.dp(6);
            }
        }
        List<Float> centers = new ArrayList<>();
        for (int i = 0; i < zone.getChildCount(); i++) {
            View c = zone.getChildAt(i);
            if (!(c.getTag() instanceof String) || DROP_LINE.equals(c.getTag()) || c == draggedTile) continue;
            float center = (c.getTop() + c.getBottom()) / 2f;
            if (linePos >= 0 && c.getTop() > linePos) center -= lineH;   // the line pushes the parts below it down
            centers.add(center);
        }
        float[] arr = new float[centers.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = centers.get(i);
        return WcaLayoutModel.dropIndex(arr, y);
    }

    private void moveDropLine(LinearLayout zone, float y) {
        int want = dropLineIndex(zone, y);
        // where the line currently is, counting only parts
        int have = -1, seen = 0;
        for (int i = 0; i < zone.getChildCount(); i++) {
            View c = zone.getChildAt(i);
            if (DROP_LINE.equals(c.getTag())) { have = seen; break; }
            if (c.getTag() instanceof String && c != draggedTile) seen++;
        }
        if (have == want) return;
        removeDropLine(zone);
        View line = new View(requireContext());
        line.setTag(DROP_LINE);
        line.setBackground(ui.rounded(ui.accent, ui.dp(2)));
        int pos = 0, parts = 0;
        for (; pos < zone.getChildCount(); pos++) {
            View c = zone.getChildAt(pos);
            if (c.getTag() instanceof String && c != draggedTile) {
                if (parts == want) break;
                parts++;
            }
        }
        zone.addView(line, pos, ui.matchWrap(8, 2, 8, 2));
        line.getLayoutParams().height = ui.dp(4);
    }

    /** Scrolls the page while a part is dragged near its top or bottom edge, so far-away places can be reached. */
    private void startAutoScroll() {
        autoScrolling = true;
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!autoScrolling || scroll == null || !isAdded()) return;
                if (dragScreenY > 0) {
                    int[] loc = new int[2];
                    scroll.getLocationOnScreen(loc);
                    int zone = ui.dp(80), top = loc[1], bottom = loc[1] + scroll.getHeight();
                    if (dragScreenY < top + zone) scroll.scrollBy(0, -Math.max(4, (int) ((top + zone - dragScreenY) / zone * ui.dp(14))));
                    else if (dragScreenY > bottom - zone) scroll.scrollBy(0, Math.max(4, (int) ((dragScreenY - (bottom - zone)) / zone * ui.dp(14))));
                }
                scroll.postDelayed(this, 16);
            }
        };
        scroll.post(tick);
    }

    /** True on tablets and in landscape: wide enough for the page to use two columns, like the website. */
    private boolean isWideScreen() {
        return getResources().getConfiguration().screenWidthDp >= 720;
    }

    /** The parts of the competitor page, in their default order. */
    private static final String[][] SECTIONS = {
            {"card", "Competitor card"}, {"top", "Where you stand"}, {"upcoming", "Upcoming competitions"},
            {"history", "Previous results"}, {"pr", "Personal records"}, {"progress", "Past results"},
            {"kinch", "Kinch score"}, {"sor", "Sum of ranks"}};   // Records and Championship podiums are tabs of Previous results

    private android.content.SharedPreferences layoutPrefs() {
        return requireContext().getSharedPreferences("wca_layout", android.content.Context.MODE_PRIVATE);
    }

    private List<String> layoutOrder() {
        List<String> out = new ArrayList<>();
        String saved = layoutPrefs().getString("order", "");
        for (String k : saved.split(",")) {
            for (String[] sec : SECTIONS) if (sec[0].equals(k) && !out.contains(k)) out.add(k);
        }
        for (String[] sec : SECTIONS) if (!out.contains(sec[0])) out.add(sec[0]);
        return out;
    }

    private java.util.Set<String> layoutHidden() {
        java.util.Set<String> out = new java.util.HashSet<>();
        String saved = layoutPrefs().getString("hidden", "");
        for (String k : saved.split(",")) if (!k.isEmpty()) out.add(k);
        // Kinch score and Sum of ranks are off unless you switch them on (also for layouts saved before this)
        if (layoutPrefs().getInt("hidden_v", 0) < 2) { out.add("kinch"); out.add("sor"); }
        return out;
    }

    private void saveLayout(List<String> order, java.util.Set<String> hidden) {
        layoutPrefs().edit().putString("order", android.text.TextUtils.join(",", order))
                .putString("hidden", android.text.TextUtils.join(",", hidden)).putInt("hidden_v", 2).apply();
    }

    /** Choose what shows on the competitor page and in which order. Changes apply when the window closes. */
    private void showCustomizeDialog() {
        final List<String> order = layoutOrder();
        final java.util.Set<String> hidden = layoutHidden();
        final android.app.Dialog dialog = new android.app.Dialog(requireContext());
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        final LinearLayout card = ui.card(false);
        card.setOrientation(LinearLayout.VERTICAL);
        card.addView(ui.text("Customize this page", 20, true, 1f), ui.matchWrap(4, 2, 4, 2));
        card.addView(ui.text("Press and hold a part, or drag its grip, to move it. Switch parts on or off.", 13, false, 0.75f), ui.matchWrap(4, 0, 4, 10));

        // The parts are rows you pick up and drag (press and hold anywhere on a row, or drag the grip), like on the website.
        // The arrows stay for anyone who prefers buttons, and for accessibility.
        final androidx.recyclerview.widget.RecyclerView rv = new androidx.recyclerview.widget.RecyclerView(requireContext());
        rv.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(requireContext()));
        rv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final androidx.recyclerview.widget.ItemTouchHelper[] helper = new androidx.recyclerview.widget.ItemTouchHelper[1];

        class RowHolder extends androidx.recyclerview.widget.RecyclerView.ViewHolder {
            final TextView grip, name, up, down;
            final androidx.appcompat.widget.SwitchCompat sw;
            RowHolder(LinearLayout row, TextView grip, TextView name, TextView up, TextView down, androidx.appcompat.widget.SwitchCompat sw) {
                super(row);
                this.grip = grip; this.name = name; this.up = up; this.down = down; this.sw = sw;
            }
        }
        final androidx.recyclerview.widget.RecyclerView.Adapter<RowHolder> adapter = new androidx.recyclerview.widget.RecyclerView.Adapter<RowHolder>() {
            @NonNull
            @Override
            public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                LinearLayout row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
                // the row is a rounded block inside the card: inner radius = outer radius - padding
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor((ui.safe & 0x00FFFFFF) | 0x14000000);
                bg.setCornerRadius(ui.dp(Math.max(6, (int) WcaUi.R_OUTER - 8)));
                row.setBackground(bg);
                RecyclerView.LayoutParams rlp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = ui.dp(3);
                rlp.bottomMargin = ui.dp(3);
                row.setLayoutParams(rlp);
                final TextView grip = ui.text("\u2630", 18, true, 0.6f);
                grip.setGravity(Gravity.CENTER);
                grip.setContentDescription("Drag to move");
                row.addView(grip, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
                TextView name = ui.text("", 15, true, 1f);
                row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView up = arrowButton("\u25B2", true, null);
                TextView down = arrowButton("\u25BC", true, null);
                row.addView(up);
                row.addView(down);
                androidx.appcompat.widget.SwitchCompat sw = new androidx.appcompat.widget.SwitchCompat(requireContext());
                LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                swLp.leftMargin = ui.dp(6);
                row.addView(sw, swLp);
                final RowHolder h = new RowHolder(row, grip, name, up, down, sw);
                grip.setOnTouchListener((v, ev) -> {
                    if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && helper[0] != null) helper[0].startDrag(h);
                    return false;
                });
                return h;
            }

            @Override
            public void onBindViewHolder(@NonNull final RowHolder h, int position) {
                final String sid = order.get(position);
                String label = sid;
                for (String[] sec : SECTIONS) if (sec[0].equals(sid)) label = sec[1];
                h.name.setText(label);
                h.name.setAlpha(hidden.contains(sid) ? 0.55f : 1f);
                h.up.setAlpha(position > 0 ? 1f : 0.3f);
                h.down.setAlpha(position < order.size() - 1 ? 1f : 0.3f);
                if (position > 0) {
                    h.up.setOnClickListener(v -> moveRow(order, h.getBindingAdapterPosition(), -1, hidden, rv));
                } else {
                    h.up.setOnClickListener(null);
                }
                if (position < order.size() - 1) {
                    h.down.setOnClickListener(v -> moveRow(order, h.getBindingAdapterPosition(), 1, hidden, rv));
                } else {
                    h.down.setOnClickListener(null);
                }
                h.sw.setOnCheckedChangeListener(null);
                h.sw.setChecked(!hidden.contains(sid));
                h.sw.setOnCheckedChangeListener((b, on) -> {
                    if (on) hidden.remove(sid); else hidden.add(sid);
                    saveLayout(order, hidden);
                    h.name.setAlpha(on ? 1f : 0.55f);
                });
            }

            @Override
            public int getItemCount() {
                return order.size();
            }
        };
        rv.setAdapter(adapter);
        helper[0] = new androidx.recyclerview.widget.ItemTouchHelper(new androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
                androidx.recyclerview.widget.ItemTouchHelper.UP | androidx.recyclerview.widget.ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
                int a = from.getBindingAdapterPosition(), b = to.getBindingAdapterPosition();
                if (a < 0 || b < 0) return false;
                WcaLayout.move(order, a, b);
                adapter.notifyItemMoved(a, b);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder v, int direction) {
            }

            @Override
            public void onSelectedChanged(@Nullable RecyclerView.ViewHolder v, int state) {
                super.onSelectedChanged(v, state);
                if (state == androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_DRAG && v != null) {
                    v.itemView.setAlpha(0.9f);
                    v.itemView.setScaleX(1.02f);
                    v.itemView.setScaleY(1.02f);
                    v.itemView.setElevation(ui.dp(6));
                    v.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder v) {
                super.clearView(r, v);
                v.itemView.setAlpha(1f);
                v.itemView.setScaleX(1f);
                v.itemView.setScaleY(1f);
                v.itemView.setElevation(0f);
                saveLayout(order, hidden);        // saved when the part is dropped
                r.post(adapter::notifyDataSetChanged);   // the arrows at the top and bottom change
            }
        });
        helper[0].attachToRecyclerView(rv);
        // tall enough for every part, but never taller than the screen allows (it scrolls, and dragging scrolls it too)
        int rowH = ui.dp(58), maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        card.addView(rv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(order.size() * rowH + ui.dp(6), maxH)));
        final Runnable[] fill = new Runnable[1];
        fill[0] = adapter::notifyDataSetChanged;

        LinearLayout buttons = new LinearLayout(requireContext());
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        TextView reset = ui.pill("Reset", false);
        reset.setOnClickListener(v -> {
            layoutPrefs().edit().clear().apply();
            order.clear();
            order.addAll(layoutOrder());
            hidden.clear();
            hidden.addAll(layoutHidden());
            fill[0].run();
        });
        TextView done = ui.pill("Done", false);
        done.setOnClickListener(v -> dialog.dismiss());
        buttons.addView(reset, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        buttons.addView(done);
        card.addView(buttons, ui.matchWrap(0, 10, 0, 0));

        android.widget.FrameLayout frame = new android.widget.FrameLayout(requireContext());
        frame.setPadding(ui.dp(16), ui.dp(24), ui.dp(16), ui.dp(24));
        frame.addView(card, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(frame);
        dialog.setOnDismissListener(d -> {
            if (isAdded() && profileJson != null && onProfile) render();
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** A small round button with an arrow, dimmed when it cannot be used. */
    /** Moves a part one place up (-1) or down (+1) and saves; used by the arrow buttons. */
    private void moveRow(List<String> order, int pos, int delta, java.util.Set<String> hidden, androidx.recyclerview.widget.RecyclerView rv) {
        if (pos < 0) return;
        WcaLayout.move(order, pos, pos + delta);
        saveLayout(order, hidden);
        if (rv.getAdapter() != null) rv.getAdapter().notifyDataSetChanged();
    }

    private TextView arrowButton(String glyph, boolean enabled, View.OnClickListener click) {
        TextView t = ui.text(glyph, 14, true, enabled ? 1f : 0.3f);
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor((ui.safe & 0x00FFFFFF) | 0x14000000);
        g.setStroke(Math.max(1, ui.dp(1)), (ui.safe & 0x00FFFFFF) | 0x55000000);
        t.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34));
        lp.leftMargin = ui.dp(6);
        t.setLayoutParams(lp);
        if (enabled) t.setOnClickListener(click);
        return t;
    }

    private void addCompareButton(final String id) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView leave = ui.backArrow();
        leave.setContentDescription("Back to competitors");
        leave.setOnClickListener(v -> {
            onProfile = false;
            editing = false;
            setQuery("");
            showPeopleHome();
            scroll.post(() -> scroll.scrollTo(0, 0));
        });
        row.addView(leave);
        TextView pill = ui.pill("Compare with a friend", false);
        pill.setOnClickListener(v -> {
            onProfile = false;
            editing = false;
            status.setText("");
            footer.setText("");
            extras().showPicker(body, id);
            scroll.post(() -> scroll.scrollTo(0, 0));
        });
        row.addView(pill, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        TextView custom = ui.pill("Customize", false);
        custom.setOnClickListener(v -> {
            editing = true;
            render();
            scroll.post(() -> scroll.scrollTo(0, 0));
        });
        row.addView(custom);
        body.addView(row, ui.matchWrap(0, 4, 0, 4));
    }

    /** How this competitor did at one competition. */
    private void showSummary(String cid) {
        if (profileJson == null || resultsJson == null) {
            showCompetitionPage(cid, compName(cid));
            return;
        }
        String name = openId == null ? "" : openId;
        try {
            JSONObject p = new JSONObject(profileJson).optJSONObject("person");
            if (p != null && !p.optString("name").isEmpty()) name = p.optString("name");
            onProfile = false;
            editing = false;
            body.removeAllViews();
            status.setText("");
            footer.setText("");
            extras().showSummary(body, name, new JSONArray(resultsJson),
                    compInfo == null ? new java.util.HashMap<String, String[]>() : compInfo, cid);
            scroll.post(() -> scroll.scrollTo(0, 0));
        } catch (Exception e) {
            showCompetitionPage(cid, compName(cid));
        }
    }

    private void loadPerson(final String wcaId) {
        loadPerson(wcaId, false);
    }

    /**
     * Opens a competitor. A copy saved on the phone is shown at once; the WCA is only asked again when that copy is
     * older than ten minutes (or {@code force} is set), and then both of its answers are asked for at the same time.
     */
    private void loadPerson(final String wcaId, boolean force) {
        peopleHomeShown = false;
        status.setText("Loading " + wcaId + "...");
        footer.setText("");
        openId = wcaId;
        final String cp = store.cachedProfile(wcaId);
        final String cr = store.cachedResults(wcaId);
        final long at = store.cachedAt(wcaId);
        final boolean have = cp != null && cr != null;
        if (have) {
            show(wcaId, cp, cr, false, at);
            if (!force && System.currentTimeMillis() - at < 10 * 60 * 1000L) return;
        } else {
            body.removeAllViews();
            body.addView(ui.loadingBlock(WcaUi.SK_PROFILE), ui.matchWrap(0, 0, 0, 0));
        }
        final String[] got = new String[2];
        final int[] left = {2};
        final boolean[] bad = {false};
        for (int k = 0; k < 2; k++) {
            final int slot = k;
            String url = WCA + "/persons/" + Uri.encode(wcaId) + (k == 1 ? "/results" : "");
            WcaHttp.get(url, new WcaHttp.Callback() {
                @Override
                public void onSuccess(String text) {
                    got[slot] = text;
                    if (--left[0] > 0 || bad[0] || !isAdded()) return;
                    store.cachePerson(wcaId, got[0], got[1]);
                    if (have && got[0].equals(cp) && got[1].equals(cr)) return;
                    if (!wcaId.equals(openId)) return;
                    if (!have || onProfile) show(wcaId, got[0], got[1], false, System.currentTimeMillis());
                }

                @Override
                public void onError(String message) {
                    if (bad[0] || !isAdded()) return;
                    bad[0] = true;
                    if (!have) {
                        useCache(wcaId, message);
                    } else if (onProfile && wcaId.equals(openId)) {
                        status.setText(WcaHttp.describe(requireContext(), message) + ". Showing a saved copy from "
                                + dateTime(at) + ".");
                    }
                }
            });
        }
    }

    private void useCache(String wcaId, String error) {
        String p = store.cachedProfile(wcaId);
        String r = store.cachedResults(wcaId);
        if (p != null && r != null) {
            show(wcaId, p, r, true, store.cachedAt(wcaId));
            status.setText(WcaHttp.describe(requireContext(), error) + ". Showing a saved copy from "
                    + dateTime(store.cachedAt(wcaId)) + ".");
        } else {
            body.removeAllViews(); // the loading boxes have nothing to turn into
            String why = WcaHttp.describe(requireContext(), error);
            String hint = error.contains("403")
                    ? " WCA refused the request."
                    : (why.startsWith("No internet") ? " Connect to open " + wcaId + "."
                    : " Try again.");
            status.setText(why + "." + hint);
        }
    }

    private String dateTime(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date(ms));
    }

    private void show(String wcaId, String profile, String results, boolean cached, long time) {
        openId = wcaId;
        profileJson = profile;
        resultsJson = results;
        fromCache = cached;
        dataTime = time;
        shown = PAGE_SIZE;
        if (lastShownId == null || !lastShownId.equals(wcaId)) {
            historyEvent = null;
            progressEv = null;
            lastShownId = wcaId;
        }
        if (compInfo == null) {
            final android.content.Context appCtx = requireContext().getApplicationContext();
            WcaHttp.background(new Runnable() {
                @Override
                public void run() {
                    compInfo = WcaData.competitions(appCtx);
                }
            }, new Runnable() {
                @Override
                public void run() {
                    if (isAdded()) render();
                }
            });
        } else {
            render();
        }
    }

    // ---------------------------------------------------------------- rendering

    private void render() {
        onProfile = true;
        body.removeAllViews();
        try {
            JSONObject root = new JSONObject(profileJson);
            JSONObject person = root.optJSONObject("person");
            String name = person != null ? person.optString("name") : "";
            String id = person != null ? person.optString("wca_id") : openId;
            if (id == null || id.isEmpty()) id = openId;
            String country = person != null ? person.optString("country_iso2") : "";
            String flag = WcaFlags.emoji(country);
            store.addRecentPerson(id, name);

            // Header card: picture, name, country, WCA ID, and a row of numbers
            LinearLayout head = ui.card(false);
            final String pinId = id;
            final String pinName = name;
            LinearLayout top = new LinearLayout(requireContext());
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            final String bigUrl = WcaUi.avatarUrl(person, true);
            store.setAvatar(id, WcaUi.avatarUrl(person, false));
            android.widget.FrameLayout pic = ui.avatar(name.isEmpty() ? id : name, bigUrl, 76);
            ui.makeZoomable(pic, bigUrl);
            top.addView(pic, ui.lp(ui.dp(76), ui.dp(76), 0, 0, 14, 0));
            LinearLayout info = new LinearLayout(requireContext());
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(ui.text(name.isEmpty() ? id : name, 20, true, 1f));
            String countryName = WcaCompPage.countryName(WcaFlags.code(country));
            if (!countryName.isEmpty()) {
                info.addView(ui.text((flag.isEmpty() ? "" : flag + " ") + countryName, 14, false, 0.9f),
                        ui.matchWrap(0, 2, 0, 0));
            }
            info.addView(ui.text(id, 13, false, 0.7f), ui.matchWrap(0, 2, 0, 0));
            top.addView(info, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 4, 0));
            ((LinearLayout.LayoutParams) info.getLayoutParams()).weight = 1f;

            LinearLayout actions = new LinearLayout(requireContext());
            actions.setOrientation(LinearLayout.VERTICAL);
            final android.widget.ImageView star = ui.circleButton(store.isPinned(pinId)
                    ? R.drawable.ic_wca_star_filled : R.drawable.ic_wca_star_outline, 22, STAR_YELLOW);
            star.setContentDescription("Star this competitor");
            star.setOnClickListener(v -> {
                boolean now = store.togglePinned(pinId, pinName);
                if (store.isFavoritePerson(pinId) != now) store.toggleFavoritePerson(pinId);
                star.setImageDrawable(ui.tinted(now ? R.drawable.ic_wca_star_filled
                        : R.drawable.ic_wca_star_outline, 24, STAR_YELLOW));
                ui.pop(star);
                renderPinned();
            });
            actions.addView(star);
            android.widget.ImageView refreshIcon = ui.circleButton(R.drawable.ic_wca_refresh, 22, ui.safe);
            ((LinearLayout.LayoutParams) refreshIcon.getLayoutParams()).topMargin = ui.dp(8);
            refreshIcon.setContentDescription("Refresh");
            refreshIcon.setOnClickListener(v -> {
                ui.spinOnce(refreshIcon);
                loadPerson(pinId, true);
            });
            actions.addView(refreshIcon);
            top.addView(actions);
            head.addView(top);

            // Row 1 always has two equal boxes; row 2 (medals, records) keeps the same box size even when only one exists.
            LinearLayout stats = new LinearLayout(requireContext());
            stats.setOrientation(LinearLayout.HORIZONTAL);
            int comps = root.optInt("competition_count", -1);
            stats.addView(statBox(comps >= 0 ? String.valueOf(comps) : "-", "competitions", ""), statLp());
            stats.addView(statBox(String.valueOf(completedSolves(resultsJson)), "completed solves", ""), statLp());
            head.addView(stats, ui.matchWrap(0, 14, 0, 0));

            JSONObject medals = root.optJSONObject("medals");
            JSONObject recs = root.optJSONObject("records");
            boolean hasMedals = medals != null && medals.optInt("total", 0) > 0;
            boolean hasRecs = recs != null && recs.optInt("total", 0) > 0;
            if (hasMedals || hasRecs) {
                LinearLayout row2 = new LinearLayout(requireContext());
                row2.setOrientation(LinearLayout.HORIZONTAL);
                if (hasMedals) {
                    LinearLayout m = new LinearLayout(requireContext());
                    m.setOrientation(LinearLayout.HORIZONTAL);
                    m.setGravity(Gravity.CENTER);
                    m.addView(ui.medalCount(1, medals.optInt("gold"), 15));
                    m.addView(ui.medalCount(2, medals.optInt("silver"), 15));
                    m.addView(ui.medalCount(3, medals.optInt("bronze"), 15));
                    row2.addView(symbolBox(m, "medals"), statLp());
                } else {
                    row2.addView(new View(requireContext()), statLp());
                }
                if (hasRecs) {
                    LinearLayout r = new LinearLayout(requireContext());
                    r.setOrientation(LinearLayout.HORIZONTAL);
                    r.setGravity(Gravity.CENTER);
                    if (recs.optInt("world") > 0) r.addView(ui.recordCount("WR", recs.optInt("world"), 15));
                    if (recs.optInt("continental") > 0) r.addView(ui.recordCount("CR", recs.optInt("continental"), 15));
                    if (recs.optInt("national") > 0) r.addView(ui.recordCount("NR", recs.optInt("national"), 15));
                    row2.addView(symbolBox(r, "records"), statLp());
                } else {
                    row2.addView(new View(requireContext()), statLp());
                }
                head.addView(row2, ui.matchWrap(0, 6, 0, 0));
            }
            // Career (like the WCA site: this year minus the year in the WCA ID) and gender, which the website shows too
            LinearLayout row3 = new LinearLayout(requireContext());
            row3.setOrientation(LinearLayout.HORIZONTAL);
            int startYear = 0;
            try { startYear = Integer.parseInt(id.substring(0, 4)); } catch (Exception ignored) { }
            int career = startYear > 1900 ? Math.max(0, java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - startYear) : 0;
            row3.addView(statBox(career + (career == 1 ? " year" : " years"), "career", ""), statLp());
            String genderRaw = person != null ? person.optString("gender", "") : "";
            String genderTxt = "m".equalsIgnoreCase(genderRaw) ? "Male" : "f".equalsIgnoreCase(genderRaw) ? "Female" : "o".equalsIgnoreCase(genderRaw) ? "Other" : "";
            if (!genderTxt.isEmpty()) row3.addView(statBox(genderTxt, "gender", ""), statLp());
            else row3.addView(new View(requireContext()), statLp());
            head.addView(row3, ui.matchWrap(0, 6, 0, 0));
            final LinearLayout headCard = head;

            if (fromCache) {
                status.setText("");
                footer.setText("Saved copy \u00B7 " + dateTime(dataTime));
            } else {
                status.setText("");
                footer.setText("Live from WCA \u00B7 " + dateTime(dataTime));
            }

            JSONArray allResults = new JSONArray(resultsJson);
            List<WcaStats.Comp> walked = WcaStats.walk(allResults, compInfo);
            final String idF = id;
            final JSONObject prJson = root.optJSONObject("personal_records");
            final JSONObject personF = person;
            if (!editing) addCompareButton(idF);
            // Every part of this page can be moved and switched off (see "Customize"), so each one is a small block of its own.
            java.util.Map<String, Runnable> parts = new java.util.HashMap<>();
            parts.put("card", () -> body.addView(headCard, ui.matchWrap(0, 4, 0, 4)));
            parts.put("top", () -> addTopCard(prJson, country));
            parts.put("upcoming", () -> addUpcomingCard(idF, country));
            parts.put("history", () -> addHistory(allResults, country));
            parts.put("pr", () -> addPersonalRecords(prJson));
            parts.put("progress", () -> addProgressCard(walked));
            parts.put("kinch", () -> extras().addKinchCard(body, prJson));
            parts.put("sor", () -> extras().addSumRanksCard(body, personF, prJson));
            if (editing) {
                renderEditor();
                return;
            }
            // The page is laid out in the columns the arrangement asks for: one on a phone, two on a tablet, three on a wide
            // screen. The editor below uses exactly the same columns, so the page looks the way it was arranged.
            WcaLayoutModel model = loadLayoutModel();
            int columns = layoutColumns();
            if (columns == 1) {
                for (String sid : model.visibleIn("L", 1)) {
                    Runnable r = parts.get(sid);
                    if (r != null) r.run();
                }
            } else {
                LinearLayout cols = new LinearLayout(requireContext());
                cols.setOrientation(LinearLayout.HORIZONTAL);
                cols.setBaselineAligned(false);
                String[] letters = columns == 2 ? new String[]{"L", "R"} : new String[]{"L", "M", "R"};
                LinearLayout saved = body;
                body.addView(cols, ui.matchWrap(0, 0, 0, 0));
                int added = 0;
                for (String letter : letters) {
                    List<String> ids = model.visibleIn(letter, columns);
                    if (ids.isEmpty()) continue;      // an empty column gives its room to the others
                    LinearLayout column = new LinearLayout(requireContext());
                    column.setOrientation(LinearLayout.VERTICAL);
                    float weight = columns == 2 ? ("L".equals(letter) ? 4f : 6f) : ("R".equals(letter) ? 4f : 3f);
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
                    clp.leftMargin = added == 0 ? 0 : ui.dp(6);
                    cols.addView(column, clp);
                    added++;
                    for (String sid : ids) {
                        Runnable r = parts.get(sid);
                        if (r == null) continue;
                        body = column;
                        try {
                            r.run();
                        } finally {
                            body = saved;
                        }
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            status.setText("Couldn't read data for " + openId + ".");
        }
    }


    // ---------------------------------------------------------------- streak, top %, progress

    private TextView kicker(String s) {
        TextView t = ui.text(s, 11, true, 1f);
        t.setTextColor(0xFFE8590C);
        return t;
    }

    /** A round row of event icons for choosing an event. */
    private TextView eventPill(String ev, boolean selected) {
        TextView t = ui.pill("", selected);
        ui.setEventIcon(t, ev, 22, ui.safe);
        t.setCompoundDrawablePadding(0);   // no text, so no gap: the icon sits in the middle
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        t.setMinWidth(ui.dp(44));
        return t;
    }

    /** Top % in the world, the continent and the country, for the event picked on the card. */
    private void addTopCard(JSONObject pr, final String iso) {
        if (pr == null || pr.length() == 0) return;
        final List<String> evs = new ArrayList<>();
        Iterator<String> it = pr.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject e = pr.optJSONObject(k);
            if (e == null) continue;
            JSONObject s1 = e.optJSONObject("single");
            JSONObject a1 = e.optJSONObject("average");
            if ((s1 != null && s1.optLong("best") > 0) || (a1 != null && a1.optLong("best") > 0)) evs.add(k);
        }
        if (evs.isEmpty()) return;
        Collections.sort(evs, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return WcaFormat.eventOrder(a) - WcaFormat.eventOrder(b);
            }
        });
        final String[] pickEv = {evs.contains("333") ? "333" : evs.get(0)};
        final boolean[] pickAvg = {false};
        final int[] token = {0};
        final String[] contHolder = {null};

        final LinearLayout card = ui.card(false);
        card.addView(kicker("WHERE YOU STAND"));
        final android.widget.HorizontalScrollView evScroll = new android.widget.HorizontalScrollView(requireContext());
        evScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout evRow = new LinearLayout(requireContext());
        evRow.setOrientation(LinearLayout.HORIZONTAL);
        evScroll.addView(evRow);
        card.addView(evScroll, ui.matchWrap(0, 8, 0, 0));
        final LinearLayout typeRow = new LinearLayout(requireContext());
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(typeRow, ui.matchWrap(0, 8, 0, 0));
        final LinearLayout tiles = new LinearLayout(requireContext());
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(tiles, ui.matchWrap(0, 10, 0, 0));

        final Runnable[] draw = new Runnable[1];
        draw[0] = new Runnable() {
            @Override
            public void run() {
                final int my = ++token[0];
                evRow.removeAllViews();
                typeRow.removeAllViews();
                tiles.removeAllViews();
                for (final String ev : evs) {
                    TextView pill = eventPill(ev, ev.equals(pickEv[0]));
                    pill.setOnClickListener(v -> {
                        pickEv[0] = ev;
                        JSONObject o = pr.optJSONObject(ev);
                        JSONObject sOk = o == null ? null : o.optJSONObject("single");
                        JSONObject aOk = o == null ? null : o.optJSONObject("average");
                        boolean hasS = sOk != null && sOk.optLong("best") > 0;
                        boolean hasA = aOk != null && aOk.optLong("best") > 0;
                        if (pickAvg[0] && !hasA) pickAvg[0] = false;
                        if (!pickAvg[0] && !hasS) pickAvg[0] = true;
                        draw[0].run();
                    });
                    evRow.addView(pill, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 6, 0));
                }
                JSONObject cur = pr.optJSONObject(pickEv[0]);
                final String[] kinds = {"single", "average"};
                final String[] kindNames = {"Single", "Average"};
                for (int i = 0; i < 2; i++) {
                    JSONObject r = cur == null ? null : cur.optJSONObject(kinds[i]);
                    if (r == null || r.optLong("best") <= 0) continue;
                    final boolean avg = i == 1;
                    TextView pill = ui.pill(kindNames[i], avg == pickAvg[0]);
                    pill.setOnClickListener(v -> {
                        pickAvg[0] = avg;
                        draw[0].run();
                    });
                    typeRow.addView(pill, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
                }
                final String type = pickAvg[0] ? "average" : "single";
                JSONObject rec = cur == null ? null : cur.optJSONObject(type);
                String[] names = {"WORLD", "CONTINENT", countryLabel(iso)};
                String[] keys = {"world_rank", "continent_rank", "country_rank"};
                int[] colors = {0xFF5A9A10, 0xFF0B84BD, 0xFFD9730A};
                for (int i = 0; i < 3; i++) {
                    final int kind = i;
                    final int rank = rec == null ? -1 : rec.optInt(keys[i], -1);
                    LinearLayout tile = new LinearLayout(requireContext());
                    tile.setOrientation(LinearLayout.VERTICAL);
                    tile.setPadding(0, 0, ui.dp(6), ui.dp(2));
                    // A coloured bar on top, like the other site: green world, blue continent, orange country
                    View bar = new View(requireContext());
                    bar.setBackgroundColor(colors[i]);
                    tile.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(3)));
                    final TextView nm = ui.text(names[i], 11, true, 0.65f);
                    final TextView big = ui.text(rank > 0 ? WcaStats.ordinal(rank) : "-", 21, true, 1f);
                    big.setTextColor(colors[i]);
                    final TextView small = ui.text(rank > 0 ? "ranked" : "No ranking", 11, false, 0.7f);
                    tile.addView(nm, ui.matchWrap(0, 8, 0, 0));
                    tile.addView(big, ui.matchWrap(0, 4, 0, 2));
                    tile.addView(small);
                    LinearLayout.LayoutParams tlp = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, i == 2 ? 0 : 8, 0);
                    tlp.weight = 1f;
                    tiles.addView(tile, tlp);
                    if (rank <= 0) continue;
                    final WcaStats.Total gotTotal = new WcaStats.Total() {
                        @Override
                        public void got(long total) {
                            if (!isAdded() || my != token[0]) return;
                            if (total < rank) {
                                small.setText("No % yet \u00B7 tap to retry");
                                small.setOnClickListener(v -> draw[0].run());
                                return;
                            }
                            big.setText("Top " + WcaStats.topPercent(rank, total) + "%");
                            small.setText(WcaStats.ordinal(rank) + " of " + WcaStats.abbr(total) + " cubers");
                        }
                    };
                    final String evNow = pickEv[0];
                    if (kind == 0) {
                        WcaStats.fetchTotal("world", type, evNow, gotTotal);
                    } else if (kind == 2) {
                        if (iso != null && iso.length() == 2) {
                            WcaStats.fetchTotal(iso.toUpperCase(Locale.US), type, evNow, gotTotal);
                        }
                    } else {
                        WcaStats.continentOf(iso, new WcaStats.Str() {
                            @Override
                            public void got(String slug) {
                                if (!isAdded() || my != token[0] || slug.isEmpty()) return;
                                nm.setText(WcaStats.continentName(slug).toUpperCase(Locale.US));
                                WcaStats.fetchTotal(slug, type, evNow, gotTotal);
                            }
                        });
                    }
                }
            }
        };
        draw[0].run();
        body.addView(card, ui.matchWrap(0, 4, 0, 4));
    }

    private static String countryLabel(String iso) {
        if (iso == null || iso.length() != 2) return "COUNTRY";
        String n = new Locale("", iso).getDisplayCountry(Locale.ENGLISH);
        return (n == null || n.isEmpty() ? iso : n).toUpperCase(Locale.US);
    }

    /** A readable name for a competition: its name when known, otherwise its ID. */
    private String compLabel(String id) {
        String[] x = compInfo == null ? null : compInfo.get(id);
        return x != null && x.length > 0 && x[0] != null && !x[0].isEmpty() ? x[0] : id;
    }

    private String compInfoDate(String id) {
        String[] x = compInfo == null ? null : compInfo.get(id);
        return x != null && x.length > 1 && x[1] != null ? x[1] : "";
    }

    /** Progress in each event over the competitions, as a graph (smooth, zoomable, tap a point) or a table. */
    private void addProgressCard(final List<WcaStats.Comp> comps) {
        addProgressCard(comps, null);
    }

    /**
     * @param fixedMode null for the Past results card (it has its own Graph / Table switch); "graph" or "table" for the
     *                  Graph and Table tabs of Previous results, which show the same data in one fixed view.
     */
    private void addProgressCard(final List<WcaStats.Comp> comps, final String fixedMode) {
        final List<String> evs = new ArrayList<>();
        for (WcaStats.Comp c : comps) {
            for (WcaStats.EvRow r : c.ev) {
                if ((r.hs || r.ha) && !"333mbf".equals(r.ev) && !evs.contains(r.ev)) evs.add(r.ev);
            }
        }
        if (evs.isEmpty()) {
            if (fixedMode != null) body.addView(ui.text("No results to show yet.", 14, false, 0.85f), ui.matchWrap(0, 8, 0, 0));
            return;
        }
        Collections.sort(evs, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return WcaFormat.eventOrder(a) - WcaFormat.eventOrder(b);
            }
        });
        if (progressEv == null || !evs.contains(progressEv)) progressEv = evs.contains("333") ? "333" : evs.get(0);

        final LinearLayout card = ui.card(false);
        card.addView(kicker("PAST RESULTS"));
        final android.widget.HorizontalScrollView evScroll = new android.widget.HorizontalScrollView(requireContext());
        evScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout evRow = new LinearLayout(requireContext());
        evRow.setOrientation(LinearLayout.HORIZONTAL);
        evScroll.addView(evRow);
        card.addView(evScroll, ui.matchWrap(0, 8, 0, 0));
        final LinearLayout modeRow = new LinearLayout(requireContext());
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(modeRow, ui.matchWrap(0, 8, 0, 0));
        final LinearLayout holder = new LinearLayout(requireContext());
        holder.setOrientation(LinearLayout.VERTICAL);
        card.addView(holder, ui.matchWrap(0, 8, 0, 0));

        final Runnable[] draw = new Runnable[1];
        draw[0] = new Runnable() {
            @Override
            public void run() {
                evRow.removeAllViews();
                modeRow.removeAllViews();
                holder.removeAllViews();
                for (final String ev : evs) {
                    TextView pill = eventPill(ev, ev.equals(progressEv));
                    pill.setOnClickListener(v -> {
                        progressEv = ev;
                        draw[0].run();
                    });
                    evRow.addView(pill, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 6, 0));
                }
                String[] modes = {"Graph", "Table"};
                for (int i = 0; i < 2 && fixedMode == null; i++) {
                    final boolean table = i == 1;
                    TextView pill = ui.pill(modes[i], table == progressTable);
                    pill.setOnClickListener(v -> {
                        progressTable = table;
                        draw[0].run();
                    });
                    modeRow.addView(pill, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
                }
                final List<WcaStats.Pt> pts = WcaStats.points(comps, progressEv);
                final boolean showAvg = !"333fm".equals(progressEv);
                final boolean asTable = fixedMode != null ? "table".equals(fixedMode) : progressTable;
                if (asTable) {
                    drawProgressTable(holder, pts, showAvg);
                } else if (pts.size() < 2) {
                    holder.addView(ui.text("Not enough data to show a graph for this event. It needs results from at least two competitions.",
                            14, false, 0.85f));
                } else {
                    drawProgressGraph(holder, pts, showAvg);
                }
            }
        };
        draw[0].run();
        body.addView(card, ui.matchWrap(0, 4, 0, 4));
    }

    private void drawProgressGraph(LinearLayout holder, final List<WcaStats.Pt> pts, final boolean showAvg) {
        // What the lines are
        android.text.SpannableStringBuilder key = new android.text.SpannableStringBuilder();
        int a0 = key.length();
        key.append("\u2014\u2014 Single");
        key.setSpan(new android.text.style.ForegroundColorSpan(0xFF2EA043), a0, key.length(), 0);
        if (showAvg) {
            key.append("     ");
            int a1 = key.length();
            key.append("- - - Average");
            key.setSpan(new android.text.style.ForegroundColorSpan(0xFF8A90A8), a1, key.length(), 0);
        }
        TextView legend = ui.text("", 12, true, 0.9f);
        legend.setText(key);
        holder.addView(legend, ui.matchWrap(0, 0, 0, 6));

        final WcaProgressChart chart = new WcaProgressChart(requireContext());
        chart.setData(pts, progressEv, showAvg, ui.safe);
        final TextView detail = ui.text("Tap a point to see that competition. Pinch or double tap to zoom, drag to move.",
                13, false, 0.85f);
        chart.setNamer(id -> new String[]{compLabel(id), compInfoDate(id)});
        chart.setOnSelect(index -> detail.setText(index < 0 ? "Tap a point to see that competition. Pinch to zoom, drag to move." : ""));
        holder.addView(chart, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(250)));

        holder.addView(detail, ui.matchWrap(0, 2, 0, 0));
    }

    private void drawProgressTable(LinearLayout holder, List<WcaStats.Pt> pts, boolean showAvg) {
        if (pts.isEmpty()) {
            holder.addView(ui.text("No results in this event yet.", 14, false, 0.85f));
            return;
        }
        holder.addView(tableRow("Competition", "Single", showAvg ? "Average" : "", true));
        for (int i = pts.size() - 1; i >= 0; i--) {
            WcaStats.Pt p = pts.get(i);
            holder.addView(tableRow(compLabel(p.id),
                    (p.cs > 0 ? WcaFormat.formatResult(p.cs, progressEv, false) : "-") + (p.ns ? "  PB" : ""),
                    showAvg ? (p.ca > 0 ? WcaFormat.formatResult(p.ca, progressEv, true) : "-") + (p.na ? "  PB" : "") : "",
                    false));
        }
        holder.addView(ui.text("PB = a new personal best at that competition", 12, false, 0.75f), ui.matchWrap(0, 6, 0, 0));
    }

    private View tableRow(String a, String b, String c, boolean head) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView ta = ui.text(a, 13, head, head ? 0.7f : 1f);
        LinearLayout.LayoutParams la = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 8, 6);
        la.weight = 1f;
        row.addView(ta, la);
        TextView tb = ui.text(b, 13, true, head ? 0.7f : 1f);
        tb.setGravity(Gravity.END);
        row.addView(tb, ui.lp(ui.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0));
        TextView tc = ui.text(c, 13, true, head ? 0.7f : 1f);
        tc.setGravity(Gravity.END);
        row.addView(tc, ui.lp(ui.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0));
        return row;
    }

    /**
     * Upcoming competitions the competitor is registered for, in every country. A scheduled job reads the public
     * registration lists of all upcoming WCA competitions into the ZTimer database; this asks it for one WCA ID.
     */
    private void addUpcomingCard(final String wcaId, final String iso) {
        if (wcaId == null || wcaId.isEmpty()) return;
        final LinearLayout card = ui.card(false);
        card.addView(kicker("UPCOMING COMPETITIONS"));
        final LinearLayout list = new LinearLayout(requireContext());
        list.setOrientation(LinearLayout.VERTICAL);
        list.addView(ui.text("Loading\u2026", 13, false, 0.8f));
        card.addView(list, ui.matchWrap(0, 6, 0, 0));
        body.addView(card, ui.matchWrap(0, 4, 0, 4));
        final String shownFor = wcaId;
        WcaStats.upcomingFromServer(requireContext().getApplicationContext(), wcaId, (found, syncedAt, error) -> {
            if (!isAdded() || !shownFor.equals(lastShownId) || list.getParent() == null) return;
            list.removeAllViews();
            if (error != null) {
                list.addView(ui.text(error, 13, false, 0.8f));
                return;
            }
            if (found.isEmpty()) {
                list.addView(ui.text("Not registered for any upcoming competition.", 13, false, 0.8f));
                return;
            }
            for (final String[] c : found) {
                LinearLayout row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, ui.dp(6), 0, ui.dp(6));
                String f = WcaFlags.emoji(c[4]);
                row.addView(ui.text((f.isEmpty() ? "" : f + " ") + c[1], 15, true, 1f));
                row.addView(ui.text(c[2] + (c[3].equals(c[2]) || c[3].isEmpty() ? "" : " \u2013 " + c[3])
                        + (c[5].isEmpty() ? "" : "  \u00B7  " + c[5]), 12, false, 0.75f));
                if (!c[6].isEmpty()) row.addView(ui.text(c[6], 12, false, 0.65f));
                // A competition that has not started has no live results, so this opens its own page
                row.setOnClickListener(v -> showCompetitionPage(c[0], c[1]));
                list.addView(row);
            }
            list.addView(ui.text("Registrations are read from the WCA a few times a day.", 11, false, 0.6f));
        });
    }

    /** Number of solves that were not DNF/DNS, from the person's results. */
    private static int completedSolves(String resultsJson) {
        int n = 0;
        try {
            JSONArray arr = new JSONArray(resultsJson);
            for (int i = 0; i < arr.length(); i++) {
                JSONArray at = arr.getJSONObject(i).optJSONArray("attempts");
                if (at == null) continue;
                for (int k = 0; k < at.length(); k++) if (at.optLong(k) > 0) n++;
            }
        } catch (Exception ignored) {
        }
        return n;
    }

    /** A stat box that holds symbols (medals, record badges) with a small label under them. */
    private View symbolBox(View symbols, String label) {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(10));
        box.setBackground(ui.rounded(androidx.core.graphics.ColorUtils.blendARGB(ui.itemBg, ui.safe, 0.08f), ui.dp(10)));
        box.addView(symbols, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(30)));
        TextView l = ui.text(label, 11, false, 0.75f);
        l.setTextColor(ui.safe);
        l.setAlpha(0.75f);
        box.addView(l);
        return box;
    }

    private LinearLayout.LayoutParams statLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(ui.dp(3), 0, ui.dp(3), 0);
        return lp;
    }

    private View statBox(String value, String label, String sub) {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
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
        if (!sub.isEmpty()) {
            TextView sb = ui.text(sub, 10, false, 0.6f);
            sb.setTextColor(ui.safe);
            sb.setAlpha(0.6f);
            sb.setGravity(Gravity.CENTER);
            box.addView(sb);
        }
        return box;
    }

    private String rankText(JSONObject o) {
        StringBuilder sb = new StringBuilder();
        int n = o.optInt("country_rank", -1);
        int c = o.optInt("continent_rank", -1);
        int w = o.optInt("world_rank", -1);
        if (n > 0) sb.append("NR ").append(n);
        if (c > 0) sb.append(sb.length() > 0 ? ", " : "").append("CR ").append(c);
        if (w > 0) sb.append(sb.length() > 0 ? ", " : "").append("WR ").append(w);
        return sb.toString();
    }

    private void addPersonalRecords(JSONObject pr) {
        if (pr == null || pr.length() == 0) return;
        List<String> ids = new ArrayList<>();
        Iterator<String> it = pr.keys();
        while (it.hasNext()) ids.add(it.next());
        Collections.sort(ids, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return WcaFormat.eventOrder(a) - WcaFormat.eventOrder(b);
            }
        });
        body.addView(ui.label("Personal records", 18, true), ui.matchWrap(0, 12, 0, 6));
        LinearLayout card = ui.card(false);
        card.setPadding(0, 0, 0, 0);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(requireContext());
        LinearLayout table = new LinearLayout(requireContext());
        table.setOrientation(LinearLayout.VERTICAL);
        hs.addView(table);
        String[] heads = {"Event", "NR", "CR", "WR", "Single", "Average", "WR", "CR", "NR"};
        int[] widths = {176, 64, 64, 64, 84, 84, 64, 64, 64};
        LinearLayout hrow = tableRow(0);
        for (int i = 0; i < heads.length; i++) hrow.addView(prCell(heads[i], widths[i], true, i == 0, false));
        table.addView(hrow);
        int n = 0;
        for (String ev : ids) {
            JSONObject e = pr.optJSONObject(ev);
            if (e == null) continue;
            JSONObject single = e.optJSONObject("single");
            JSONObject avg = e.optJSONObject("average");
            LinearLayout line = tableRow(n++ % 2 == 0 ? 3 : 2);
            TextView title = ui.text(WcaFormat.eventName(ev), 14, false, 1f);
            ui.setEventIcon(title, ev, 20, ui.safe);
            title.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(widths[0]), ViewGroup.LayoutParams.WRAP_CONTENT));
            line.addView(title);
            boolean hasS = single != null && single.optLong("best") != 0;
            boolean hasA = avg != null && avg.optLong("best") != 0;
            line.addView(prCell(hasS ? rankOf(single, "country_rank") : "", widths[1], false, false, isOne(single, "country_rank")));
            line.addView(prCell(hasS ? rankOf(single, "continent_rank") : "", widths[2], false, false, isOne(single, "continent_rank")));
            line.addView(prCell(hasS ? rankOf(single, "world_rank") : "", widths[3], false, false, isOne(single, "world_rank")));
            line.addView(prCell(hasS ? WcaFormat.formatResult(single.optLong("best"), ev, false) : "", widths[4], true, false, false));
            line.addView(prCell(hasA ? WcaFormat.formatResult(avg.optLong("best"), ev, true) : "", widths[5], true, false, false));
            line.addView(prCell(hasA ? rankOf(avg, "world_rank") : "", widths[6], false, false, isOne(avg, "world_rank")));
            line.addView(prCell(hasA ? rankOf(avg, "continent_rank") : "", widths[7], false, false, isOne(avg, "continent_rank")));
            line.addView(prCell(hasA ? rankOf(avg, "country_rank") : "", widths[8], false, false, isOne(avg, "country_rank")));
            table.addView(line);
        }
        card.addView(hs);
        body.addView(card, ui.matchWrap(0, 4, 0, 4));
    }

    private static String rankOf(JSONObject o, String key) {
        int v = o == null ? -1 : o.optInt(key, -1);
        return v > 0 ? String.valueOf(v) : "";
    }

    private static boolean isOne(JSONObject o, String key) {
        return o != null && o.optInt(key, -1) == 1;
    }

    /** A cell of the personal records table. Ranks are grey; 1st is orange and the rest of the top ten green. */
    private TextView prCell(String s, int widthDp, boolean bold, boolean left, boolean record) {
        TextView t = ui.text(s, 14, bold, 1f);
        t.setGravity(left ? Gravity.START : Gravity.END);
        t.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT));
        t.setPadding(0, 0, ui.dp(10), 0);
        if (!bold && !left && !s.isEmpty()) {
            int v = -1;
            try {
                v = Integer.parseInt(s.trim());
            } catch (Exception ignored) {
            }
            // Like the WCA website: 1st is orange, the rest of the top ten green, anything else plain grey
            if (v == 1) t.setTextColor(0xFFFF9E80);
            else if (v > 1 && v <= 10) t.setTextColor(0xFF4CAF50);
            else t.setAlpha(0.65f);
        }
        return t;
    }

    // ---------------------------------------------------------------- records and championship podiums

    private String compName(String cid) {
        return compInfo != null && compInfo.containsKey(cid) ? compInfo.get(cid)[0] : cid;
    }

    private String compDate(String cid) {
        return compInfo != null && compInfo.containsKey(cid) ? compInfo.get(cid)[1] : "";
    }

    private TextView compLink(final String cid, int widthDp) {
        final String cname = compName(cid);
        TextView link = cell(cname, widthDp, false);
        link.setTextColor(0xFFE8531F);
        link.setPaintFlags(link.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        link.setOnClickListener(v -> showSummary(cid));
        return link;
    }

    private View iconBox(android.graphics.drawable.Drawable d, int widthDp) {
        android.widget.ImageView iv = new android.widget.ImageView(requireContext());
        iv.setImageDrawable(d);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        iv.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(widthDp), ui.dp(26)));
        return iv;
    }

    /** Every result that set a world, continental or national record (rows tagged WR, CR, NR...). */
    private boolean showRecordsTable = false, showPodiumsTable = false;

    /** A heading that shows or hides its table when tapped. */
    private boolean tabMode = false;   // true while Records / Championship podiums are drawn as a tab (no collapsible heading)

    private void addToggleSection(String title, final View content, final boolean podiums) {
        if (tabMode) { body.addView(content, ui.matchWrap(0, 4, 0, 0)); return; }
        final TextView head = ui.label("", 18, true);
        final String t = title;
        final Runnable apply = () -> {
            boolean on = podiums ? showPodiumsTable : showRecordsTable;
            head.setText(t + (on ? "  \u25B4" : "  \u25BE"));
            content.setVisibility(on ? View.VISIBLE : View.GONE);
        };
        head.setOnClickListener(v -> {
            if (podiums) showPodiumsTable = !showPodiumsTable; else showRecordsTable = !showRecordsTable;
            apply.run();
        });
        apply.run();
        body.addView(head, ui.matchWrap(0, 12, 0, 6));
        body.addView(content, ui.matchWrap(0, 0, 0, 0));
    }

    private void addRecordsList(JSONArray results) {
        List<JSONObject> rows = new ArrayList<>();
        List<String> tags = new ArrayList<>();
        List<Boolean> isAvg = new ArrayList<>();
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.optJSONObject(i);
            if (r == null) continue;
            String st = regionTag(r, "regional_single_record");
            String at = regionTag(r, "regional_average_record");
            if (!st.isEmpty()) { rows.add(r); tags.add(st); isAvg.add(false); }
            if (!at.isEmpty()) { rows.add(r); tags.add(at); isAvg.add(true); }
        }
        if (rows.isEmpty()) return;
        Integer[] order = new Integer[rows.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        final List<JSONObject> fr = rows;
        Arrays.sort(order, (x, y) -> {
            int c = compDate(fr.get(y).optString("competition_id")).compareTo(compDate(fr.get(x).optString("competition_id")));
            if (c != 0) return c;
            return WcaFormat.eventOrder(fr.get(x).optString("event_id")) - WcaFormat.eventOrder(fr.get(y).optString("event_id"));
        });
        LinearLayout wrap = new LinearLayout(requireContext());
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout card = ui.card(false);
        card.setPadding(0, 0, 0, 0);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(requireContext());
        LinearLayout table = new LinearLayout(requireContext());
        table.setOrientation(LinearLayout.VERTICAL);
        hs.addView(table);
        LinearLayout header = tableRow(0);
        header.addView(cell("", 52, true));
        header.addView(cell("Event", 44, true));
        header.addView(cell("Type", 76, true));
        header.addView(cell("Result", 96, true));
        header.addView(cell("Competition", 220, true));
        table.addView(header);
        int shownRows = Math.min(order.length, 30);
        for (int k = 0; k < shownRows; k++) {
            int i = order[k];
            JSONObject r = rows.get(i);
            String ev = r.optString("event_id");
            boolean avg = isAvg.get(i);
            LinearLayout line = tableRow(k % 2 == 0 ? 2 : 3);
            LinearLayout chip = new LinearLayout(requireContext());
            chip.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));
            chip.addView(ui.badge(tags.get(i)));
            line.addView(chip);
            line.addView(iconBox(ui.eventIcon(ev, 22, ui.safe), 44));
            line.addView(cell(avg ? "Average" : "Single", 76, false));
            line.addView(cell(WcaFormat.formatResult(r.optLong(avg ? "average" : "best"), ev, avg), 96, true));
            line.addView(compLink(r.optString("competition_id"), 220));
            table.addView(line);
        }
        card.addView(hs);
        wrap.addView(card, ui.matchWrap(0, 4, 0, 4));
        if (order.length > shownRows) {
            wrap.addView(ui.text("+" + (order.length - shownRows) + " older", 12, false, 0.7f),
                    ui.matchWrap(4, 2, 4, 4));
        }
        addToggleSection("Records", wrap, false);
    }

    private static final String[][] DEMONYMS = {
            {"PH", "philippine", "philippines", "filipino"}, {"ID", "indonesia", "indonesian"},
            {"MY", "malaysia", "malaysian"}, {"SG", "singapore"}, {"TH", "thai", "thailand"},
            {"VN", "vietnam", "vietnamese"}, {"JP", "japan", "japanese"}, {"KR", "korea", "korean"},
            {"IN", "india", "indian"}, {"AU", "australia", "australian"}, {"NZ", "new zealand"},
            {"US", "usa", "united states", "american"}, {"CA", "canada", "canadian"},
            {"MX", "mexico", "mexican"}, {"BR", "brazil", "brazilian"}, {"AR", "argentina", "argentine"},
            {"CL", "chile", "chilean"}, {"CO", "colombia", "colombian"}, {"PE", "peru", "peruvian"},
            {"GB", "uk", "united kingdom", "british"}, {"IE", "ireland", "irish"}, {"FR", "france", "french"},
            {"DE", "germany", "german"}, {"ES", "spain", "spanish"}, {"IT", "italy", "italian"},
            {"PL", "poland", "polish"}, {"NL", "netherlands", "dutch"}, {"BE", "belgium", "belgian"},
            {"SE", "sweden", "swedish"}, {"NO", "norway", "norwegian"}, {"FI", "finland", "finnish"},
            {"DK", "denmark", "danish"}, {"CZ", "czech"}, {"TR", "turkey", "turkish"},
            {"UA", "ukraine", "ukrainian"}, {"RU", "russia", "russian"}, {"CN", "china", "chinese"},
            {"HK", "hong kong"}, {"TW", "taiwan"}, {"ZA", "south africa", "south african"},
            {"EG", "egypt", "egyptian"}, {"NG", "nigeria", "nigerian"}
    };

    /**
     * The WCA data this app reads does not say which competitions are championships, so this goes by
     * the competition's name: World, continental, or the person's own national championship.
     * Returns 0 for none, otherwise 1 world, 2 continental, 3 national.
     */
    private static int championshipLevel(String name, String personIso) {
        String n = name.toLowerCase(Locale.US);
        if (!n.contains("championship")) return 0;
        if (n.contains("world championship") || n.contains("world rubik")) return 1;
        String[] conts = {"asian championship", "european championship", "african championship",
                "north american championship", "south american championship", "oceanian championship",
                "latin american championship", "asia championship", "europe championship"};
        for (String c : conts) if (n.contains(c)) return 2;
        if (n.contains("national championship") || n.contains("nationals")) return 3;
        String iso = personIso == null ? "" : personIso.toUpperCase(Locale.US);
        for (String[] d : DEMONYMS) {
            if (!d[0].equals(iso)) continue;
            for (int i = 1; i < d.length; i++) {
                if (n.matches(".*\\b" + java.util.regex.Pattern.quote(d[i]) + "\\b.*championship.*")) return 3;
            }
        }
        return 0;
    }

    /** Top-three finishes in the final of a World, continental or national championship. */
    private void addChampionshipPodiums(JSONArray results, String personIso) {
        List<JSONObject> rows = new ArrayList<>();
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.optJSONObject(i);
            if (r == null) continue;
            String rt = r.optString("round_type_id");
            int pos = r.optInt("pos", 0);
            if (!(rt.equals("f") || rt.equals("c")) || pos < 1 || pos > 3) continue;
            if (r.optLong("best") <= 0) continue;
            if (championshipLevel(compName(r.optString("competition_id")), personIso) == 0) continue;
            rows.add(r);
        }
        if (rows.isEmpty()) return;
        Collections.sort(rows, (x, y) -> {
            int c = compDate(y.optString("competition_id")).compareTo(compDate(x.optString("competition_id")));
            if (c != 0) return c;
            return WcaFormat.eventOrder(x.optString("event_id")) - WcaFormat.eventOrder(y.optString("event_id"));
        });
        LinearLayout wrap = new LinearLayout(requireContext());
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout card = ui.card(false);
        card.setPadding(0, 0, 0, 0);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(requireContext());
        LinearLayout table = new LinearLayout(requireContext());
        table.setOrientation(LinearLayout.VERTICAL);
        hs.addView(table);
        LinearLayout header = tableRow(0);
        header.addView(cell("", 44, true));
        header.addView(cell("Event", 44, true));
        header.addView(cell("Single", 92, true));
        header.addView(cell("Average", 92, true));
        header.addView(cell("Championship", 220, true));
        table.addView(header);
        for (int k = 0; k < rows.size(); k++) {
            JSONObject r = rows.get(k);
            String ev = r.optString("event_id");
            LinearLayout line = tableRow(k % 2 == 0 ? 2 : 3);
            line.addView(iconBox(ui.medalIcon(r.optInt("pos"), 24), 44));
            line.addView(iconBox(ui.eventIcon(ev, 22, ui.safe), 44));
            line.addView(cell(WcaFormat.formatResult(r.optLong("best"), ev, false), 92, true));
            line.addView(cell(r.optLong("average") > 0 ? WcaFormat.formatResult(r.optLong("average"), ev, true) : "", 92, true));
            line.addView(compLink(r.optString("competition_id"), 220));
            table.addView(line);
        }
        card.addView(hs);
        wrap.addView(card, ui.matchWrap(0, 4, 0, 4));
        addToggleSection("Championship podiums", wrap, true);
    }

    private static final int W_COMP = 190, W_ROUND = 112, W_PLACE = 56, W_SINGLE = 100, W_AVG = 100, W_SOLVES = 290;

    private LinearLayout historyBox;
    private JSONArray historyResults;

    private String historyTab = "results";
    private String historyIso = "";

    private void addHistory(JSONArray results, String personIso) {
        historyResults = results;
        historyIso = personIso == null ? "" : personIso;
        historyBox = new LinearLayout(requireContext());
        historyBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(historyBox, ui.matchWrap(0, 0, 0, 0));
        refillHistory();
    }

    /** Rebuilds only the Previous results block, so the other tables keep their state. */
    private void refillHistory() {
        LinearLayout saved = body;
        body = historyBox;
        try {
            historyBox.removeAllViews();
            buildHistory(historyResults);
        } catch (Exception ignored) {
        } finally {
            body = saved;
        }
    }

    private void buildHistory(JSONArray results) throws Exception {
        List<JSONObject> all = new ArrayList<>();
        java.util.Set<String> evSet = new java.util.HashSet<>();
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.getJSONObject(i);
            if (r.optString("competition_id").isEmpty()) continue;
            all.add(r);
            evSet.add(r.optString("event_id"));
        }
        List<String> events = new ArrayList<>(evSet);
        Collections.sort(events, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return WcaFormat.eventOrder(a) - WcaFormat.eventOrder(b);
            }
        });
        if (events.isEmpty()) return;
        if (historyEvent == null || !events.contains(historyEvent)) {
            historyEvent = events.contains("333") ? "333" : events.get(0);
        }

        body.addView(ui.label("Previous results", 18, true), ui.matchWrap(0, 14, 0, 6));

        // Tabs, like the WCA website: Results | Records | Championship podiums
        boolean hasRecs = false, hasPods = false;
        for (JSONObject r : all) {
            if (!regionTag(r, "regional_single_record").isEmpty() || !regionTag(r, "regional_average_record").isEmpty()) hasRecs = true;
            String rt = r.optString("round_type_id");
            int pos = r.optInt("pos", 0);
            if ((rt.equals("f") || rt.equals("c")) && pos >= 1 && pos <= 3 && r.optLong("best") > 0
                    && championshipLevel(compName(r.optString("competition_id")), historyIso) != 0) hasPods = true;
        }
        if ((historyTab.equals("records") && !hasRecs) || (historyTab.equals("podiums") && !hasPods)) historyTab = "results";
        {
            // The tabs are always there: Results, Records and Podiums as before, plus Graph and Table (the Past results
            // graph and table, built from the same results)
            LinearLayout tabs = new LinearLayout(requireContext());
            tabs.setOrientation(LinearLayout.HORIZONTAL);
            String[][] defs = {{"results", "Results"}, {"records", "Records"}, {"podiums", "Championship podiums"}, {"graph", "Graph"}, {"table", "Table"}};
            for (final String[] d : defs) {
                if (d[0].equals("records") && !hasRecs) continue;
                if (d[0].equals("podiums") && !hasPods) continue;
                TextView t = ui.pill(d[1], d[0].equals(historyTab));
                t.setOnClickListener(v -> { historyTab = d[0]; shown = PAGE_SIZE; refillHistory(); });
                tabs.addView(t, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40), 0, 0, 6, 0));
            }
            android.widget.HorizontalScrollView tabScroll = new android.widget.HorizontalScrollView(requireContext());
            tabScroll.setHorizontalScrollBarEnabled(false);
            tabScroll.addView(tabs);
            body.addView(tabScroll, ui.matchWrap(0, 0, 0, 6));
        }
        if (historyTab.equals("graph") || historyTab.equals("table")) {
            addProgressCard(WcaStats.walk(results, compInfo == null ? new java.util.HashMap<String, String[]>() : compInfo), historyTab);
            return;
        }
        if (historyTab.equals("records") || historyTab.equals("podiums")) {
            tabMode = true;
            try {
                if (historyTab.equals("records")) addRecordsList(results); else addChampionshipPodiums(results, historyIso);
            } finally {
                tabMode = false;
            }
            return;
        }

        // Event picker: one icon per event the person has results in.
        android.widget.HorizontalScrollView pickScroll = new android.widget.HorizontalScrollView(requireContext());
        pickScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout pick = new LinearLayout(requireContext());
        pick.setOrientation(LinearLayout.HORIZONTAL);
        pick.setGravity(Gravity.CENTER_VERTICAL);
        pickScroll.addView(pick);
        for (final String evId : events) {
            View item;
            boolean sel = evId.equals(historyEvent);
            android.graphics.drawable.Drawable ic = ui.eventIcon(evId, 28, ui.text);
            if (ic != null) {
                android.widget.ImageView iv = new android.widget.ImageView(requireContext());
                iv.setImageDrawable(ic);
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER);
                iv.setAlpha(sel ? 1f : 0.35f);
                iv.setContentDescription(WcaFormat.eventName(evId));
                item = iv;
            } else {
                item = ui.pill(WcaFormat.eventName(evId), sel);
            }
            item.setOnClickListener(v -> {
                historyEvent = evId;
                shown = PAGE_SIZE;
                refillHistory();
            });
            pick.addView(item, ui.lp(ui.dp(44), ui.dp(44), 0, 0, 4, 0));
        }
        body.addView(pickScroll, ui.matchWrap(0, 0, 0, 6));

        // Rows for the chosen event, newest competition first and the final before earlier rounds.
        final Map<String, String[]> info = compInfo;
        List<JSONObject> rows = new ArrayList<>();
        for (JSONObject r : all) if (historyEvent.equals(r.optString("event_id"))) rows.add(r);
        Collections.sort(rows, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                String ia = a.optString("competition_id"), ib = b.optString("competition_id");
                String da = info != null && info.containsKey(ia) ? info.get(ia)[1] : "9999-99-99";
                String db = info != null && info.containsKey(ib) ? info.get(ib)[1] : "9999-99-99";
                int c = db.compareTo(da);
                if (c != 0) return c;
                c = ib.compareTo(ia);
                if (c != 0) return c;
                return WcaFormat.roundRank(b.optString("round_type_id"))
                        - WcaFormat.roundRank(a.optString("round_type_id"));
            }
        });
        // A result is a personal record when it beat everything the person did before it.
        final Map<String, boolean[]> prFlags = new java.util.HashMap<>();
        List<JSONObject> chron = new ArrayList<>(rows);
        Collections.sort(chron, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                String ia = a.optString("competition_id"), ib = b.optString("competition_id");
                String da = info != null && info.containsKey(ia) ? info.get(ia)[1] : "9999-99-99";
                String db = info != null && info.containsKey(ib) ? info.get(ib)[1] : "9999-99-99";
                int c = da.compareTo(db);
                if (c != 0) return c;
                c = ia.compareTo(ib);
                if (c != 0) return c;
                return WcaFormat.roundRank(a.optString("round_type_id"))
                        - WcaFormat.roundRank(b.optString("round_type_id"));
            }
        });
        long bestSingle = 0, bestAverage = 0;
        for (JSONObject r : chron) {
            boolean[] f = new boolean[2];
            long b = r.optLong("best");
            long a = r.optLong("average");
            if (b > 0 && (bestSingle == 0 || b < bestSingle)) {
                f[0] = true;
                bestSingle = b;
            }
            if (a > 0 && (bestAverage == 0 || a < bestAverage)) {
                f[1] = true;
                bestAverage = a;
            }
            prFlags.put(r.optString("competition_id") + "|" + r.optString("round_type_id"), f);
        }

        int limit = Math.min(shown, rows.size());
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            String cid = rows.get(i).optString("competition_id");
            if (!ids.contains(cid)) ids.add(cid);
        }
        fetchMissingComps(ids);

        LinearLayout card = ui.card(false);
        card.setPadding(0, 0, 0, 0);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(requireContext());
        LinearLayout table = new LinearLayout(requireContext());
        table.setOrientation(LinearLayout.VERTICAL);
        hs.addView(table);

        LinearLayout header = tableRow(0);
        header.addView(cell("Competition", W_COMP, true));
        header.addView(cell("Round", W_ROUND, true));
        header.addView(cell("Place", W_PLACE, true));
        header.addView(cell("Single", W_SINGLE, true));
        header.addView(cell("Average", W_AVG, true));
        header.addView(cell("Solves", W_SOLVES, true));
        table.addView(header);

        LinearLayout evRow = tableRow(1);
        TextView evName = ui.text(WcaFormat.eventName(historyEvent), 14, true, 1f);
        ui.setEventIcon(evName, historyEvent, 20, ui.safe);
        evRow.addView(evName);
        table.addView(evRow);

        String lastComp = "";
        for (int i = 0; i < limit; i++) {
            JSONObject r = rows.get(i);
            final String cid = r.optString("competition_id");
            String ev = r.optString("event_id");
            LinearLayout line = tableRow(i % 2 == 0 ? 2 : 3);
            if (cid.equals(lastComp)) {
                line.addView(cell("", W_COMP, false));
            } else {
                String cname = info != null && info.containsKey(cid) ? info.get(cid)[0] : cid;
                TextView link = cell(cname, W_COMP, false);
                link.setTextColor(0xFFE8531F);
                link.setPaintFlags(link.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
                final String linkName = cname;
                link.setOnClickListener(v -> showCompetitionPage(cid, linkName));
                line.addView(link);
            }
            lastComp = cid;
            line.addView(cell(WcaFormat.roundName(r.optString("round_type_id")), W_ROUND, false));
            int pos = r.optInt("pos", 0);
            line.addView(cell(pos > 0 ? String.valueOf(pos) : "", W_PLACE, false));
            boolean[] pr = prFlags.get(cid + "|" + r.optString("round_type_id"));
            String sTag = regionTag(r, "regional_single_record");
            String aTag = regionTag(r, "regional_average_record");
            if (sTag.isEmpty() && pr != null && pr[0]) sTag = "PR";
            if (aTag.isEmpty() && pr != null && pr[1]) aTag = "PR";
            line.addView(resultCell(WcaFormat.formatResult(r.optLong("best"), ev, false), sTag, W_SINGLE));
            line.addView(resultCell(WcaFormat.formatResult(r.optLong("average"), ev, true), aTag, W_AVG));
            line.addView(cell(solvesText(r.optJSONArray("attempts"), ev), W_SOLVES, false));
            table.addView(line);
        }
        card.addView(hs);
        body.addView(card, ui.matchWrap(0, 4, 0, 4));

        if (limit < rows.size()) {
            TextView more = ui.pill("Show more (" + (rows.size() - limit) + " left)", false);
            more.setOnClickListener(v -> {
                shown += PAGE_SIZE;
                refillHistory();
            });
            body.addView(more, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 8));
        }
        body.addView(ui.text("Tap a competition name to open its page. Results come from the WCA website "
                + "each time you open or refresh a competitor.", 12, false, 0.7f), ui.matchWrap(4, 4, 4, 6));
    }

    /** kind: 0 header, 1 event title, 2 and 3 alternating result rows. */
    private LinearLayout tableRow(int kind) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(12), ui.dp(kind == 0 ? 10 : 8), ui.dp(12), ui.dp(kind == 0 ? 10 : 8));
        if (kind == 1 || kind == 3) {
            row.setBackgroundColor(androidx.core.graphics.ColorUtils.blendARGB(ui.itemBg, ui.itemText, 0.07f));
        }
        return row;
    }

    private TextView cell(String s, int widthDp, boolean bold) {
        TextView t = ui.text(s, 14, bold, 1f);
        t.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT));
        t.setPadding(0, 0, ui.dp(8), 0);
        return t;
    }

    private View resultCell(String value, String tag, int widthDp) {
        if (value.isEmpty()) return cell("", widthDp, false);
        LinearLayout f = ui.resultCell("", value, tag, 14, true, true);
        f.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT));
        return f;
    }

    /** WR, NR or a continental tag like AsR from a results row; PR and empty values give "". */
    private static String regionTag(JSONObject r, String key) {
        if (!r.has(key) || r.isNull(key)) return "";
        String v = r.optString(key, "").trim();
        if (v.isEmpty() || "null".equalsIgnoreCase(v)) return "";
        String u = v.toUpperCase(Locale.US);
        if (u.equals("WR") || u.equals("NR") || u.equals("CR")) return u;
        if (u.endsWith("R") && u.length() <= 3) return v;
        return "";
    }

    /** All solves in order; on a five-solve average the best and the worst are in brackets. */
    private static String solvesText(JSONArray at, String ev) {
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
            for (int i = 0; i < n; i++) {
                if (v[i] > 0 && (bi < 0 || v[i] < v[bi])) bi = i;
            }
            for (int i = n - 1; i >= 0; i--) {
                if (i == bi) continue;
                if (wi < 0) { wi = i; continue; }
                boolean iBad = v[i] < 0, wBad = v[wi] < 0;
                if (iBad && !wBad) wi = i;
                else if (iBad == wBad && !iBad && v[i] > v[wi]) wi = i;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            String t = WcaFormat.formatResult(v[i], ev, false);
            if (t.isEmpty()) continue;
            if (sb.length() > 0) sb.append("  ");
            sb.append(i == bi || i == wi ? "(" + t + ")" : t);
        }
        return sb.toString();
    }

    /** Opens the competition in the WCA Live tab, or on the WCA website if the tab cannot be found. */
    private void openCompetition(String cid, String name) {
        store.setPendingComp(cid, name);
        View pager = requireActivity().findViewById(R.id.pager);
        if (pager instanceof androidx.viewpager.widget.ViewPager) {
            WcaHostFragment.open(this, WcaHostFragment.SUB_LIVE);
        } else {
            store.takePendingComp();
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.worldcubeassociation.org/competitions/" + Uri.encode(cid))));
        }
    }

    /** Looks up names and dates of competitions that are newer than the bundled export. */
    private void fetchMissingComps(List<String> ids) {
        if (compInfo == null) return;
        int started = 0;
        for (final String cid : ids) {
            if (compInfo.containsKey(cid) || pendingComps.contains(cid) || failedComps.contains(cid)) continue;
            if (started >= 10) break;
            started++;
            pendingComps.add(cid);
            WcaHttp.get(WCA + "/competitions/" + Uri.encode(cid), new WcaHttp.Callback() {
                @Override
                public void onSuccess(String text) {
                    pendingComps.remove(cid);
                    try {
                        JSONObject o = new JSONObject(text);
                        String name = o.optString("name");
                        String date = o.optString("start_date");
                        if (!name.isEmpty() && !date.isEmpty()) {
                            compInfo.put(cid, new String[]{name, date});
                            compInfoChanged = true;
                        } else {
                            failedComps.add(cid);
                        }
                    } catch (Exception e) {
                        failedComps.add(cid);
                    }
                    finishCompLookups();
                }

                @Override
                public void onError(String message) {
                    pendingComps.remove(cid);
                    failedComps.add(cid);
                    finishCompLookups();
                }
            });
        }
    }

    private void finishCompLookups() {
        if (pendingComps.isEmpty() && compInfoChanged && isAdded()) {
            compInfoChanged = false;
            render();
        }
    }

    // ---------------------------------------------------------------- competitions home (starred and recent)

    private static String compSignature(List<String[]> a, List<String[]> b) {
        StringBuilder sb = new StringBuilder();
        for (String[] c : a) sb.append(c[0]).append('|').append(c[1]).append(';');
        sb.append('#');
        for (String[] c : b) sb.append(c[0]).append('|').append(c[1]).append(';');
        return sb.toString();
    }

    /** What the Competitions page shows when nothing is searched: starred competitions, then recent ones. */
    /** Which list the Competitions home shows: 0 = starred, 1 = recent (-1 = choose when first shown). */
    private int compHomeTab = -1;

    private void showCompHome() {
        if (body == null) return;
        compHomeShown = true;
        openId = null;
        body.removeAllViews();
        footer.setText("");
        List<String[]> starred = store.getComps("fav_comps");
        List<String[]> recent = store.getComps("recent_comps");
        compHomeSig = compSignature(starred, recent);
        // The Starred / Recent bar is always there, also on the very first visit when both lists are still empty
        status.setText(starred.isEmpty() && recent.isEmpty() ? "Search for a competition. Star one to keep it here." : "");
        if (compHomeTab < 0) compHomeTab = 1;   // Recent first
        body.addView(compHomeTabs(), ui.matchWrap(0, 0, 0, 8));
        List<String[]> shown = compHomeTab == 0 ? starred : recent;
        if (shown.isEmpty()) {
            body.addView(ui.text(compHomeTab == 0 ? "Nothing starred yet. Tap the star on a competition to keep it here."
                    : "No recent competitions yet.", 13, false, 0.8f), ui.matchWrap(4, 6, 4, 6));
        }
        for (String[] c : shown) {
            addAdaptive(body, compCard(c[0], c[1].isEmpty() ? c[0] : c[1]));
        }
    }

    /** Starred / Recent bar, styled like the tabs in WCA Live. */
    private View compHomeTabs() {
        return homeTabs(compHomeTab, mode -> {
            compHomeTab = mode;
            showCompHome();
        });
    }

    private interface TabPick {
        void pick(int mode);
    }

    private View homeTabs(final int current, final TabPick pick) {
        LinearLayout bar = new LinearLayout(requireContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(ui.rounded(ui.itemBg, ui.dp(8)));
        String[] names = {"Starred", "Recent"};
        for (int i = 0; i < names.length; i++) {
            final int mode = i;
            LinearLayout col = new LinearLayout(requireContext());
            col.setOrientation(LinearLayout.VERTICAL);
            TextView t = ui.text(names[i], 13, true, 1f);
            t.setTextColor(ui.itemText);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(ui.dp(2), ui.dp(12), ui.dp(2), ui.dp(10));
            t.setAlpha(i == current ? 1f : 0.6f);
            View line = new View(requireContext());
            line.setBackgroundColor(i == current ? 0xFFE91E63 : 0x00000000);
            col.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            col.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(3)));
            col.setOnClickListener(v -> pick.pick(mode));
            bar.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return bar;
    }

    // ---------------------------------------------------------------- competitors home (starred and recent)

    /** Which list the Competitors home shows: 0 = starred, 1 = recent (recent first, like the Competitions page). */
    private static final int STAR_YELLOW = 0xFFFFB300;

    private int peopleHomeTab = 1;
    private boolean peopleHomeShown = false;
    private String peopleHomeSig = "";

    private void showPeopleHome() {
        if (body == null) return;
        peopleHomeShown = true;
        onProfile = false;
            editing = false;
        openId = null;
        body.removeAllViews();
        footer.setText("");
        List<String[]> starred = store.getPinned();
        List<String[]> recent = store.getComps("recent_people");
        peopleHomeSig = compSignature(starred, recent);
        status.setText(starred.isEmpty() && recent.isEmpty()
                ? "Search a name or WCA ID. Star a profile to keep it here." : "");
        // The Starred / Recent bar is always there, also on the very first visit when both lists are still empty
        body.addView(homeTabs(peopleHomeTab, mode -> {
            peopleHomeTab = mode;
            showPeopleHome();
        }), ui.matchWrap(0, 0, 0, 8));
        List<String[]> shown = peopleHomeTab == 0 ? starred : recent;
        if (shown.isEmpty()) {
            body.addView(ui.text(peopleHomeTab == 0 ? "Nothing starred yet. Tap the star on a competitor to keep them here."
                    : "No recent competitors yet.", 13, false, 0.8f), ui.matchWrap(4, 6, 4, 6));
        }
        for (String[] c : shown) {
            addAdaptive(body, personCard(c[0], c[1].isEmpty() ? c[0] : c[1]));
        }
    }

    private void refreshPeopleHome() {
        if (!peopleHomeShown || body == null || !isAdded()) return;
        String sig = compSignature(store.getPinned(), store.getComps("recent_people"));
        if (sig.equals(peopleHomeSig)) return;
        showPeopleHome();
    }

    /** A competitor card the same size and layout as the competition cards: picture, name, country and ID, star. */
    private View personCard(final String id, final String name) {
        LinearLayout card = ui.card(false);
        LinearLayout top = new LinearLayout(requireContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        final android.widget.FrameLayout holder = new android.widget.FrameLayout(requireContext());
        String cached = store.getAvatar(id);
        holder.addView(ui.avatar(name, cached, 44), new android.widget.FrameLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        top.addView(holder, ui.lp(ui.dp(44), ui.dp(44), 0, 0, 12, 0));
        if (cached.isEmpty()) {
            // not seen with a picture yet: look the competitor up once and keep the address
            fetchHits(id, (people, comps, failed) -> {
                if (!isAdded()) return;
                for (Hit h : people) {
                    if (h.id.equalsIgnoreCase(id) && !h.avatar.isEmpty()) {
                        holder.removeAllViews();
                        holder.addView(ui.avatar(name, h.avatar, 44), new android.widget.FrameLayout.LayoutParams(ui.dp(44), ui.dp(44)));
                        break;
                    }
                }
            });
        }
        LinearLayout mid = new LinearLayout(requireContext());
        mid.setOrientation(LinearLayout.VERTICAL);
        final TextView title = ui.text(name, 16, true, 1f);
        mid.addView(title);
        mid.addView(ui.text(id, 13, false, 0.8f), ui.matchWrap(0, 1, 0, 0));
        top.addView(mid, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        ((LinearLayout.LayoutParams) mid.getLayoutParams()).weight = 1f;
        if (name.equals(id)) {
            WcaNames.lookup(id, (wcaId, nm, iso) -> {
                if (isAdded() && nm != null && !nm.isEmpty()) title.setText(WcaFlags.emoji(iso) + " " + nm);
            });
        }
        final android.widget.ImageView star = ui.circleButton(store.isPinned(id)
                ? R.drawable.ic_wca_star_filled : R.drawable.ic_wca_star_outline, 22, STAR_YELLOW);
        star.setOnClickListener(v -> {
            boolean now = store.togglePinned(id, name);
            if (store.isFavoritePerson(id) != now) store.toggleFavoritePerson(id);
            star.setImageDrawable(ui.tinted(now ? R.drawable.ic_wca_star_filled
                    : R.drawable.ic_wca_star_outline, 22, STAR_YELLOW));
            ui.pop(star);
            if (peopleHomeTab == 0) showPeopleHome();
        });
        top.addView(star);
        card.addView(top);
        card.setOnClickListener(v -> {
            setQuery(id);
            loadPerson(id);
        });
        return card;
    }

    /** A competition card the same size and layout as the ones in WCA Live: flag, name, dates, star. */
    private View compCard(final String id, final String name) {
        LinearLayout card = ui.card(false);
        LinearLayout top = new LinearLayout(requireContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        final TextView flag = ui.text("", 26, false, 1f);
        flag.setGravity(Gravity.CENTER);
        top.addView(flag, ui.lp(ui.dp(44), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        WcaNames.lookupCompCountry(id, (cid, iso) -> {
            if (isAdded()) flag.setText(WcaFlags.emoji(iso));
        });
        LinearLayout mid = new LinearLayout(requireContext());
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.addView(ui.text(name, 16, true, 1f));
        String when = prettyDate(compDate(id));
        if (!when.isEmpty()) mid.addView(ui.text(when, 13, false, 0.8f));
        top.addView(mid, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        ((LinearLayout.LayoutParams) mid.getLayoutParams()).weight = 1f;
        final android.widget.ImageView star = ui.circleButton(store.isFavoriteComp(id)
                ? R.drawable.ic_wca_star_filled : R.drawable.ic_wca_star_outline, 22, STAR_YELLOW);
        star.setOnClickListener(v -> {
            store.toggleFavoriteComp(id, name);
            star.setImageDrawable(ui.tinted(store.isFavoriteComp(id)
                    ? R.drawable.ic_wca_star_filled : R.drawable.ic_wca_star_outline, 24, STAR_YELLOW));
            ui.pop(star);
            if (compHomeTab == 0) showCompHome();
        });
        top.addView(star);
        card.addView(top);
        card.setOnClickListener(v -> showCompetitionPage(id, name));
        return card;
    }

    /** 2026-12-04 -> Dec 4, 2026 (empty when the date is not known). */
    private static String prettyDate(String iso) {
        if (iso == null || iso.length() < 10) return "";
        try {
            java.util.Date d = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso.substring(0, 10));
            return new java.text.SimpleDateFormat("MMM d, yyyy", Locale.US).format(d);
        } catch (Exception e) {
            return "";
        }
    }

    /** Redraws the home list when starred or recent competitions changed (for example after starring one in WCA Live). */
    private void refreshCompHome() {
        if (!compHomeShown || body == null || !isAdded()) return;
        String sig = compSignature(store.getComps("fav_comps"), store.getComps("recent_comps"));
        if (sig.equals(compHomeSig)) return;
        showCompHome();
    }

    // ---------------------------------------------------------------- competition page

    /** The competition page: details, competitors and psych sheets, events, schedule and podiums. */
    private void showCompetitionPage(final String cid, final String name) {
        onProfile = false;
            editing = false;
        compHomeShown = false;
        store.addRecentComp(cid, name);
        body.removeAllViews();
        status.setText("");
        footer.setText("");
        // Same header and tabs as the competition in WCA Live: back, name, star, refresh, then two tabs.
        LinearLayout header = new LinearLayout(requireContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView back = ui.backArrow();
        back.setOnClickListener(v -> {
            if (compsMode()) {
                status.setText("Search for a competition. Star one to keep it here.");
                showCompHome();
            } else {
                render();
            }
        });
        header.addView(back);
        final TextView title = ui.text(name, 18, true, 1f);
        header.addView(title, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        WcaNames.lookupCompCountry(cid, (cId, cIso) -> {
            if (!isAdded() || cIso == null || cIso.isEmpty()) return;
            String f2 = WcaFlags.emoji(cIso);
            if (!f2.isEmpty()) title.setText(f2 + " " + name);
        });
        ((LinearLayout.LayoutParams) title.getLayoutParams()).weight = 1f;
        final android.widget.ImageView star = ui.iconButton(store.isFavoriteComp(cid)
                ? R.drawable.ic_wca_star_filled : R.drawable.ic_wca_star_outline, 24, STAR_YELLOW);
        star.setOnClickListener(v -> {
            store.toggleFavoriteComp(cid, name);
            star.setImageDrawable(ui.tinted(store.isFavoriteComp(cid)
                    ? R.drawable.ic_wca_star_filled : R.drawable.ic_wca_star_outline, 24, STAR_YELLOW));
            ui.pop(star);
        });
        header.addView(star);
        final WcaCompPage[] holder = new WcaCompPage[1];
        android.widget.ImageView refresh = ui.iconButton(R.drawable.ic_wca_refresh, 24, ui.text);
        refresh.setOnClickListener(v -> {
            ui.spinOnce(refresh);
            if (holder[0] != null) holder[0].reload();
        });
        header.addView(refresh);
        body.addView(header, ui.matchWrap(0, 0, 0, 6));
        LinearLayout modeRow = new LinearLayout(requireContext());
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView live = ui.pill("Live results", false);
        live.setOnClickListener(v -> openCompetition(cid, name));
        modeRow.addView(live, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        modeRow.addView(ui.pill("Competition", true));
        body.addView(modeRow, ui.matchWrap(0, 0, 0, 6));
        WcaCompPage page = new WcaCompPage(requireContext(), cid, name, id -> {
            if (compsMode()) {
                // People live on the Competitors page
                store.setPendingPerson(id);
                WcaHostFragment.open(this, WcaHostFragment.SUB_COMPETITORS);
            } else {
                setQuery(id);
                loadPerson(id);
                scroll.smoothScrollTo(0, 0);
            }
        }, null);
        holder[0] = page;
        body.addView(page.view(), ui.matchWrap(0, 0, 0, 0));
        scroll.post(() -> scroll.scrollTo(0, 0));
    }
}
