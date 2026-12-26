package com.hatopigeon.cubictimer.layout;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.utils.Prefs;
import com.hatopigeon.cubictimer.utils.ThemeUtils;
import com.hatopigeon.cubictimer.wca.WcaUi;

import java.util.HashMap;
import java.util.Map;

/**
 * A small copy of the Timer screen that follows the appearance settings: scramble text (size and background),
 * the time (size), the scramble picture (show and size), the session stats, the recent results and the quick
 * buttons. The settings pages show it while a setting is changed, so you see what the change does to the real
 * timer instead of a bit of sample text.
 * <p>
 * {@link #setOverride} lets a size dialog preview the value on its slider before it is saved.
 */
public class TimerPreviewView extends LinearLayout {
    private static final String TAG_FLOATING = "ztimer_timer_preview";
    private static final long FLOAT_MS = 3500;
    /** The mock is smaller than the screen, so everything is drawn at this fraction of its real size. */
    private static final float K = 0.5f;

    private final WcaUi ui;
    private final Map<Integer, Integer> override = new HashMap<>();

    private final TextView scramble;
    private final TextView time;
    private final NetView net;
    private final TextView stats;
    private final TextView left;
    private final TextView diff;
    private final int tx;
    private final TextView recent;
    private final LinearLayout quick;
    private final LinearLayout screen;

    public TimerPreviewView(Context context) {
        super(context);
        ui = new WcaUi(context);
        setOrientation(VERTICAL);
        int pad = ui.dp(WcaUi.INSET);
        setPadding(pad, pad, pad, pad);
        setBackground(ui.rounded(ui.itemBg, ui.dp(WcaUi.R_OUTER)));

        TextView title = ui.text("Preview: your timer", 11, true, 0.7f);
        title.setPadding(ui.dp(4), 0, 0, ui.dp(6));
        addView(title);

        // the screen inside: radius = outer radius - padding, like everywhere else in the app
        screen = new LinearLayout(context);
        screen.setOrientation(VERTICAL);
        screen.setGravity(Gravity.CENTER_HORIZONTAL);
        screen.setPadding(pad, pad, pad, pad);
        screen.setBackground(ui.rounded(ui.bg, ui.dp(WcaUi.inner(WcaUi.R_OUTER, WcaUi.INSET))));
        addView(screen, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // colours come from the same theme attributes as the real timer screen
        tx = ThemeUtils.fetchAttrColor(context, R.attr.colorTimerText) | 0xFF000000;
        screen.setBackground(ui.rounded(ThemeUtils.fetchAttrColor(context, R.attr.colorPrimary) | 0xFF000000,
                ui.dp(WcaUi.inner(WcaUi.R_OUTER, WcaUi.INSET))));
        Typeface lato = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.lato_bold);
        if (lato == null) lato = Typeface.DEFAULT_BOLD;

        scramble = new TextView(context);
        scramble.setGravity(Gravity.CENTER);
        scramble.setTextColor(tx);
        scramble.setTypeface(lato);
        scramble.setMaxLines(2);
        scramble.setEllipsize(android.text.TextUtils.TruncateAt.END);
        screen.addView(scramble, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        time = new TextView(context);
        time.setTextColor(tx);
        time.setTypeface(lato);
        time.setGravity(Gravity.CENTER);
        time.setMaxLines(1);
        time.setIncludeFontPadding(false);
        LayoutParams tp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.setMargins(0, ui.dp(10), 0, 0);
        screen.addView(time, tp);

        diff = new TextView(context);
        diff.setTextColor(tx);
        diff.setTypeface(lato);
        diff.setGravity(Gravity.CENTER);
        screen.addView(diff, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        quick = new LinearLayout(context);
        quick.setOrientation(HORIZONTAL);
        quick.setGravity(Gravity.CENTER);
        LayoutParams qp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qp.setMargins(0, ui.dp(4), 0, ui.dp(8));
        screen.addView(quick, qp);

        // bottom row, like the timer: session stats | cube picture | recent results and averages
        LinearLayout bottom = new LinearLayout(context);
        bottom.setOrientation(HORIZONTAL);
        bottom.setGravity(Gravity.BOTTOM);
        screen.addView(bottom, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        left = new TextView(context);
        left.setTextColor(tx);
        left.setTypeface(lato);
        left.setGravity(Gravity.START);
        left.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7);
        bottom.addView(left, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        net = new NetView(context);
        bottom.addView(net, new LayoutParams(ui.dp(60), ui.dp(45)));

        LinearLayout right = new LinearLayout(context);
        right.setOrientation(VERTICAL);
        right.setGravity(Gravity.END);
        bottom.addView(right, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        recent = new TextView(context);
        recent.setTextColor(tx);
        recent.setTypeface(lato);
        recent.setGravity(Gravity.END);
        recent.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7);
        right.addView(recent, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        stats = new TextView(context);
        stats.setTextColor(tx);
        stats.setTypeface(lato);
        stats.setGravity(Gravity.END);
        stats.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7);
        right.addView(stats, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        refresh();
    }

    /** Previews a value that is still being chosen (a slider), by the preference key. */
    public void setOverride(int prefKeyResId, int value) {
        override.put(prefKeyResId, value);
        refresh();
    }

    private int intPref(int key, int def) {
        Integer o = override.get(key);
        return o != null ? o : Prefs.getInt(key, def);
    }

    private boolean boolPref(int key, boolean def) {
        return Prefs.getBoolean(key, def);
    }

    /** Draws the preview again from the current settings. */
    public void refresh() {
        float scrScale = Math.max(10, intPref(R.string.pk_scramble_text_size, 100)) / 100f;
        // the real timer only uses the timer and picture sizes with the advanced timer settings on
        boolean advanced = boolPref(R.string.pk_advanced_timer_settings_enabled, false);
        float timeScale = override.containsKey(R.string.pk_timer_text_size) || advanced ? Math.max(10, intPref(R.string.pk_timer_text_size, 100)) / 100f : 1f;
        float imgScale = override.containsKey(R.string.pk_scramble_image_size) || advanced ? Math.max(10, intPref(R.string.pk_scramble_image_size, 100)) / 100f : 1f;

        boolean scrBg = boolPref(R.string.pk_show_scramble_background, false);
        scramble.setText("R U R' U' R' F R2 U' R' U' R U R' F'");
        scramble.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.min(40, 18 * scrScale * K * 1.3f));
        if (scrBg) {
            scramble.setBackground(ui.rounded(ui.itemBg, ui.dp(WcaUi.R_CARD)));
            scramble.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        } else {
            scramble.setBackground(null);
            scramble.setPadding(0, 0, 0, 0);
        }

        // the real timer: Lato Bold, 76sp at 100%, small decimals
        boolean threeDecimals = boolPref(R.string.pk_enable_thousandth, false);
        String whole = "12", dec = threeDecimals ? ".345" : ".34";
        android.text.SpannableString t = new android.text.SpannableString(whole + dec);
        t.setSpan(new android.text.style.RelativeSizeSpan(0.6f), whole.length(), t.length(), 0);
        time.setText(t);
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.min(110, 76 * timeScale * K));

        boolean showDiff = boolPref(R.string.pk_show_solve_diff, false);
        diff.setText("(-1.00)");
        diff.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * K * 1.2f);
        diff.setVisibility(showDiff ? View.VISIBLE : View.GONE);

        boolean img = boolPref(R.string.pk_show_scramble_image, true);
        net.setVisibility(img ? View.VISIBLE : View.INVISIBLE);
        ViewGroup.LayoutParams lp = net.getLayoutParams();
        lp.width = Math.min(ui.dp(110), Math.round(ui.dp(60) * imgScale));
        lp.height = Math.round(lp.width * 0.75f);
        net.setLayoutParams(lp);

        boolean sessionStats = boolPref(R.string.pk_show_session_stats, true);
        left.setText(sessionStats ? "Deviation: 0.82\nMean: 12.31\nBest: 10.89\nCount: 12" : "");
        StringBuilder st = new StringBuilder();
        if (sessionStats) {
            if (boolPref(R.string.pk_show_session_stats_mo3, false)) st.append("Mo3: 12.01\n");
            st.append("Ao5: 11.82\nAo12: 12.40");
            if (boolPref(R.string.pk_show_session_stats_ao1000, false)) st.append("\nAo1000: 13.10");
            if (boolPref(R.string.pk_show_bpa_ao5, false)) st.append("\nBPA Ao5: 10.95");
            if (boolPref(R.string.pk_show_bpa_ao12, false)) st.append("\nBPA Ao12: 11.60");
        }
        stats.setText(st.toString());
        stats.setVisibility(st.length() > 0 ? View.VISIBLE : View.GONE);

        boolean rec = boolPref(R.string.pk_show_recent_results, true);
        recent.setText("Recent results:\n12.34\n11.98\n13.07\n10.89");
        recent.setVisibility(rec ? View.VISIBLE : View.GONE);

        boolean buttons = boolPref(R.string.pk_show_quick_actions, true);
        boolean large = boolPref(R.string.pk_large_quick_actions_enabled, false);
        quick.removeAllViews();
        quick.setVisibility(buttons ? View.VISIBLE : View.GONE);
        if (buttons) {
            int[] icons = {R.drawable.ic_clear_black_24dp, R.drawable.ic_baseline_replay_24dp, R.drawable.ic_outline_block_24px,
                    R.drawable.ic_outline_flag_24px, R.drawable.ic_outline_add_comment_24px};
            int size = ui.dp(Math.round(24 * (large ? 1.8f : 1.0f) * K * 1.25f));
            for (int res : icons) {
                android.widget.ImageView b = new android.widget.ImageView(getContext());
                b.setImageResource(res);
                b.setColorFilter(tx);
                b.setPadding(size / 6, size / 6, size / 6, size / 6);
                LayoutParams bp = new LayoutParams(size, size);
                bp.setMargins(ui.dp(2), 0, ui.dp(2), 0);
                quick.addView(b, bp);
            }
        }
    }

    /** The little scramble picture: a 4 by 3 patch of colours, like a net of the cube. */
    private static class NetView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int[] colors = {0xFFFFFFFF, 0xFFFF9900, 0xFF22BB44, 0xFFEE2222, 0xFF2266EE, 0xFFFFDD22};

        NetView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth() / 4f, h = getHeight() / 3f, g = Math.max(1f, w * 0.06f);
            for (int i = 0; i < 12; i++) {
                paint.setColor(colors[(i * 5 + (i >> 2)) % 6]);
                float x = (i % 4) * w, y = (i / 4) * h;
                rect.set(x + g, y + g, x + w - g, y + h - g);
                canvas.drawRoundRect(rect, g * 1.5f, g * 1.5f, paint);
            }
        }
    }

    // ------------------------------------------------------------------------------ the floating copy

    /**
     * Shows the preview over the top of the screen for a few seconds, and refreshes it if it is already there.
     * The settings page calls this when an appearance setting changes.
     */
    public static void showFloating(final Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        final ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        View existing = content.findViewWithTag(TAG_FLOATING);
        final TimerPreviewView view;
        if (existing instanceof TimerPreviewView) {
            view = (TimerPreviewView) existing;
            view.refresh();
        } else {
            view = new TimerPreviewView(activity);
            view.setTag(TAG_FLOATING);
            view.setElevation(view.ui.dp(10));
            TypedValue bar = new TypedValue();
            int top = view.ui.dp(8);
            if (activity.getTheme().resolveAttribute(android.R.attr.actionBarSize, bar, true)) {
                top += TypedValue.complexToDimensionPixelSize(bar.data, activity.getResources().getDisplayMetrics());
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
            lp.setMargins(view.ui.dp(12), top, view.ui.dp(12), 0);
            view.setAlpha(0f);
            content.addView(view, lp);
            view.animate().alpha(1f).setDuration(180).start();
            view.setOnClickListener(v -> hide(content, view));
        }
        view.removeCallbacks(view.hideLater);
        view.hideLater = () -> hide(content, view);
        view.postDelayed(view.hideLater, FLOAT_MS);
    }

    private Runnable hideLater = null;

    private static void hide(final ViewGroup content, final TimerPreviewView view) {
        view.removeCallbacks(view.hideLater);
        view.animate().alpha(0f).setDuration(160).withEndAction(() -> content.removeView(view)).start();
    }
}
