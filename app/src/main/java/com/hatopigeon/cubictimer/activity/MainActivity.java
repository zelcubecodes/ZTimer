package com.hatopigeon.cubictimer.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import android.text.Html;
import android.util.Log;
import android.view.Menu;
import android.view.View;
import android.widget.ImageView;

import com.afollestad.materialdialogs.DialogAction;
import com.afollestad.materialdialogs.MaterialDialog;
import com.hatopigeon.cubicify.BuildConfig;
import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.CubicTimer;
import com.hatopigeon.cubictimer.database.DatabaseHandler;
import com.hatopigeon.cubictimer.fragment.AlgListFragment;
import com.hatopigeon.cubictimer.fragment.TimerFragment;
import com.hatopigeon.cubictimer.fragment.TimerFragmentMain;
import com.hatopigeon.cubictimer.fragment.dialog.ExportImportDialog;
import com.hatopigeon.cubictimer.fragment.dialog.PuzzleChooserDialog;
import com.hatopigeon.cubictimer.fragment.dialog.SchemeSelectDialogMain;
import com.hatopigeon.cubictimer.fragment.dialog.ThemeSelectDialog;
import com.hatopigeon.cubictimer.items.Solve;
import com.hatopigeon.cubictimer.puzzle.TrainerScrambler;
import com.hatopigeon.cubictimer.utils.ExportImportUtils;
import com.hatopigeon.cubictimer.utils.InsetsUtils;
import com.hatopigeon.cubictimer.utils.LocaleUtils;
import com.hatopigeon.cubictimer.utils.Prefs;
import com.hatopigeon.cubictimer.utils.PuzzleUtils;
import com.hatopigeon.cubictimer.utils.StoreUtils;
import com.hatopigeon.cubictimer.utils.ThemeUtils;
import com.mikepenz.materialdrawer.Drawer;
import com.mikepenz.materialdrawer.DrawerBuilder;
import com.mikepenz.materialdrawer.model.DividerDrawerItem;
import com.mikepenz.materialdrawer.model.ExpandableDrawerItem;
import com.mikepenz.materialdrawer.model.PrimaryDrawerItem;
import com.mikepenz.materialdrawer.model.SecondaryDrawerItem;
import com.mikepenz.materialdrawer.model.SectionDrawerItem;
import com.mikepenz.materialdrawer.model.interfaces.IDrawerItem;
import com.opencsv.CSVReader;
import com.opencsv.CSVWriter;

import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import butterknife.ButterKnife;

import static com.hatopigeon.cubictimer.database.DatabaseHandler.IDX_COMMENT;
import static com.hatopigeon.cubictimer.database.DatabaseHandler.IDX_DATE;
import static com.hatopigeon.cubictimer.database.DatabaseHandler.IDX_PENALTY;
import static com.hatopigeon.cubictimer.database.DatabaseHandler.IDX_SCRAMBLE;
import static com.hatopigeon.cubictimer.database.DatabaseHandler.IDX_SUBTYPE;
import static com.hatopigeon.cubictimer.database.DatabaseHandler.IDX_TIME;
import static com.hatopigeon.cubictimer.database.DatabaseHandler.IDX_TYPE;
import static com.hatopigeon.cubictimer.database.DatabaseHandler.ProgressListener;
import static com.hatopigeon.cubictimer.fragment.TimerFragmentMain.TIMER_PAGE;
import static com.hatopigeon.cubictimer.utils.PuzzleUtils.FORMAT_SINGLE;
import static com.hatopigeon.cubictimer.utils.PuzzleUtils.convertTimeToString;
import static com.hatopigeon.cubictimer.utils.TTIntent.ACTION_BLUETOOTH_CONNECT;
import static com.hatopigeon.cubictimer.utils.TTIntent.ACTION_TIMES_MODIFIED;
import static com.hatopigeon.cubictimer.utils.TTIntent.CATEGORY_TIME_DATA_CHANGES;
import static com.hatopigeon.cubictimer.utils.TTIntent.CATEGORY_UI_INTERACTIONS;
import static com.hatopigeon.cubictimer.utils.TTIntent.broadcast;

public class MainActivity extends ExImActivity {
    /**
     * Flag to enable debug logging for this class.
     */
    private static final boolean DEBUG_ME = false;

    /**
     * A "tag" to identify this class in log messages.
     */
    private static final String TAG = MainActivity.class.getSimpleName();

    private static final int DEBUG_ID         = 11;
    private static final int TIMER_ID         = 1;
    private static final int THEME_ID         = 2;
    private static final int SCHEME_ID        = 9;
    private static final int OLL_ID           = 6;
    private static final int PLL_ID           = 7;
    private static final int DONATE_ID        = 8;
    private static final int EXPORT_IMPORT_ID = 10;
    private static final int ABOUT_ID         = 4;
    private static final int SETTINGS_ID      = 5;
    private static final int TRAINER_OLL_ID      = 14;
    private static final int TRAINER_PLL_ID      = 15;
    private static final int RECORDS_ID          = 16;
    private static final int SYNC_ID             = 17;
    private static final int TRAINER_ID          = 18;


    private static final int REQUEST_SETTING           = 42;
    private static final int REQUEST_ABOUT             = 23;
    private static final int STORAGE_PERMISSION_CODE   = 11;


    /**
     * The fragment tag identifying the export/import dialog fragment.
     */
    private static final String FRAG_TAG_EXIM_DIALOG = "export_import_dialog";
    /** Intent extra: open the export and import dialog as soon as the screen is up (used by Settings). */
    public static final String EXTRA_OPEN_EXIM = "openExim";

    // NOTE: Loader IDs used by fragments need to be unique within the context of an activity that
    // creates those fragments. Therefore, it is safer to define all of the IDs in the same place.

    /**
     * The loader ID for the loader that loads data presented in the statistics table on the timer
     * graph fragment and the summary statistics on the timer fragment.
     */
    public static final int STATISTICS_LOADER_ID = 101;

    /**
     * The loader ID for the loader that loads chart data presented in on the timer graph fragment.
     */
    public static final int CHART_DATA_LOADER_ID = 102;

    /**
     * The loader ID for the loader that loads the list of solve times for the timer list fragment.
     */
    public static final int TIME_LIST_LOADER_ID = 103;

    /**
     * The loader ID for the loader that loads the list of algorithms for the algorithm list
     * fragment.
     */
    public static final int ALG_LIST_LOADER_ID = 104;

    SmoothActionBarDrawerToggle mDrawerToggle;
    FragmentManager             fragmentManager;
    DrawerLayout                mDrawerLayout;

    private Drawer          mDrawer;


    /**
     * Sets drawer lock mode
     * {@code DrawerLayout.LOCK_MODE_LOCKED_CLOSED} for force closed and
     * {@code DrawerLayout.LOCK_MODE_LOCKED_UNDEFINED} for default behaviour
     */
    public void setDrawerLock(int lockMode) {
        mDrawer.getDrawerLayout().setDrawerLockMode(lockMode);
    }

    public void openDrawer() {
        mDrawer.openDrawer();
    }

    public void closeDrawer() {
        mDrawer.closeDrawer();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (DEBUG_ME) Log.d(TAG, "onCreate(savedInstanceState="
                + savedInstanceState + "): " + this);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        setTheme(ThemeUtils.getPreferredTheme());

        // Set text styling
        if (!Prefs.getString(R.string.pk_text_style, "default").equals("default")
            && ThemeUtils.isTextStyleReadable(this, ThemeUtils.getPreferredTheme(), ThemeUtils.getPreferredTextStyle())) {
            getTheme().applyStyle(ThemeUtils.getPreferredTextStyle(), true);
        }

        // Set navigation bar tint
        if (Prefs.getBoolean(R.string.pk_tint_navigation_bar, false)) {
            getTheme().applyStyle(R.style.TintedNavigationBar, true);
            // Set navigation bar icon tint
            if (ThemeUtils.fetchAttrBool(this, ThemeUtils.getPreferredTheme(), R.styleable.BaseTwistyTheme_isLightTheme)) {
                getTheme().applyStyle(R.style.LightNavBarIconStyle, true);
            }
        }

        // Set thousandth
        boolean enableThousandth = Prefs.getBoolean(R.string.pk_enable_thousandth, false);
        PuzzleUtils.setEnableThousandth(enableThousandth);

        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);
        ButterKnife.bind(this);

        fragmentManager = getSupportFragmentManager();

        if (savedInstanceState == null) {
            fragmentManager
                .beginTransaction()
                .replace(R.id.main_activity_container, TimerFragmentMain.newInstance(PuzzleUtils.TYPE_333, "Normal", 5, "", TimerFragment.TIMER_MODE_TIMER, TrainerScrambler.TrainerSubset.OLL, TIMER_PAGE), "fragment_main")
                .commit();
        }

        handleDrawer(savedInstanceState);

        // Close drawer on back pressed
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (mDrawer.isDrawerOpen()) {
                    mDrawer.closeDrawer();
                    // consume and return
                    return;
                }

                // Not consumed -> temporarily disable this callback, delegate to the default back behavior,
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                // then re-enable it afterward so it can handle future back presses again
                setEnabled(true);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Quietly bring in solves from other devices when the app opens (only if sync is set up)
        com.hatopigeon.cubictimer.sync.SyncManager.autoSync(this);
        openEximIfAsked(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    /** Settings asks for the export and import dialog through an intent extra. It is shown once. */
    private void openEximIfAsked(Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_EXIM, false)) {
            intent.removeExtra(EXTRA_OPEN_EXIM);
            ExportImportDialog.newInstance().show(fragmentManager, FRAG_TAG_EXIM_DIALOG);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        com.hatopigeon.cubictimer.sync.SyncManager.background(this);
    }

    /* NOTE: Leaving this here (commented out) as it may be useful again (probably soon).
    @Override
    protected void onResume() {
        if (DEBUG_ME) Log.d(TAG, "onResume(): " + this);
        super.onResume();
    }

    @Override
    protected void onPause() {
        // Method overridden just for logging. Tracing issues on return from "Settings".
        if (DEBUG_ME) Log.d(TAG, "onPause(): " + this);
        super.onPause();
    }

    @Override
    protected void onStart() {
        // Method overridden just for logging. Tracing issues on return from "Settings".
        if (DEBUG_ME) Log.d(TAG, "onStart(): " + this);
        super.onStart();
    }

    @Override
    protected void onStop() {
        // Method overridden just for logging. Tracing issues on return from "Settings".
        if (DEBUG_ME) Log.d(TAG, "onStop(): " + this);
        super.onStop();
    }
   */

    private void handleDrawer(Bundle savedInstanceState) {
        ImageView headerView = (ImageView) View.inflate(this, R.layout.drawer_header, null);

        //headerView.setImageDrawable(
        //       ThemeUtils.fetchTintedDrawable(this, R.drawable.menu_header, R.attr.colorPrimary));

        // Setup drawer
        DrawerBuilder drawerBuilder = new DrawerBuilder()
                .withActivity(this)
                .withDelayOnDrawerClose(-1)
                .withHeader(headerView)
                .addDrawerItems(
                        new PrimaryDrawerItem()
                                .withName(R.string.drawer_title_timer)
                                .withIcon(R.drawable.ic_outline_timer_24px)
                                .withIconTintingEnabled(true)
                                .withIdentifier(TIMER_ID),

                        new PrimaryDrawerItem()
                                .withName(R.string.drawer_title_trainer)
                                .withIcon(R.drawable.ic_outline_control_camera_24px)
                                .withIconTintingEnabled(true)
                                .withIdentifier(TRAINER_ID),

                        new SectionDrawerItem()
                                .withName(R.string.drawer_title_other),

                        new PrimaryDrawerItem()
                                .withName(R.string.drawer_title_export_import)
                                .withIcon(R.drawable.ic_outline_folder_24px)
                                .withIconTintingEnabled(true)
                                .withSelectable(false)
                                .withIdentifier(EXPORT_IMPORT_ID),

                        new PrimaryDrawerItem()
                                .withName(R.string.drawer_title_changeTheme)
                                .withIcon(R.drawable.ic_outline_palette_24px)
                                .withIconTintingEnabled(true)
                                .withSelectable(false)
                                .withIdentifier(THEME_ID),

                        new PrimaryDrawerItem()
                                .withName(R.string.drawer_title_changeColorScheme)
                                .withIcon(R.drawable.ic_outline_format_paint_24px)
                                .withIconTintingEnabled(true)
                                .withSelectable(false)
                                .withIdentifier(SCHEME_ID),

                        new PrimaryDrawerItem()
                                .withName(R.string.drawer_title_sync)
                                .withIcon(R.drawable.ic_outline_sync_24px)
                                .withIconTintingEnabled(true)
                                .withSelectable(false)
                                .withIdentifier(SYNC_ID),

                        new DividerDrawerItem(),

                        new PrimaryDrawerItem()
                                .withName(R.string.action_settings)
                                .withIcon(R.drawable.ic_outline_settings_24px)
                                .withIconTintingEnabled(true)
                                .withSelectable(false)
                                .withIdentifier(SETTINGS_ID),

                        new PrimaryDrawerItem()
                                .withName(R.string.drawer_about)
                                .withIcon(R.drawable.ic_outline_help_outline_24px)
                                .withIconTintingEnabled(true)
                                .withSelectable(false)
                                .withIdentifier(ABOUT_ID)
                )
                .withOnDrawerItemClickListener(new Drawer.OnDrawerItemClickListener() {
                    @Override
                    public boolean onItemClick(View view, int position, IDrawerItem drawerItem) {

                        boolean closeDrawer = true;

                        switch ((int) drawerItem.getIdentifier()) {
                            default:
                                closeDrawer = false;
                                break;
                            case TIMER_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        fragmentManager
                                                .beginTransaction()
                                                .replace(R.id.main_activity_container,
                                                         TimerFragmentMain.newInstance(PuzzleUtils.TYPE_333, "Normal", 5, "reset", TimerFragment.TIMER_MODE_TIMER, TrainerScrambler.TrainerSubset.PLL, TIMER_PAGE), "fragment_main")
                                                .commit();
                                    }
                                });
                                break;

                            case TRAINER_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        // straight to the Trainer page, on the set that was practised last
                                        TrainerScrambler.TrainerSubset last;
                                        try {
                                            last = TrainerScrambler.TrainerSubset.valueOf(
                                                    android.preference.PreferenceManager.getDefaultSharedPreferences(MainActivity.this)
                                                            .getString(TimerFragmentMain.PREF_TRAINER_SUBSET, TrainerScrambler.TrainerSubset.OLL.name()));
                                        } catch (IllegalArgumentException e) {
                                            last = TrainerScrambler.TrainerSubset.OLL;
                                        }
                                        fragmentManager
                                                .beginTransaction()
                                                .replace(R.id.main_activity_container,
                                                         TimerFragmentMain.newInstance(PuzzleUtils.TYPE_333, "Normal", 5, "reset", TimerFragment.TIMER_MODE_TIMER, last, TimerFragmentMain.TRAINER_PAGE), "fragment_main")
                                                .commit();
                                    }
                                });
                                break;

                            case TRAINER_OLL_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        android.preference.PreferenceManager.getDefaultSharedPreferences(MainActivity.this).edit().putString(TimerFragmentMain.PREF_TRAINER_SUBSET, "OLL").apply();
                                        fragmentManager
                                                .beginTransaction()
                                                .replace(R.id.main_activity_container,
                                                         TimerFragmentMain.newInstance(PuzzleUtils.TYPE_333, "Normal", 5, "reset", TimerFragment.TIMER_MODE_TIMER, TrainerScrambler.TrainerSubset.OLL, TimerFragmentMain.TRAINER_PAGE), "fragment_main")
                                                .commit();
                                    }
                                });
                                break;

                            case TRAINER_PLL_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        android.preference.PreferenceManager.getDefaultSharedPreferences(MainActivity.this).edit().putString(TimerFragmentMain.PREF_TRAINER_SUBSET, "PLL").apply();
                                        fragmentManager
                                                .beginTransaction()
                                                .replace(R.id.main_activity_container,
                                                         TimerFragmentMain.newInstance(PuzzleUtils.TYPE_333, "Normal", 5, "reset", TimerFragment.TIMER_MODE_TIMER, TrainerScrambler.TrainerSubset.PLL, TimerFragmentMain.TRAINER_PAGE), "fragment_main")
                                                .commit();
                                    }
                                });
                                break;

                            case OLL_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        fragmentManager
                                                .beginTransaction()
                                                .replace(R.id.main_activity_container,
                                                         AlgListFragment.newInstance(DatabaseHandler.SUBSET_OLL),
                                                         "fragment_algs_oll")
                                                .commit();
                                    }
                                });
                                break;

                            case PLL_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        fragmentManager
                                                .beginTransaction()
                                                .replace(R.id.main_activity_container,
                                                         AlgListFragment.newInstance(DatabaseHandler.SUBSET_PLL),
                                                         "fragment_algs_pll")
                                                .commit();
                                    }
                                });
                                break;

                            case RECORDS_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        startActivity(new Intent(getApplicationContext(),
                                                                 RecordsActivity.class));
                                    }
                                });
                                break;

                            case EXPORT_IMPORT_ID:
                                ExportImportDialog.newInstance()
                                        .show(fragmentManager, FRAG_TAG_EXIM_DIALOG);
                                break;

                            case THEME_ID:
                                ThemeSelectDialog.newInstance().show(fragmentManager, "theme_dialog");
                                break;

                            case SCHEME_ID:
                                SchemeSelectDialogMain.newInstance()
                                        .show(fragmentManager, "scheme_dialog");
                                break;

                            case SYNC_ID:
                                com.hatopigeon.cubictimer.sync.SyncDialog.show(MainActivity.this);
                                break;

                            case SETTINGS_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        startActivityForResult(new Intent(
                                                                       getApplicationContext(), SettingsActivity.class),
                                                               REQUEST_SETTING);
                                    }
                                });
                                break;

                            case ABOUT_ID:
                                mDrawerToggle.runWhenIdle(new Runnable() {
                                    @Override
                                    public void run() {
                                        startActivityForResult(new Intent(getApplicationContext(),
                                                                          AboutActivity.class), REQUEST_ABOUT);
                                    }
                                });
                                break;

                            case DEBUG_ID:
                                if (BuildConfig.DEBUG) {
                                    Random rand = new Random();
                                    DatabaseHandler dbHandler = CubicTimer.getDBHandler();
                                    for (int i = 0; i < 10000; i++) {
                                        dbHandler.addSolve(new Solve(30000 + rand.nextInt(6000), "333",
                                                                     "|<<# DEBUG #>>|", 165165l+(i*10), "", 0, "", rand.nextBoolean()));
                                    }
                                }
                                break;
                        }
                        if (closeDrawer)
                            mDrawerLayout.closeDrawers();
                        return false;
                    }
                })
                .withSavedInstance(savedInstanceState);

        if (BuildConfig.DEBUG) {
            drawerBuilder.addDrawerItems(
                    new SectionDrawerItem()
                            .withName("DEBUG"),

                    new PrimaryDrawerItem()
                            .withName("DEBUG OPTION - ADD 10000 SOLVES")
                            .withIcon(R.drawable.ic_outline_help_outline_24px)
                            .withIconTintingEnabled(true)
                            .withSelectable(false)
                            .withIdentifier(DEBUG_ID)
            );
        }

        mDrawer = drawerBuilder.build();

        mDrawerLayout = mDrawer.getDrawerLayout();
        mDrawerToggle = new SmoothActionBarDrawerToggle(
                this, mDrawerLayout, null, R.string.drawer_open, R.string.drawer_close);
        mDrawerLayout.setDrawerListener(mDrawerToggle);

        // pass through insets to the TimerFragmentMain
        mDrawerLayout.setFitsSystemWindows(false);
        ViewCompat.setOnApplyWindowInsetsListener(mDrawerLayout, (v, insets) -> insets);

        // padding setting for drawer
        InsetsUtils.applySafeInsetsPadding(mDrawer.getSlider(), true);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SETTING) {
            onRecreateRequired();
        } else {
            handleExImResult(requestCode, resultCode, data);
        }
    }

    /**
     * Handles the need to recreate this activity due to a major change affecting the activity and
     * its fragments. For example, if the theme is changed by {@link ThemeSelectDialog}, or if
     * unknown changes have been made to the preferences in {@link SettingsActivity}.
     */
    public void onRecreateRequired() {
        if (DEBUG_ME) Log.d(TAG, "onRecreationRequired(): " + this);

        // IMPORTANT: If this is not posted to the message queue, i.e., if "recreate()" is simply
        // called directly from "onRecreateRequired()" (or even if a flag is set here and
        // "recreate()" is called later from "onResume()", the recreation goes very wrong. After
        // the newly created activity instance calls "onResume()" it immediately calls "onPause()"
        // for no apparent reason whatsoever. The activity is clearly not "paused", as it the UI is
        // perfectly responsive. However, the next time it actually needs to pause, an exception is
        // logged complaining, "Performing pause of activity that is not resumed".
        //
        // Perhaps the issue is caused by an incorrect synchronisation of the destruction of the
        // old activity and the creation of the new activity. Whatever, simply posting the
        // "recreate()" call here seems to fix this. After posting, the (old) activity will
        // continue on and reach "onResume()" before then going through an orderly shutdown and
        // the new activity will be created and settle properly at "onResume()".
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

    @Override
    protected void onDestroy() {
        if (DEBUG_ME) Log.d(TAG, "onDestroy(): " + this);
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_overview, menu);

        return super.onCreateOptionsMenu(menu);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (DEBUG_ME) Log.d(TAG, "onSaveInstanceState(): " + this);
        outState = mDrawer.saveInstanceState(outState);
        //outState.putBoolean(OPEN_EXPORT_IMPORT_DIALOG, openExportImportDialog);
        super.onSaveInstanceState(outState);
    }


    // So the drawer doesn't lag when closing
    private class SmoothActionBarDrawerToggle extends ActionBarDrawerToggle {

        private Runnable runnable;

        public SmoothActionBarDrawerToggle(Activity activity, DrawerLayout drawerLayout, Toolbar toolbar, int openDrawerContentDescRes, int closeDrawerContentDescRes) {
            super(activity, drawerLayout, toolbar, openDrawerContentDescRes, closeDrawerContentDescRes);
        }

        @Override
        public void onDrawerStateChanged(int newState) {
            super.onDrawerStateChanged(newState);
            if (runnable != null && newState == DrawerLayout.STATE_IDLE) {
                runnable.run();
                runnable = null;
            }
        }

        public void runWhenIdle(Runnable runnable) {
            this.runnable = runnable;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        Log.d(TAG, "onRequestPermissionsResult");
        switch(requestCode) {
            case TimerFragment.REQUEST_BLE_PERMISSION:
                if (grantResults.length > 0 &&
                        grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    // Permission is granted. Continue the action or workflow
                    // in your app.
                    broadcast(CATEGORY_UI_INTERACTIONS, ACTION_BLUETOOTH_CONNECT);
                }  else {
                    // Explain to the user that the feature is unavailable because
                    // the feature requires a permission that the user has denied.
                    // At the same time, respect the user's decision. Don't link to
                    // system settings in an effort to convince the user to change
                    // their decision.
                    MaterialDialog dialog = ThemeUtils.roundDialog(this, new MaterialDialog.Builder(this)
                            .title(getString(R.string.ble_permission2_title))
                            .content(getString(R.string.ble_permission2_content))
                            .positiveText(getString(R.string.ble_permission2_OK))
                            .show());
                }
                break;
        }
    }
}
