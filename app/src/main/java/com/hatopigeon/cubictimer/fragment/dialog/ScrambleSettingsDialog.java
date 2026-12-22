package com.hatopigeon.cubictimer.fragment.dialog;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.widget.AppCompatRadioButton;
import androidx.core.widget.CompoundButtonCompat;

import com.afollestad.materialdialogs.MaterialDialog;
import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.utils.CsPuzzles;
import com.hatopigeon.cubictimer.utils.Prefs;
import com.hatopigeon.cubictimer.utils.ThemeUtils;
import com.hatopigeon.cubictimer.utils.WideMoves;

/**
 * The settings of the puzzle that is selected: only the ones that puzzle has, like the little gear at
 * the bottom left of the scramble on the website.
 *
 * <ul>
 * <li>Scramble length, or the number of cubes for "Lots of 3x3s" (the puzzles of the Non-WCA tab
 * whose scramble gets longer or shorter). It is remembered for each puzzle.</li>
 * <li>Wide move notation, for the cubes that have wide moves (4x4x4 and bigger). It is the same setting
 * as in Settings > Scramble.</li>
 * </ul>
 *
 * Nothing changes while the dialog is open; when it closes after a change, {@code onChanged} runs
 * (the timer makes a new scramble).
 */
public final class ScrambleSettingsDialog {

    // filled in from the current app theme each time the dialog opens
    private static int INK = Color.parseColor("#212121");
    private static int MUTED = Color.parseColor("#757575");
    private static int BLUE = Color.parseColor("#2962FF");
    private static int PRESS = Color.parseColor("#E8EEFF");

    private static void loadThemeColors(Context c) {
        int bg = ThemeUtils.fetchAttrColor(c, R.attr.colorTabBar) | 0xFF000000;
        int text = androidx.core.graphics.ColorUtils.calculateLuminance(bg) > 0.5 ? 0xFF1F1F1F : 0xFFFFFFFF;
        int accent = ThemeUtils.fetchAttrColor(c, R.attr.colorAccent) | 0xFF000000;
        if (androidx.core.graphics.ColorUtils.calculateContrast(accent, bg) < 2.0) accent = text;
        INK = text;
        MUTED = androidx.core.graphics.ColorUtils.setAlphaComponent(text, 170);
        BLUE = accent;
        PRESS = androidx.core.graphics.ColorUtils.setAlphaComponent(text, 32);
    }

    private ScrambleSettingsDialog() {
    }

    /** True if the puzzle has any setting of its own. */
    public static boolean hasSettings(String puzzleType) {
        return CsPuzzles.hasSettings(puzzleType);
    }

    public static void show(Context context, String puzzleType, Runnable onChanged) {
        if (context == null || !hasSettings(puzzleType)) return;
        loadThemeColors(context);
        final float d = context.getResources().getDisplayMetrics().density;
        final boolean[] changed = {false};
        final Runnable[] commit = {null};

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (4 * d), (int) (4 * d), (int) (4 * d), 0);

        final CsPuzzles.Entry entry = CsPuzzles.get(puzzleType);
        if (CsPuzzles.hasLength(entry)) {
            commit[0] = addLengthRow(context, box, entry, changed, d);
        }
        if (CsPuzzles.hasWideMoves(puzzleType)) {
            if (box.getChildCount() > 0) box.addView(divider(context, d));
            addWideRow(context, box, changed, d);
        }

        MaterialDialog dialog = new MaterialDialog.Builder(context)
                .title(R.string.scramble_settings)
                .customView(box, false)
                .positiveText(R.string.action_ok)
                .dismissListener(dlg -> {
                    if (commit[0] != null) commit[0].run();
                    if (changed[0] && onChanged != null) onChanged.run();
                })
                .build();
        ThemeUtils.roundAndShowDialog(context, dialog);
    }

    // ---- scramble length / number of cubes ----

    private static Runnable addLengthRow(Context c, LinearLayout box, final CsPuzzles.Entry entry,
                                         final boolean[] changed, final float d) {
        final boolean count = CsPuzzles.isCount(entry);
        final int min = CsPuzzles.minLength(entry), max = CsPuzzles.maxLength(entry);
        final int start = CsPuzzles.lengthFor(entry);

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));

        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        text.addView(label(c, c.getString(count ? R.string.scramble_cubes : R.string.scramble_length), 16, INK, true));
        text.addView(label(c, c.getString(count ? R.string.scramble_cubes_summary : R.string.scramble_length_summary), 12, MUTED, false));
        row.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final EditText input = new EditText(c);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(String.valueOf(max).length())});
        input.setGravity(Gravity.CENTER);
        input.setTextSize(18);
        input.setTypeface(null, Typeface.BOLD);
        input.setTextColor(INK);
        input.setSelectAllOnFocus(true);
        input.setText(String.valueOf(start));

        final Runnable commit = () -> {
            int v = start;
            try {
                v = Integer.parseInt(input.getText().toString().trim());
            } catch (NumberFormatException ignored) {
                // an empty box means "no change"
            }
            v = Math.max(min, Math.min(max, v));
            if (v != CsPuzzles.lengthFor(entry)) {
                CsPuzzles.setLength(entry, v);
                changed[0] = true;
            }
        };
        TextView minus = stepButton(c, "\u2212", d);
        TextView plus = stepButton(c, "+", d);
        minus.setOnClickListener(v -> input.setText(String.valueOf(step(input, -1, min, max, start))));
        plus.setOnClickListener(v -> input.setText(String.valueOf(step(input, +1, min, max, start))));

        row.addView(minus, new LinearLayout.LayoutParams((int) (36 * d), (int) (36 * d)));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams((int) (62 * d), LinearLayout.LayoutParams.WRAP_CONTENT);
        ilp.setMargins((int) (4 * d), 0, (int) (4 * d), 0);
        row.addView(input, ilp);
        row.addView(plus, new LinearLayout.LayoutParams((int) (36 * d), (int) (36 * d)));
        box.addView(row);
        return commit;
    }

    private static int step(EditText input, int delta, int min, int max, int fallback) {
        int v = fallback;
        try {
            v = Integer.parseInt(input.getText().toString().trim());
        } catch (NumberFormatException ignored) {
            // use the value the dialog opened with
        }
        return Math.max(min, Math.min(max, v + delta));
    }

    // ---- wide move notation ----

    private static void addWideRow(Context c, LinearLayout box, final boolean[] changed, float d) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (8 * d));
        row.addView(label(c, c.getString(R.string.wide_move_notation_title), 16, INK, true));
        row.addView(label(c, c.getString(R.string.scramble_wide_summary), 12, MUTED, false));

        final RadioGroup group = new RadioGroup(c);
        group.setOrientation(RadioGroup.HORIZONTAL);
        group.setPadding(0, (int) (6 * d), 0, 0);
        ColorStateList tint = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{BLUE, MUTED});
        String current = Prefs.getPrefs().getString(WideMoves.PREF_KEY, WideMoves.STYLE_W);
        String[] names = {c.getString(R.string.scramble_wide_w), c.getString(R.string.scramble_wide_lowercase)};
        final String[] values = {WideMoves.STYLE_W, WideMoves.STYLE_LOWERCASE};
        for (int i = 0; i < 2; i++) {
            AppCompatRadioButton rb = new AppCompatRadioButton(c);
            rb.setId(View.generateViewId());
            rb.setText(names[i]);
            rb.setTextColor(INK);
            rb.setTextSize(15);
            CompoundButtonCompat.setButtonTintList(rb, tint);
            rb.setTag(values[i]);
            RadioGroup.LayoutParams lp = new RadioGroup.LayoutParams(0, RadioGroup.LayoutParams.WRAP_CONTENT, 1f);
            group.addView(rb, lp);
            if (values[i].equals(current)) rb.setChecked(true);
        }
        group.setOnCheckedChangeListener((g, id) -> {
            View chosen = g.findViewById(id);
            if (chosen == null) return;
            String value = String.valueOf(chosen.getTag());
            if (!value.equals(Prefs.getPrefs().getString(WideMoves.PREF_KEY, WideMoves.STYLE_W))) {
                Prefs.getPrefs().edit().putString(WideMoves.PREF_KEY, value).apply();
                changed[0] = true;
            }
        });
        row.addView(group);
        box.addView(row);
    }

    // ---- small helpers ----

    private static TextView label(Context c, String text, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private static TextView stepButton(Context c, String symbol, float d) {
        TextView b = new TextView(c);
        b.setText(symbol);
        b.setTextSize(22);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(BLUE);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(PRESS);
        b.setBackground(bg);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private static View divider(Context c, float d) {
        View v = new View(c);
        v.setBackgroundColor(androidx.core.graphics.ColorUtils.setAlphaComponent(INK, 40));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins((int) (12 * d), 0, (int) (12 * d), 0);
        v.setLayoutParams(lp);
        return v;
    }
}
