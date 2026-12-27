package com.limelight.update;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Toast;

import com.limelight.LimeLog;
import com.limelight.R;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import okhttp3.Call;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Downloads a release's APK straight into an install session, then hands it to Android, which
 * asks the user to confirm. Android only installs it over this app if it has the same application
 * ID and was signed with the same key.
 */
class UpdateInstaller {
    private final Activity activity;
    private final Context appContext;
    private final PackageInstaller installer;
    private final AppRelease release;
    private final Call call;

    private ProgressDialog progress;
    private volatile boolean canceled;

    UpdateInstaller(Activity activity, AppRelease release) {
        this.activity = activity;
        this.appContext = activity.getApplicationContext();
        this.installer = appContext.getPackageManager().getPackageInstaller();
        this.release = release;
        this.call = UpdateChecker.getClient().newCall(new Request.Builder().url(release.apkUrl).build());
    }

    void start() {
        progress = new ProgressDialog(activity);
        progress.setTitle(activity.getString(R.string.update_downloading, release.version));
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setProgressNumberFormat(null);
        progress.setMax(100);
        progress.setIndeterminate(release.apkSize <= 0);
        progress.setCanceledOnTouchOutside(false);
        progress.setButton(DialogInterface.BUTTON_NEGATIVE, activity.getString(android.R.string.cancel),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.cancel();
                    }
                });
        progress.setOnCancelListener(new DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(DialogInterface dialog) {
                canceled = true;
                call.cancel();
            }
        });
        progress.show();

        new Thread("UpdateDownload") {
            @Override
            public void run() {
                download();
            }
        }.start();
    }

    private void download() {
        int sessionId = -1;
        try {
            // Left over from an update that was never confirmed
            for (PackageInstaller.SessionInfo session : installer.getMySessions()) {
                abandon(session.getSessionId());
            }

            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(appContext.getPackageName());
            if (release.apkSize > 0) {
                params.setSize(release.apkSize);
            }
            sessionId = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(sessionId)) {
                writeApk(session);
            }
        } catch (final Exception e) {
            if (sessionId != -1) {
                abandon(sessionId);
            }
            if (!canceled) {
                LimeLog.warning("Update download failed: " + e);
            }
            activity.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    closeProgress();
                    if (!canceled) {
                        showFailure(appContext, e.getMessage());
                    }
                }
            });
            return;
        }

        final int finishedSessionId = sessionId;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                closeProgress();
                if (canceled) {
                    abandon(finishedSessionId);
                }
                else if (isAppInForeground()) {
                    commit(finishedSessionId);
                }
                else {
                    // Android wouldn't let its confirmation open now
                    showReadyDialog(finishedSessionId);
                }
            }
        });
    }

    private void writeApk(PackageInstaller.Session session) throws IOException, NoSuchAlgorithmException {
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        long written = 0;
        try (Response response = call.execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code());
            }

            try (InputStream in = response.body().byteStream();
                 OutputStream out = session.openWrite("update.apk", 0, release.apkSize > 0 ? release.apkSize : -1)) {
                byte[] buffer = new byte[64 * 1024];
                int lastPercent = 0;
                int length;
                while ((length = in.read(buffer)) != -1) {
                    out.write(buffer, 0, length);
                    sha256.update(buffer, 0, length);
                    written += length;

                    if (release.apkSize > 0) {
                        int percent = (int) Math.min(100, written * 100 / release.apkSize);
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            // This one may be called from any thread
                            progress.setProgress(percent);
                        }
                    }
                }
                session.fsync(out);
            }
        }

        StringBuilder hash = new StringBuilder();
        for (byte b : sha256.digest()) {
            hash.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
        }
        if ((release.apkSize > 0 && written != release.apkSize) ||
                (release.apkSha256 != null && !release.apkSha256.contentEquals(hash))) {
            throw new IOException(appContext.getString(R.string.update_damaged));
        }
    }

    private void commit(int sessionId) {
        // Android adds the result to the intent, so it has to be mutable
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        PendingIntent result = PendingIntent.getBroadcast(appContext, sessionId,
                new Intent(appContext, UpdateInstallReceiver.class), flags);

        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            session.commit(result.getIntentSender());
        } catch (Exception e) {
            LimeLog.warning("Update install failed: " + e);
            abandon(sessionId);
            showFailure(appContext, e.getMessage());
        }
    }

    private void showReadyDialog(final int sessionId) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            abandon(sessionId);
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.update_ready_title)
                .setMessage(activity.getString(R.string.update_ready_message, release.version))
                .setPositiveButton(R.string.update_install, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        commit(sessionId);
                    }
                })
                .setNegativeButton(R.string.update_later, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.cancel();
                    }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override
                    public void onCancel(DialogInterface dialog) {
                        abandon(sessionId);
                    }
                })
                .show();
    }

    private static boolean isAppInForeground() {
        ActivityManager.RunningAppProcessInfo info = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(info);
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    private void closeProgress() {
        if (!activity.isDestroyed() && progress.isShowing()) {
            progress.dismiss();
        }
    }

    private void abandon(int sessionId) {
        try {
            installer.abandonSession(sessionId);
        } catch (Exception e) {
            // Already gone
            LimeLog.info("Couldn't abandon install session " + sessionId + ": " + e);
        }
    }

    static void showFailure(Context context, String reason) {
        Toast.makeText(context, context.getString(R.string.update_failed, reason), Toast.LENGTH_LONG).show();
    }
}
