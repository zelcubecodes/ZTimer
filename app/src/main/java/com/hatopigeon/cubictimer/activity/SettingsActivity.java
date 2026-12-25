package com.hatopigeon.cubictimer.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.IntegerRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.WindowCompat;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.appcompat.widget.AppCompatSeekBar;

import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.afollestad.materialdialogs.DialogAction;
import com.afollestad.materialdialogs.MaterialDialog;
import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.fragment.dialog.CrossHintFaceSelectDialog;
import com.hatopigeon.cubictimer.fragment.dialog.LocaleSelectDialog;
import com.hatopigeon.cubictimer.utils.InsetsUtils;
import com.hatopigeon.cubictimer.utils.LocaleUtils;
import com.hatopigeon.cubictimer.utils.Prefs;
import com.hatopigeon.cubictimer.utils.ThemeUtils;
import com.takisoft.preferencex.PreferenceFragmentCompat;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import butterknife.BindView;
import butterknife.ButterKnife;

public class SettingsActivity extends ExImActivity {
    /**
     * Flag to enable debug logging for this class.
     */
    private static final boolean DEBUG_ME = false;

    /**
     * A "tag" to identify this class in log messages.
     */
    private static final String TAG = SettingsActivity.class.getSimpleName();


    /** Intent extra: the key of a PreferenceScreen to open right away. */
    public static final String EXTRA_OPEN_SCREEN = "open_screen";

    @BindView(R.id.back) View backButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (DEBUG_ME) Log.d(TAG, "onCreate(savedInstanceState=" + savedInstanceState + ")");
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        // Same theme and text colour as the rest of the app (it used to be a fixed white theme)
        setTheme(ThemeUtils.getPreferredTheme());
        if (!Prefs.getString(R.string.pk_text_style, "default").equals("default")
            && ThemeUtils.isTextStyleReadable(this, ThemeUtils.getPreferredTheme(), ThemeUtils.getPreferredTextStyle())) {
            getTheme().applyStyle(ThemeUtils.getPreferredTextStyle(), true);
        }

        LocaleUtils.updateLocale(getApplicationContext());

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                .registerOnSharedPreferenceChangeListener(themeListener);
        ButterKnife.bind(this);

        findViewById(R.id.activity_settings).setBackground(
                ThemeUtils.fetchBackgroundGradient(this, ThemeUtils.getPreferredTheme()));

        backButton.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        if (savedInstanceState == null) {
            // Add the main "parent" settings fragment. It is not added to be back stack, so that
            // when "Back" is pressed, the "SettingsActivity" will exit, which is appropriate.
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.main_activity_container, new SettingsFragment(), "fragment_settings")
                    .commit();
        }

        InsetsUtils.applySafeInsetsPadding(findViewById(R.id.activity_settings), false);

        // After turning the screen from wide to narrow there is no detail pane any more: drop that fragment, or the
        // fragment manager would try to put it into a container that does not exist.
        if (savedInstanceState != null && findViewById(R.id.settings_detail_container) == null) {
            androidx.fragment.app.Fragment stale = getSupportFragmentManager().findFragmentByTag("fragment_detail");
            if (stale != null) getSupportFragmentManager().beginTransaction().remove(stale).commitNowAllowingStateLoss();
        }
    }

    /** True when the screen is wide enough for the two-pane layout (the list on the left, the opened section on the right). */
    public boolean isTwoPane() {
        return findViewById(R.id.settings_detail_container) != null;
    }

    /** Shows one settings section (identified by its PreferenceScreen key) in the right-hand pane. */
    public void showDetail(String screenKey) {
        if (!isTwoPane() || screenKey == null) return;
        SettingsFragment detail = new SettingsFragment();
        Bundle args = new Bundle();
        args.putBoolean(SettingsFragment.ARG_DETAIL, true);
        args.putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, screenKey);
        detail.setArguments(args);
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.settings_detail_container, detail, "fragment_detail")
                .commitAllowingStateLoss();
        View empty = findViewById(R.id.settings_detail_empty);
        if (empty != null) empty.setVisibility(View.GONE);
    }

    /** Rebuilds Settings as soon as the theme or text colour changes, staying on the open section. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener themeListener
            = (prefs, key) -> {
        if (getString(R.string.pk_theme).equals(key) || getString(R.string.pk_text_style).equals(key)) {
            androidx.fragment.app.Fragment f = getSupportFragmentManager().findFragmentByTag("fragment_settings");
            if (f instanceof PreferenceFragmentCompat) {
                androidx.preference.PreferenceScreen screen = ((PreferenceFragmentCompat) f).getPreferenceScreen();
                if (screen != null) getIntent().putExtra(EXTRA_OPEN_SCREEN, screen.getKey());
            }
            onRecreateRequired();
        }
    };

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        handleExImResult(requestCode, resultCode, data);
    }

    @Override
    protected void onDestroy() {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                .unregisterOnSharedPreferenceChangeListener(themeListener);
        super.onDestroy();
    }

    public void onRecreateRequired() {
        if (DEBUG_ME) Log.d(TAG, "onRecreationRequired(): " + this);
        new Handler().post(new Runnable() {
            @Override
            public void run() {
                if (DEBUG_ME) Log.d(TAG, "  Activity.recreate() NOW!: " + this);
                recreate();
            }
        });
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleUtils.updateLocale(newBase));
    }

    public static class SettingsFragment extends PreferenceFragmentCompat {

        /** Argument: this fragment is the right-hand pane of the two-pane layout (it shows one section). */
        static final String ARG_DETAIL = "detail_pane";

        private boolean isDetailPane() {
            return getArguments() != null && getArguments().getBoolean(ARG_DETAIL, false);
        }

        // Variables used to handle back button behavior
        // Stores last PreferenceScreen opened
        private PreferenceScreen lastPreferenceScreen;
        // Stores the main PreferenceScreen
        private PreferenceScreen mainScreen;

        Context mContext;

        private int inspectionDuration;

        private String averageText;
        private final int maximumPhaseNum = 5;
        private final int defaultPhaseNum = 4;

        private ActivityResultLauncher<Intent> openDocLauncher;
        private boolean isBgImageSelectPortrait = true;

        private final androidx.preference.Preference.OnPreferenceClickListener clickListener
                = new androidx.preference.Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(androidx.preference.Preference preference) {
                switch (Prefs.keyToResourceID(preference.getKey(),
                        R.string.pk_inspection_time,
                        R.string.pk_multi_phase_num,
                        R.string.pk_locale,
                        R.string.pk_reset_locale,
                        R.string.pk_timer_text_size,
                        R.string.pk_timer_text_offset,
                        R.string.pk_scramble_image_size,
                        R.string.pk_scramble_text_size,
                        R.string.pk_advanced_timer_settings_enabled,
                        R.string.pk_stat_trim_size,
                        R.string.pk_timer_animation_duration,
                        R.string.pk_bg_image_portrait,
                        R.string.pk_bg_image_landscape,
                        R.string.pk_bg_image_opacity,
                        R.string.pk_open_theme,
                        R.string.pk_open_scheme,
                        R.string.pk_open_sync,
                        R.string.pk_open_exim)) {

                    case R.string.pk_open_theme:
                        if (getActivity() instanceof AppCompatActivity) {
                            com.hatopigeon.cubictimer.fragment.dialog.ThemeSelectDialog.newInstance()
                                    .show(((AppCompatActivity) getActivity()).getSupportFragmentManager(), "theme_dialog");
                        }
                        break;

                    case R.string.pk_open_scheme:
                        if (getActivity() instanceof AppCompatActivity) {
                            com.hatopigeon.cubictimer.fragment.dialog.SchemeSelectDialogMain.newInstance()
                                    .show(((AppCompatActivity) getActivity()).getSupportFragmentManager(), "scheme_dialog");
                        }
                        break;

                    case R.string.pk_open_sync:
                        if (getActivity() != null) {
                            com.hatopigeon.cubictimer.sync.SyncDialog.show(getActivity());
                        }
                        break;

                    case R.string.pk_open_exim:
                        // shown right here so the user stays in Settings
                        if (getActivity() instanceof AppCompatActivity) {
                            com.hatopigeon.cubictimer.fragment.dialog.ExportImportDialog.newInstance()
                                    .show(((AppCompatActivity) getActivity()).getSupportFragmentManager(), "export_import_dialog");
                        }
                        break;

                    case R.string.pk_inspection_time:
                        createNumberDialog(R.string.inspection_time, R.string.pk_inspection_time);
                        break;

                    case R.string.pk_multi_phase_num:
                        createPhaseNumDialog(R.string.phase_num, R.string.pk_multi_phase_num);
                        break;

                    case R.string.pk_locale:
                        if (getActivity() instanceof AppCompatActivity) {
                            LocaleSelectDialog.newInstance()
                                    .show(((AppCompatActivity) getActivity()).getSupportFragmentManager(), "locale_dialog");
                        } else {
                            Log.e(TAG, "Could not find correct activity to launch dialog!");
                        }
                        break;

                    case R.string.pk_reset_locale:
                        LocaleUtils.resetLocale();
                        ((SettingsActivity)getActivity()).onRecreateRequired();
                        break;

                    case R.string.pk_timer_text_size:
                        createSeekTextSizeDialog(R.string.pk_timer_text_size, 60, "12.34", true);
                        break;

                    case R.string.pk_scramble_image_size:
                        createImageSeekDialog(
                                R.string.pk_scramble_image_size, R.string.scrambleImageSize_text);
                        break;

                    case R.string.pk_scramble_text_size:
                        createSeekTextSizeDialog(R.string.pk_scramble_text_size,
                                14, "R U R' U' R' F R2 U' R' U' R U R' F'", false);
                        break;

                    case R.string.pk_advanced_timer_settings_enabled:
                        if (Prefs.getBoolean(R.string.pk_advanced_timer_settings_enabled, false)) {
                            ThemeUtils.roundAndShowDialog(mContext, new MaterialDialog.Builder(mContext)
                                    .title(R.string.warning)
                                    .content(R.string.advanced_pref_summary)
                                    .positiveText(R.string.action_ok)
                                    .build());
                        }
                        break;
                    case R.string.pk_timer_animation_duration:
                        createSeekDialog(R.string.pk_timer_animation_duration,
                                         0, 1000,
                                         R.integer.defaultAnimationDuration,
                                         "%d ms");
                        break;
                    case R.string.pk_stat_trim_size:
                        // This would be a lot cleaner with high-order functions, but I couldn't find a way to get it working for API < 24
                        MaterialDialog trimDialogView = createAverageSeekDialog(R.string.pk_stat_trim_size,
                                                0, 30,
                                                R.integer.defaultTrimSize);

                        TextView trimText = trimDialogView.getView().findViewById(R.id.text);
                        AppCompatSeekBar trimSeekBar = trimDialogView.getView().findViewById(R.id.seekbar);

                        trimDialogView.getBuilder().onPositive((dialog, which) -> {
                            Prefs.edit()
                                    .putInt(R.string.pk_stat_trim_size, trimSeekBar.getProgress() > 0 ? trimSeekBar.getProgress() : 0)
                                    .apply();
                            Prefs.edit()
                                    .putInt(R.string.pk_stat_acceptable_dnf_size, trimSeekBar.getProgress() > 0 ? trimSeekBar.getProgress() : 0)
                                    .apply();
                        }).onNeutral((dialog, which) -> {
                            Prefs.edit()
                                    .putInt(R.string.pk_stat_trim_size, getResources().getInteger(R.integer.defaultTrimSize))
                                    .apply();
                            Prefs.edit()
                                    .putInt(R.string.pk_stat_acceptable_dnf_size, getResources().getInteger(R.integer.defaultTrimSize))
                                    .apply();
                        });


                        SeekBar.OnSeekBarChangeListener trimChangeListener = new SeekBar.OnSeekBarChangeListener() {
                            int ao50, ao100, ao1000;
                            @Override
                            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                                ao50 = getTrim(50, progress);
                                ao100 = getTrim(100, progress);
                                ao1000 = getTrim(1000, progress);
                                trimText.setText(String.format(
                                        getString(R.string.pref_dialog_trim_size, progress) + "%%\n\n" +
                                        getString(R.string.pref_dialog_included_solves) +
                                                               "\n\n%s: %d\n%s: %d\n%s: %d\n%s: %d\n%s: %d\n%s: %d",
                                                               averageText + 3, 0,
                                                               averageText + 5, 2,
                                                               averageText + 12, 2,
                                                               averageText + 50, ao50,
                                                               averageText + 100, ao100,
                                                               averageText + 1000, ao1000));
                            }

                            @Override
                            public void onStartTrackingTouch(SeekBar seekBar) {

                            }

                            @Override
                            public void onStopTrackingTouch(SeekBar seekBar) {

                            }
                        };

                        trimSeekBar.setOnSeekBarChangeListener(trimChangeListener);
                        trimChangeListener.onProgressChanged(trimSeekBar, trimSeekBar.getProgress(), false);
                        trimDialogView.show();
                        break;
                    case R.string.pk_bg_image_portrait:
                        createImagePickerDialog(true);
                        break;
                    case R.string.pk_bg_image_landscape:
                        createImagePickerDialog(false);
                        break;
                    case R.string.pk_bg_image_opacity:
                        createSeekDialog(R.string.pk_bg_image_opacity,
                                0, 100,
                                R.integer.defaultColorOverlayOpacity,
                                "%d %%");
                        break;
                }
                return false;
            }
        };


        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            AppCompatDelegate.setCompatVectorFromResourcesEnabled(true);
            super.onCreate(savedInstanceState);

            mContext = getContext();

            averageText = getString(R.string.graph_legend_avg_prefix);

            openDocLauncher = registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                            Uri uri = result.getData().getData();
                            if (uri != null) {
                                onImagePicked(uri);
                            }
                        }
                    }
            );
        }

        private android.media.MediaPlayer previewPlayer;

        private void playVoicePreview(String voice) {
            int res = voice.equals(getString(R.string.pk_inspection_voice_male)) ? R.raw.voice_male_8
                    : voice.equals(getString(R.string.pk_inspection_voice_female)) ? R.raw.voice_female_8 : 0;
            if (previewPlayer != null) { previewPlayer.release(); previewPlayer = null; }
            if (res == 0 || getContext() == null) return;
            previewPlayer = android.media.MediaPlayer.create(getContext(), res);
            if (previewPlayer != null) {
                previewPlayer.setOnCompletionListener(mp -> { mp.release(); if (previewPlayer == mp) previewPlayer = null; });
                previewPlayer.start();
            }
        }

        private void updateAlertTypeSummary(Preference typePref, String voice) {
            if (typePref == null) return;
            boolean hasVoice = !voice.equals(getString(R.string.pk_inspection_voice_none));
            typePref.setSummary(hasVoice ? "A spoken voice replaces the beep. Vibration still works."
                    : getString(R.string.pref_inspection_alert_type_summary));
        }

        @Override
        public void onDestroyView() {
            if (previewPlayer != null) { previewPlayer.release(); previewPlayer = null; }
            super.onDestroyView();
        }

        @Override
        public void onCreatePreferencesFix(Bundle bundle, String rootKey) {
            setPreferencesFromResource(R.xml.prefs, rootKey);

            int listenerPrefIds[] = {R.string.pk_inspection_time,
                    R.string.pk_multi_phase_num,
                    R.string.pk_locale,
                    R.string.pk_reset_locale,
                    R.string.pk_timer_text_size,
                    R.string.pk_scramble_text_size,
                    R.string.pk_scramble_image_size,
                    R.string.pk_advanced_timer_settings_enabled,
                    R.string.pk_stat_trim_size,
                    R.string.pk_timer_animation_duration,
                    R.string.pk_bg_image_portrait,
                    R.string.pk_bg_image_landscape,
                    R.string.pk_bg_image_opacity,
                    R.string.pk_open_theme,
                    R.string.pk_open_scheme,
                    R.string.pk_open_sync,
                    R.string.pk_open_exim};

            for (int prefId : listenerPrefIds) {
                Preference p = findPreference(getString(prefId));
                if (p != null) {
                    p.setOnPreferenceClickListener(clickListener);
                } else {
                    Log.w("SettingsActivity", "Preference not found at this root: " + getString(prefId));
                }
            }

            // Inspection voice: hear the voice as soon as it is chosen, and say what the alert will do
            final Preference voicePref = findPreference(getString(R.string.pk_inspection_voice));
            final Preference typePref = findPreference(getString(R.string.pk_inspection_alert_type));
            if (voicePref != null) {
                updateAlertTypeSummary(typePref, Prefs.getString(R.string.pk_inspection_voice, getString(R.string.pk_inspection_voice_none)));
                voicePref.setOnPreferenceChangeListener((pref, value) -> {
                    playVoicePreview(String.valueOf(value));
                    updateAlertTypeSummary(typePref, String.valueOf(value));
                    return true;
                });
            }

            // In the right-hand pane the opened section is the whole page: there is no "main" screen to go back to
            mainScreen = isDetailPane() ? null : getPreferenceScreen();
            if (isDetailPane()) return;

            // Optionally jump straight to one sub-screen (for example the background image settings)
            String openScreen = requireActivity().getIntent().getStringExtra(EXTRA_OPEN_SCREEN);
            if (openScreen != null && lastPreferenceScreen == null) {
                Preference target = findPreference(openScreen);
                if (target instanceof PreferenceScreen) {
                    if (((SettingsActivity) requireActivity()).isTwoPane()) {
                        // wide screen: the section opens in the right-hand pane
                        final String key = target.getKey();
                        new Handler(Looper.getMainLooper()).post(() -> {
                            if (isAdded()) ((SettingsActivity) requireActivity()).showDetail(key);
                        });
                    } else {
                        lastPreferenceScreen = mainScreen;
                        setPreferenceScreen((PreferenceScreen) target);
                    }
                }
            }
        }

        @Override
        public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);

            // Rows follow the app theme: theme text colour for titles, detail colour for summaries,
            // and a soft card behind every row, so settings read well on light and dark themes
            final androidx.recyclerview.widget.RecyclerView list = getListView();
            if (list != null) {
                final int text = ThemeUtils.fetchAttrColor(requireContext(), R.attr.colorTimerText);
                final int detail = androidx.core.graphics.ColorUtils.setAlphaComponent(text, 178); // the text style colours everything, the description just a little softer
                list.setClipToPadding(false);
                list.addOnChildAttachStateChangeListener(new androidx.recyclerview.widget.RecyclerView.OnChildAttachStateChangeListener() {
                    @Override
                    public void onChildViewAttachedToWindow(@NonNull View child) {
                        styleRow(child, text, detail, list.getChildAdapterPosition(child));
                    }

                    @Override
                    public void onChildViewDetachedFromWindow(@NonNull View child) {
                    }
                });
                // a changed setting rebinds its row (which resets the background), so rows are styled after every layout too
                list.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                    for (int i = 0; i < list.getChildCount(); i++) styleRow(list.getChildAt(i), text, detail, list.getChildAdapterPosition(list.getChildAt(i)));
                });
                for (int i = 0; i < list.getChildCount(); i++) styleRow(list.getChildAt(i), text, detail, list.getChildAdapterPosition(list.getChildAt(i)));
            }

            // Return to the previous page on back press
            requireActivity().getOnBackPressedDispatcher()
                    .addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
                        @Override
                        public void handleOnBackPressed() {
                            if (lastPreferenceScreen != null && getPreferenceScreen() != lastPreferenceScreen) {
                                setPreferenceScreen(lastPreferenceScreen);
                                // consume and return
                                return;
                            }

                            // Not consumed -> temporarily disable this callback, delegate to the default back behavior,
                            setEnabled(false);
                            requireActivity().getOnBackPressedDispatcher().onBackPressed();
                            // then re-enable it afterward so it can handle future back presses again
                            setEnabled(true);
                        }
                    });
        }

        /** Colours one preference row with the app theme. Rows have a widget frame; category headers and dividers do not. */
        private void styleRow(View row, int text, int detail, int position) {
            TextView title = row.findViewById(android.R.id.title);
            if (title == null) {
                // the thin divider between categories: not needed on the themed background
                row.setBackground(null);
                if (row instanceof android.view.ViewGroup) {
                    android.view.ViewGroup g = (android.view.ViewGroup) row;
                    for (int i = 0; i < g.getChildCount(); i++) g.getChildAt(i).setVisibility(View.GONE);
                }
                return;
            }
            title.setTextColor(text);
            // a setting that depends on another one that is switched off looks faded, so it is clear it can't be used
            row.setAlpha(title.isEnabled() ? 1f : 0.4f);
            // styling a row changes drawables and padding, which asks for another layout pass, which would style
            // every row again: so a row is only restyled when what it looks like could actually have changed
            final int sig = java.util.Objects.hash(text, detail,
                    position == 0 ? System.identityHashCode(getPreferenceScreen()) : 0, getPreferenceScreen() == mainScreen);
            final boolean sameLook = Integer.valueOf(sig).equals(row.getTag(R.id.row_style_signature));
            if (!sameLook) {
            // the top row of an open settings page gets that page's icon next to its name
            android.graphics.drawable.Drawable pageIcon = getPreferenceScreen() != null ? getPreferenceScreen().getIcon() : null;
            if (position == 0 && pageIcon != null && getPreferenceScreen() != mainScreen
                    && row.findViewById(android.R.id.widget_frame) == null) {
                android.graphics.drawable.Drawable d = pageIcon.getConstantState() != null
                        ? pageIcon.getConstantState().newDrawable().mutate() : pageIcon.mutate();
                int size = ThemeUtils.dpToPix(row.getContext(), 24);
                d.setBounds(0, 0, size, size);
                d.setColorFilter(text, android.graphics.PorterDuff.Mode.SRC_IN);
                title.setCompoundDrawablesRelative(d, null, null, null);
                title.setCompoundDrawablePadding(ThemeUtils.dpToPix(row.getContext(), 12));
            } else if (row.findViewById(android.R.id.widget_frame) == null) {
                title.setCompoundDrawablesRelative(null, null, null, null);
            }
            TextView summary = row.findViewById(android.R.id.summary);
            if (summary != null) summary.setTextColor(detail);
            android.widget.ImageView icon = row.findViewById(android.R.id.icon);
            if (icon != null) {
                icon.setColorFilter(text, android.graphics.PorterDuff.Mode.SRC_IN);
                // a little room between the card edge and the icon, then the icon is centred in its column
                Object frame = icon.getParent();
                if (frame instanceof View) {
                    View f = (View) frame;
                    f.setPaddingRelative(ThemeUtils.dpToPix(row.getContext(), 12), f.getPaddingTop(), f.getPaddingEnd(), f.getPaddingBottom());
                }
            }
                row.setTag(R.id.row_style_signature, sig);
            }
            if (row.findViewById(android.R.id.widget_frame) != null) {
                // room between the card edge and the icon
                if (row.getBackground() instanceof android.graphics.drawable.InsetDrawable) return;
                android.graphics.drawable.GradientDrawable card = new android.graphics.drawable.GradientDrawable();
                card.setColor(ThemeUtils.cardSurface(requireContext()));
                card.setCornerRadius(ThemeUtils.dpToPix(row.getContext(), 14));
                int side = ThemeUtils.dpToPix(row.getContext(), 12), gap = ThemeUtils.dpToPix(row.getContext(), 2);
                row.setBackground(new android.graphics.drawable.InsetDrawable(card, side, gap, side, gap));
            }
        }

        /** When an appearance setting changes, show the timer preview for a moment so the change can be seen. */
        private final android.content.SharedPreferences.OnSharedPreferenceChangeListener previewListener
                = (prefs, key) -> {
            if (key == null || getActivity() == null) return;
            int[] shown = {R.string.pk_show_scramble_image, R.string.pk_show_scramble_background, R.string.pk_show_session_stats,
                    R.string.pk_show_session_stats_mo3, R.string.pk_show_session_stats_ao1000, R.string.pk_show_bpa_ao5,
                    R.string.pk_show_bpa_ao12, R.string.pk_show_recent_results, R.string.pk_show_quick_actions,
                    R.string.pk_large_quick_actions_enabled};
            for (int id : shown) {
                if (key.equals(getString(id))) {
                    com.hatopigeon.cubictimer.layout.TimerPreviewView.showFloating(getActivity());
                    return;
                }
            }
        };

        @Override
        public void onPause() {
            super.onPause();
            try {
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext())
                        .unregisterOnSharedPreferenceChangeListener(previewListener);
            } catch (Exception ignored) {
            }
        }

        @Override
        public void onResume() {
            super.onResume();
            try {
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext())
                        .registerOnSharedPreferenceChangeListener(previewListener);
            } catch (Exception ignored) {
            }
            // Set the Inspection Alert preference summary to display the correct information
            // about time elapsed depending on user's current inspection duration
            updateInspectionAlertText();
            updatePhaseNumText();
        }

        private void updateInspectionAlertText() {
            inspectionDuration = Prefs.getInt(R.string.pk_inspection_time, 15);

            Preference inspectionPreference = findPreference(getString(R.string.pk_inspection_alert_enabled));
            if (inspectionPreference != null)
                    inspectionPreference.setSummary(getString(R.string.pref_inspection_alert_summary,
                            inspectionDuration == 15 ? 8 : (int) (inspectionDuration * 0.5f),
                            inspectionDuration == 15 ? 12 : (int) (inspectionDuration * 0.8f)));
        }

        private void updatePhaseNumText() {
            int phaseNum = Prefs.getInt(R.string.pk_multi_phase_num, defaultPhaseNum);

            Preference pahseNumPreference = findPreference(getString(R.string.pk_multi_phase_num));
            if (pahseNumPreference != null)
                pahseNumPreference.setSummary(getString(R.string.multiPhaseNumSummary, phaseNum, maximumPhaseNum));
        }

        @Override
        public void setPreferenceScreen(PreferenceScreen preferenceScreen) {
            super.setPreferenceScreen(preferenceScreen);
            // descriptions with numbers in them are filled in whenever a screen is shown, not only on resume
            try {
                updateInspectionAlertText();
                updatePhaseNumText();
            } catch (Exception ignored) {
            }
        }

        @Override
        public void onNavigateToScreen(PreferenceScreen preferenceScreen) {
            if (!isDetailPane() && ((SettingsActivity) requireActivity()).isTwoPane() && preferenceScreen.getKey() != null) {
                // wide screen: the list stays where it is and the section opens next to it
                ((SettingsActivity) requireActivity()).showDetail(preferenceScreen.getKey());
                return;
            }
            lastPreferenceScreen = getPreferenceScreen();
            setPreferenceScreen(preferenceScreen);
        }

        private void createNumberDialog(@StringRes int title, final int prefKeyResID) {
            ThemeUtils.roundAndShowDialog(mContext, new MaterialDialog.Builder(mContext)
                    .title(title)
                    .input("", String.valueOf(Prefs.getInt(prefKeyResID, 15)),
                           (dialog, input) -> {
                               try {
                                   final int time = Integer.parseInt(input.toString());

                                   Prefs.edit().putInt(prefKeyResID, time).apply();


                               } catch (NumberFormatException e) {
                                   Toast.makeText(getActivity(),
                                           R.string.invalid_time, Toast.LENGTH_SHORT).show();
                               }
                           })
                    .inputType(InputType.TYPE_CLASS_NUMBER)
                    .positiveText(R.string.action_done)
                    .negativeText(R.string.action_cancel)
                    .neutralText(R.string.action_default)
                    .onNeutral((dialog, which) -> Prefs.edit().putInt(prefKeyResID, 15).apply())
                    .onAny((dialog, which) -> updateInspectionAlertText())
                    .build());
        }

        private void createPhaseNumDialog(@StringRes int title, final int prefKeyResID) {
            MaterialDialog dialog = ThemeUtils.roundDialog(mContext, new MaterialDialog.Builder(mContext)
                    .title(title)
                    .input("", String.valueOf(Prefs.getInt(prefKeyResID, defaultPhaseNum)),
                            (dialog1, input) -> {
                                try {
                                    int num = Integer.parseInt(input.toString());
                                    num = Math.max(Math.min(num, maximumPhaseNum),2);
                                    Prefs.edit().putInt(prefKeyResID, num).apply();
                                } catch (NumberFormatException e) {
                                    Toast.makeText(getActivity(),
                                            R.string.invalid_time, Toast.LENGTH_SHORT).show();
                                }
                            })
                    .inputType(InputType.TYPE_CLASS_NUMBER)
                    .positiveText(R.string.action_done)
                    .negativeText(R.string.action_cancel)
                    .onAny((dialog1, which) -> updatePhaseNumText())
                    .build());
            EditText editText = dialog.getInputEditText();
            if (editText != null) {
                editText.setFilters(new InputFilter[] {new InputFilter.LengthFilter(1)});
            }
            dialog.show();
        }

        private void createSeekDialog(@StringRes int prefKeyResID,
                                      int minValue, int maxValue, @IntegerRes int defaultValueRes,
                                      String formatText) {

            final View dialogView = LayoutInflater.from(
                    getActivity()).inflate(R.layout.dialog_settings_progress, null);
            final AppCompatSeekBar seekBar = dialogView.findViewById(R.id.seekbar);
            final TextView text = dialogView.findViewById(R.id.text);

            int defaultValue = getContext().getResources().getInteger(defaultValueRes);

            seekBar.setMax(maxValue);
            seekBar.setProgress(Prefs.getInt(prefKeyResID, defaultValue));

            text.setText(String.format(formatText, seekBar.getProgress()));

            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    text.setText(String.format(formatText, seekBar.getProgress()));
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {

                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {

                }
            });

            ThemeUtils.roundAndShowDialog(mContext, new MaterialDialog.Builder(mContext)
                    .customView(dialogView, true)
                    .positiveText(R.string.action_done)
                    .negativeText(R.string.action_cancel)
                    .onPositive((dialog, which) -> {
                        final int seekProgress = seekBar.getProgress();

                        Prefs.edit()
                                .putInt(prefKeyResID, seekProgress > minValue ? seekProgress : minValue)
                                .apply();
                    })
                    .neutralText(R.string.action_default)
                    .onNeutral((dialog, which) -> Prefs.edit().putInt(prefKeyResID, defaultValue).apply())
                    .build());
        }

        private MaterialDialog createAverageSeekDialog(@StringRes int prefKeyResID,
                                             int minValue, int maxValue, @IntegerRes int defaultValueRes) {

            final View dialogView = LayoutInflater.from(
                    getActivity()).inflate(R.layout.dialog_settings_progress, null);
            final AppCompatSeekBar seekBar = dialogView.findViewById(R.id.seekbar);

            int defaultValue = getContext().getResources().getInteger(defaultValueRes);

            seekBar.setMax(maxValue);
            seekBar.setProgress(Prefs.getInt(prefKeyResID, defaultValue));

            return ThemeUtils.roundDialog(mContext, new MaterialDialog.Builder(mContext)
                    .customView(dialogView, true)
                    .positiveText(R.string.action_done)
                    .negativeText(R.string.action_cancel)
                    .onPositive((dialog, which) -> {
                        final int seekProgress = seekBar.getProgress();

                        Prefs.edit()
                                .putInt(prefKeyResID, seekProgress > minValue ? seekProgress : minValue)
                                .apply();
                    })
                    .neutralText(R.string.action_default)
                    .onNeutral((dialog, which) -> Prefs.edit().putInt(prefKeyResID, defaultValue).apply())
                    .build());
        }

        private int getTrim(int avg, int trim) {
            return ((int) Math.ceil(avg * (trim / 100f)) * 2);
        }

        private int getAcceptableDNFCount(int avg, int trim) {
            return (int) Math.ceil(avg * (trim / 100f));
        }

        private void createSeekTextSizeDialog(
                final int prefKeyResID, int defaultTextSize, String showText, boolean bold) {
            final View dialogView = LayoutInflater.from(
                    getActivity()).inflate(R.layout.dialog_settings_progress, null);
            final AppCompatSeekBar seekBar
                    = (AppCompatSeekBar) dialogView.findViewById(R.id.seekbar);
            final TextView text = (TextView) dialogView.findViewById(R.id.text);
            seekBar.setMax(300);
            seekBar.setProgress(Prefs.getInt(prefKeyResID, 100));

            text.setTextSize(TypedValue.COMPLEX_UNIT_SP, defaultTextSize);
            final float defaultTextSizePx = text.getTextSize();
            text.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                    defaultTextSizePx * (seekBar.getProgress() / 100f));
            if (bold)
                text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setText(showText);

            // show the real timer screen instead of a bit of text
            final com.hatopigeon.cubictimer.layout.TimerPreviewView preview = new com.hatopigeon.cubictimer.layout.TimerPreviewView(mContext);
            if (dialogView instanceof android.view.ViewGroup) {
                text.setVisibility(View.GONE);
                preview.setOverride(prefKeyResID, seekBar.getProgress());
                ((android.view.ViewGroup) dialogView).addView(preview, 0,
                        new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int i, boolean b) {
                    text.setTextSize(TypedValue.COMPLEX_UNIT_PX, defaultTextSizePx * (i / 100f));
                    preview.setOverride(prefKeyResID, i);
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });

            ThemeUtils.roundAndShowDialog(mContext, new MaterialDialog.Builder(mContext)
                    .customView(dialogView, true)
                    .positiveText(R.string.action_done)
                    .negativeText(R.string.action_cancel)
                    .onPositive(new MaterialDialog.SingleButtonCallback() {
                        @Override
                        public void onClick(
                                @NonNull MaterialDialog dialog, @NonNull DialogAction which) {
                            final int seekProgress = seekBar.getProgress();

                            Prefs.edit()
                                    .putInt(prefKeyResID, seekProgress > 10 ? seekProgress : 10)
                                    .apply();
                        }
                    })
                    .neutralText(R.string.action_default)
                    .onNeutral(new MaterialDialog.SingleButtonCallback() {
                        @Override
                        public void onClick(
                                @NonNull MaterialDialog dialog, @NonNull DialogAction which) {
                            Prefs.edit().putInt(prefKeyResID, 100).apply();
                        }
                    })
                    .build());
        }

        private void createImageSeekDialog(final int prefKeyResID, @StringRes int title) {
            final View dialogView = LayoutInflater.from(
                    getActivity()).inflate(R.layout.dialog_settings_progress_image, null);
            final AppCompatSeekBar seekBar
                    = (AppCompatSeekBar) dialogView.findViewById(R.id.seekbar);
            final View image = dialogView.findViewById(R.id.image);
            seekBar.setMax(300);
            seekBar.setProgress(Prefs.getInt(prefKeyResID, 100));

            final int defaultWidth = image.getLayoutParams().width;
            final int defaultHeight = image.getLayoutParams().height;

            image.getLayoutParams().width *= (seekBar.getProgress() / 100f);
            image.getLayoutParams().height *= (seekBar.getProgress() / 100f);

            // show the real timer screen instead of a lone picture
            final com.hatopigeon.cubictimer.layout.TimerPreviewView preview = new com.hatopigeon.cubictimer.layout.TimerPreviewView(mContext);
            if (dialogView instanceof android.view.ViewGroup) {
                image.setVisibility(View.GONE);
                preview.setOverride(prefKeyResID, seekBar.getProgress());
                ((android.view.ViewGroup) dialogView).addView(preview, 0,
                        new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
            }


            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int i, boolean b) {
                    LinearLayout.LayoutParams params
                            = (LinearLayout.LayoutParams) image.getLayoutParams();
                    params.width = (int) (defaultWidth * (i / 100f));
                    params.height = (int) (defaultHeight * (i / 100f));
                    image.setLayoutParams(params);
                    preview.setOverride(prefKeyResID, i);
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });

            ThemeUtils.roundAndShowDialog(mContext, new MaterialDialog.Builder(mContext)
                    .customView(dialogView, true)
                    .positiveText(R.string.action_done)
                    .negativeText(R.string.action_cancel)
                    .onPositive(new MaterialDialog.SingleButtonCallback() {
                        @Override
                        public void onClick(
                                @NonNull MaterialDialog dialog, @NonNull DialogAction which) {
                            final int seekProgress = seekBar.getProgress();

                            Prefs.edit()
                                    .putInt(prefKeyResID, seekProgress > 10 ? seekProgress : 10)
                                    .apply();
                        }
                    })
                    .neutralText(R.string.action_default)
                    .onNeutral(new MaterialDialog.SingleButtonCallback() {
                        @Override
                        public void onClick(
                                @NonNull MaterialDialog dialog, @NonNull DialogAction which) {
                            Prefs.edit().putInt(prefKeyResID, 100).apply();
                        }
                    })
                    .build());
        }

        private void createImagePickerDialog(boolean isPortrait) {
            isBgImageSelectPortrait = isPortrait;

            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);

            openDocLauncher.launch(intent);
        }

        private void onImagePicked(@NonNull Uri uri) {
            final String fileName;
            final int key;

            // decide extension from mime type
            String extension = "jpg"; // fallback
            String mimeType = requireContext().getContentResolver().getType(uri);
            if (mimeType != null) {
                String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
                if (ext != null) extension = ext;
            }

            if (isBgImageSelectPortrait) {
                fileName = "background_portrait." + extension;
                key = R.string.pk_bg_image_portrait;
            } else {
                fileName = "background_landscape." + extension;
                key = R.string.pk_bg_image_landscape;
            }

            File dst = new File(requireContext().getFilesDir(), fileName);

            Log.d(TAG, "onImagePicked copy start : " + fileName);
            // copy image to internal file (API26+ -> Files.copy, else -> manual copy)
            try (InputStream in = requireContext().getContentResolver().openInputStream(uri)) {
                if (Build.VERSION.SDK_INT >= 26) {
                    java.nio.file.Files.copy(in, dst.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } else {
                    try (OutputStream out = new java.io.FileOutputStream(dst)) {
                        byte[] buf = new byte[64 * 1024]; // 64KB
                        int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                        out.flush();
                    }
                }

                // set internal filename into preference
                Prefs.edit()
                        .putString(key, dst.getAbsolutePath())
                        .apply();
            } catch (IOException e) {
                e.printStackTrace();
                Toast.makeText(requireContext(), R.string.image_load_fail, Toast.LENGTH_SHORT).show();
            }
            Log.d(TAG, "onImagePicked copy finish");
        }
    }
}
