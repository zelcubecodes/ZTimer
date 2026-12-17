package com.hatopigeon.cubictimer;

import android.app.Application;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import androidx.multidex.MultiDexApplication;

import com.hatopigeon.cubictimer.database.DatabaseHandler;
import com.hatopigeon.cubictimer.utils.LocaleUtils;

import net.danlew.android.joda.JodaTimeAndroid;

/**
 * Created by Ari on 28/07/2015.
 */
public class CubicTimer extends MultiDexApplication {
    /**
     * The singleton instance of the database access handler.
     */
    private static DatabaseHandler sDBHandler;

    /**
     * The cached reference to the application context.
     */
    private static Context sAppContext;

    @Override
    public void onCreate() {
        super.onCreate();
        // The crash screen runs in its own process and needs nothing else started
        if (!isMainProcess()) return;
        installCrashReporter();
        JodaTimeAndroid.init(this);
        //LeakCanary.install(this);

        sAppContext = getApplicationContext();

        // Create a singleton instance of the "DatabaseHandler" using the application context. This
        // avoids memory leaks elsewhere and is more convenient. There is ABSOLUTELY NO NEED to
        // close the database EVER. Closing it in an ad hoc fashion (as was done in fragments and
        // activities) leads to all sorts of concurrency problems, race conditions, etc. SQLite
        // handles all of the concurrency itself, so there is no problem there. Android/Linux will
        // ensure that the database is closed if the application process exits.
        //
        // Note that the database is not opened here; it will not be opened until the first call to
        // "getReadableDatabase" or "getWritableDatabase" and then the open database instance will
        // be cached (by "SQLiteOpenHelper", which is the base class of "DatabaseHandler"). Those
        // two methods should really only be called from a background task, though, as opening the
        // database (particularly for the first time) can take some time.
        sDBHandler = new DatabaseHandler();

        LocaleUtils.updateLocale(getAppContext());

        // send solve changes to the sync server a few seconds after they happen
        com.hatopigeon.cubictimer.sync.SyncManager.watch();
    }

    private boolean isMainProcess() {
        try {
            String name = null;
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                name = Application.getProcessName();
            } else {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/self/cmdline"));
                name = r.readLine();
                r.close();
                if (name != null) name = name.trim();
            }
            return name == null || name.equals(getPackageName());
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * When the app crashes, a small screen with the error text opens instead of the app just
     * closing, so the cause can be copied and sent for fixing.
     */
    private void installCrashReporter() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                throwable.printStackTrace(new java.io.PrintWriter(sw));
                String text = "ZTimer crash\nAndroid " + android.os.Build.VERSION.RELEASE
                        + " (" + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ")\n\n" + sw;
                if (text.length() > 20000) text = text.substring(0, 20000);
                android.content.Intent i = new android.content.Intent(this,
                        com.hatopigeon.cubictimer.activity.CrashActivity.class);
                i.putExtra(com.hatopigeon.cubictimer.activity.CrashActivity.EXTRA_TRACE, text);
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
                try {
                    Thread.sleep(400);
                } catch (InterruptedException ignored) {
                }
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            } catch (Throwable t) {
                if (previous != null) previous.uncaughtException(thread, throwable);
            }
        });
    }

    /**
     * Gets the singleton instance of the database access handler. Do not close any database after
     * use!
     *
     * @return The database handler.
     */
    public static DatabaseHandler getDBHandler() {
        return sDBHandler;
    }

    /**
     * Gets a read-only database handle. Do <i>not</i> close the database when it is no longer
     * needed.
     *
     * @return A handle on a readable database.
     */
    public static SQLiteDatabase getReadableDB() {
        return getDBHandler().getReadableDatabase();
    }

    /**
     * Gets a read/write database handle. Do <i>not</i> close the database when it is no longer
     * needed.
     *
     * @return A handle on a readable and writable database.
     */
    public static SQLiteDatabase getWritableDB() {
        return getDBHandler().getWritableDatabase();
    }

    /**
     * Gets the application context. This is a convenience for cases where a full activity context
     * is not required. A full activity context is required to access theme attributes or inflate
     * layouts, but for other uses, such as accessing string resources, databases, broadcast
     * receivers, the application context is sufficient. Using the application context also avoid
     * memory leaks that can occur if an activity context is used inappropriately.
     *
     * @return The application context.
     */
    public static Context getAppContext() {
        return sAppContext;
    }
}
