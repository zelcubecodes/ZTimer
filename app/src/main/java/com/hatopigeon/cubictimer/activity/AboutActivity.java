package com.hatopigeon.cubictimer.activity;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.view.WindowCompat;

import android.view.View;
import android.view.Window;

import com.afollestad.materialdialogs.MaterialDialog;
import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.utils.InsetsUtils;
import com.hatopigeon.cubictimer.utils.LocaleUtils;
import com.hatopigeon.cubictimer.utils.Prefs;
import com.hatopigeon.cubictimer.utils.StoreUtils;
import com.hatopigeon.cubictimer.utils.ThemeUtils;

import butterknife.BindView;
import butterknife.ButterKnife;
import de.psdev.licensesdialog.LicensesDialog;

public class AboutActivity extends AppCompatActivity {

    private final static String APP_TITLE = "Ztimer";
    @BindView(R.id.feedbackButton)    AppCompatTextView feedbackButton;
    @BindView(R.id.licenseButton)     AppCompatTextView licenseButton;
    @BindView(R.id.testersButton)     AppCompatTextView testersButton;
    @BindView(R.id.sourceButton)      AppCompatTextView sourceButton;
    @BindView(R.id.appVersion)        AppCompatTextView appVersion;
    @BindView(R.id.translatorsButton) AppCompatTextView translatorsButton;
    @BindView(R.id.contributorsButton)AppCompatTextView contributorsButton;
    @BindView(R.id.back)               View     backButton;

    View.OnClickListener clickListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            switch (view.getId()) {
                case R.id.feedbackButton:
                    showFeedbackDialog();
                    break;
                case R.id.licenseButton:
                    new LicensesDialog.Builder(AboutActivity.this)
                        .setNotices(R.raw.notices_app)
                        .build()
                        .show();
                    break;
                case R.id.testersButton:
                    ThemeUtils.roundAndShowDialog(AboutActivity.this, new MaterialDialog.Builder(AboutActivity.this)
                        .title(R.string.testers)
                        .content(R.string.testers_content)
                        .positiveText(R.string.action_ok)
                        .build());
                    break;
                case R.id.translatorsButton:
                    ThemeUtils.roundAndShowDialog(AboutActivity.this, new MaterialDialog.Builder(AboutActivity.this)
                        .title(R.string.translators)
                        .content(getString(R.string.translators_content, StoreUtils.getStringFromRaw(getResources(), R.raw.translators)))
                        .positiveText(R.string.action_ok)
                        .build());
                    break;
                case R.id.contributorsButton:
                    ThemeUtils.roundAndShowDialog(AboutActivity.this, new MaterialDialog.Builder(AboutActivity.this)
                            .title(R.string.contributors)
                            .content(getString(R.string.contributors_content, getString(R.string.contributors_names)))
                            .positiveText(R.string.action_ok)
                            .build());
                    break;
                case R.id.sourceButton:
                    Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/zelcubecodes/ZTimer"));
                    startActivity(browserIntent);
                    break;
            }
        }
    };

    private static final String ISSUES = "https://github.com/zelcubecodes/ZTimer/issues";

    /** Version and device details to paste into a bug report. */
    private String appAndDeviceInfo() {
        String version = "unknown";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return "ZTimer " + version + "\nAndroid " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + Build.MANUFACTURER + " " + Build.MODEL;
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, "No browser found to open " + url, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void showFeedbackDialog() {
        final String[] options = {
                "Report a bug",
                "Suggest a feature",
                "See existing reports",
                "Copy app and device info"};
        ThemeUtils.roundAndShowDialog(this, new MaterialDialog.Builder(this)
                .title("Feedback")
                .content("Reports and ideas go to ZTimer's GitHub page. A free GitHub account is needed to post.")
                .items(options)
                .itemsCallback((dialog, view, which, text) -> {
                    String info = Uri.encode("App and device:\n" + appAndDeviceInfo() + "\n\nWhat happened:\n");
                    switch (which) {
                        case 0:
                            openUrl(ISSUES + "/new?labels=bug&body=" + info);
                            break;
                        case 1:
                            openUrl(ISSUES + "/new?labels=enhancement&body=" + Uri.encode("Idea:\n"));
                            break;
                        case 2:
                            openUrl(ISSUES);
                            break;
                        default:
                            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) {
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("ZTimer info", appAndDeviceInfo()));
                                android.widget.Toast.makeText(this, "Copied", android.widget.Toast.LENGTH_SHORT).show();
                            }
                    }
                })
                .negativeText(R.string.action_cancel)
                .build());
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleUtils.updateLocale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        setTheme(ThemeUtils.getPreferredTheme());

        super.onCreate(savedInstanceState);

        // Since windowLightNavigationBar is not supported below API level 27,
        // set a dark navigation bar color to maintain contrast with light themes
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1 &&
                !Prefs.getBoolean(R.string.pk_tint_navigation_bar, false)) {
            Window window = getWindow();
            if (window != null) {
                window.setNavigationBarColor(0xB3000000);
            }
        }

        setContentView(R.layout.activity_about);
        ButterKnife.bind(this);

        backButton.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        try {
            String versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            appVersion.setText(versionName);
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        }

        AppCompatTextView creatorText = (AppCompatTextView) findViewById(R.id.creator);
        creatorText.setText(R.string.about_creator);
        creatorText.setGravity(android.view.Gravity.CENTER_HORIZONTAL);

        feedbackButton.setText("Feedback and bug reports");
        feedbackButton.setOnClickListener(clickListener);
        licenseButton.setOnClickListener(clickListener);
        testersButton.setOnClickListener(clickListener);
        sourceButton.setOnClickListener(clickListener);
        translatorsButton.setOnClickListener(clickListener);
        contributorsButton.setOnClickListener(clickListener);

        InsetsUtils.applySafeInsetsPadding(findViewById(R.id.activity_about), false);
    }
}
