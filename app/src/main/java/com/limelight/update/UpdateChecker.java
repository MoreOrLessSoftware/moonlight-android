package com.limelight.update;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.widget.Toast;

import com.limelight.BuildConfig;
import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.SpinnerDialog;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Looks for a newer release at the URL set by updateCheckUrl in gradle.properties, either when
 * asked to or when the main screen is shown and the last check was long enough ago. There's no
 * check in the background, since an update can only be offered while the app is open.
 *
 * Everything but the request itself runs on the main thread.
 */
public class UpdateChecker {
    private static final String FREQUENCY_PREF_STRING = "list_update_check";
    private static final String LAST_CHECK_PREF_STRING = "last_update_check";

    private static final long FAILED_RETRY_MS = TimeUnit.HOURS.toMillis(1);

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static OkHttpClient client;

    // The main screen, while it's in front
    private static Activity resumedActivity;
    // Found by a scheduled check while the main screen wasn't in front
    private static AppRelease pendingRelease;
    private static boolean scheduledCheckRunning;
    private static long lastAttemptUptimeMs = -1;

    private interface Callback {
        // The release is null if there's none newer than this one
        void onChecked(AppRelease release);
        void onFailed(Exception e);
    }

    static synchronized OkHttpClient getClient() {
        if (client == null) {
            client = new OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .build();
        }
        return client;
    }

    /** Whether this build has somewhere to look for updates. */
    public static boolean isAvailable() {
        return !BuildConfig.UPDATE_CHECK_URL.isEmpty();
    }

    public static void onMainScreenResumed(Activity activity) {
        resumedActivity = activity;
        if (pendingRelease != null) {
            AppRelease release = pendingRelease;
            pendingRelease = null;
            showUpdateDialog(activity, release);
        }
        else if (isScheduledCheckDue(activity)) {
            runScheduledCheck(activity.getApplicationContext());
        }
    }

    public static void onMainScreenPaused() {
        resumedActivity = null;
    }

    private static boolean isScheduledCheckDue(Context context) {
        if (!isAvailable() || scheduledCheckRunning) {
            return false;
        }

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        long intervalMs;
        switch (prefs.getString(FREQUENCY_PREF_STRING, "off")) {
            case "daily":
                intervalMs = TimeUnit.DAYS.toMillis(1);
                break;
            case "weekly":
                intervalMs = TimeUnit.DAYS.toMillis(7);
                break;
            default:
                return false;
        }

        // Don't try again on every return to the main screen when there's no internet
        if (lastAttemptUptimeMs >= 0 &&
                SystemClock.elapsedRealtime() - lastAttemptUptimeMs < FAILED_RETRY_MS) {
            return false;
        }

        // A last check in the future means the clock was wrong
        long sinceLastCheckMs = System.currentTimeMillis() - prefs.getLong(LAST_CHECK_PREF_STRING, 0);
        return sinceLastCheckMs < 0 || sinceLastCheckMs >= intervalMs;
    }

    private static void runScheduledCheck(Context context) {
        scheduledCheckRunning = true;
        lastAttemptUptimeMs = SystemClock.elapsedRealtime();
        check(context, new Callback() {
            @Override
            public void onChecked(AppRelease release) {
                scheduledCheckRunning = false;
                if (release == null) {
                    return;
                }
                if (resumedActivity != null) {
                    showUpdateDialog(resumedActivity, release);
                }
                else {
                    pendingRelease = release;
                }
            }

            @Override
            public void onFailed(Exception e) {
                scheduledCheckRunning = false;
            }
        });
    }

    /** Checks right away, and says so if there's no update or the check fails. */
    public static void checkNow(final Activity activity) {
        final SpinnerDialog spinner = SpinnerDialog.displayDialog(activity,
                activity.getString(R.string.title_check_for_updates),
                activity.getString(R.string.update_checking), false);
        check(activity.getApplicationContext(), new Callback() {
            @Override
            public void onChecked(AppRelease release) {
                spinner.dismiss();
                // This one is shown now, so don't bring up the same thing on the main screen
                pendingRelease = null;
                if (release != null) {
                    showUpdateDialog(activity, release);
                }
                else {
                    Toast.makeText(activity, activity.getString(R.string.update_none,
                            BuildConfig.RELEASE_VERSION), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailed(Exception e) {
                spinner.dismiss();
                Toast.makeText(activity, activity.getString(R.string.update_check_failed,
                        e.getMessage()), Toast.LENGTH_LONG).show();
            }
        });
    }

    private static void check(final Context appContext, final Callback callback) {
        new Thread("UpdateCheck") {
            @Override
            public void run() {
                try {
                    AppRelease newest = AppRelease.findNewest(fetch(), BuildConfig.FLAVOR);
                    LimeLog.info("Update check: newest is " + (newest != null ? newest.version : "none") +
                            ", installed is " + BuildConfig.RELEASE_VERSION);
                    final AppRelease update =
                            newest != null && newest.isNewerThan(BuildConfig.RELEASE_VERSION) ? newest : null;

                    PreferenceManager.getDefaultSharedPreferences(appContext).edit()
                            .putLong(LAST_CHECK_PREF_STRING, System.currentTimeMillis())
                            .apply();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onChecked(update);
                        }
                    });
                } catch (final Exception e) {
                    // Including a bad URL or a reply that isn't a list of releases
                    LimeLog.warning("Update check failed: " + e);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onFailed(e);
                        }
                    });
                }
            }
        }.start();
    }

    private static String fetch() throws IOException {
        Request request = new Request.Builder()
                .url(BuildConfig.UPDATE_CHECK_URL)
                .header("Accept", "application/json")
                .build();
        try (Response response = getClient().newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code());
            }
            return response.body().string();
        }
    }

    private static void showUpdateDialog(final Activity activity, final AppRelease release) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(R.string.update_available_title)
                .setMessage(activity.getString(R.string.update_available_message,
                        release.version, BuildConfig.RELEASE_VERSION))
                .setPositiveButton(R.string.update_install, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        new UpdateInstaller(activity, release).start();
                    }
                })
                .setNegativeButton(R.string.update_later, null);
        if (release.pageUrl != null) {
            builder.setNeutralButton(R.string.update_whats_new, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    HelpLauncher.launchUrl(activity, release.pageUrl);
                }
            });
        }
        builder.show();
    }
}
