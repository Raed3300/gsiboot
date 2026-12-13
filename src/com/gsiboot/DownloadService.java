package com.gsiboot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/** Foreground service that owns a catalog download so it survives the activity and can be cancelled. */
public class DownloadService extends Service {
    static final String ACTION_START = "com.gsiboot.action.DOWNLOAD_START";
    static final String ACTION_CANCEL = "com.gsiboot.action.DOWNLOAD_CANCEL";
    static final String ACTION_UPDATE = "com.gsiboot.action.DOWNLOAD_UPDATE";

    static final String EXTRA_ENTRY = "entry";
    static final String EXTRA_STATE = "state";
    static final String EXTRA_TEXT = "text";
    static final String EXTRA_PERCENT = "percent";
    static final String STATE_PROGRESS = "progress", STATE_DONE = "done",
            STATE_ERROR = "error", STATE_CANCELLED = "cancelled";

    private static final String CHANNEL = "downloads";
    private static final int NOTIFICATION = 41;

    private static volatile boolean cancelRequested;

    private Thread worker;
    private NotificationManager notifications;
    private String title = "GSI download";
    private int percent = -1;

    static void start(Context c, Sources.Entry entry) {
        Intent i = new Intent(c, DownloadService.class)
                .setAction(ACTION_START)
                .putExtra(EXTRA_ENTRY, entry.toJson().toString());
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    static void cancel(Context c) {
        cancelRequested = true;
        c.startService(new Intent(c, DownloadService.class).setAction(ACTION_CANCEL));
    }

    @Override public void onCreate() {
        super.onCreate();
        notifications = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "GSI downloads",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Progress for catalog GSI downloads");
            notifications.createNotificationChannel(channel);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_CANCEL.equals(intent.getAction())) {
            cancelRequested = true;
            updateNotification("Cancelling…", -1);
            if (worker == null) stopSelf();
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(intent.getAction())) return START_NOT_STICKY;
        if (worker != null && worker.isAlive()) return START_NOT_STICKY;

        Sources.Entry entry;
        try {
            entry = Sources.Entry.fromJson(new org.json.JSONObject(intent.getStringExtra(EXTRA_ENTRY)));
        } catch (Exception e) {
            post(STATE_ERROR, "Invalid download request: " + e.getMessage());
            stopSelf();
            return START_NOT_STICKY;
        }

        cancelRequested = false;
        title = "Downloading " + entry.label();
        percent = -1;
        try {
            startForeground(NOTIFICATION, build("Preparing…", -1));
        } catch (Exception e) {
            post(STATE_ERROR, "Could not start the download service: " + e.getMessage());
            stopSelf();
            return START_NOT_STICKY;
        }

        worker = new Thread(() -> {
            try {
                Root.init(this);
                GsiDownload.run(this, entry, new GsiDownload.Observer() {
                    @Override public void line(String s) {
                        post(STATE_PROGRESS, s);
                    }

                    @Override public boolean cancelled() {
                        return cancelRequested;
                    }

                    @Override public void progress(int pct, String text) {
                        percent = pct;
                        updateNotification(text, pct);
                    }
                });
                post(STATE_DONE, entry.label() + " downloaded");
            } catch (GsiDownload.Cancelled cancelled) {
                post(STATE_CANCELLED, "Download cancelled");
            } catch (Throwable t) {
                post(STATE_ERROR, "Download failed: " + t.getMessage());
            } finally {
                stopForeground(true);
                stopSelf();
                worker = null;
            }
        }, "gsi-download");
        worker.start();
        return START_NOT_STICKY;
    }

    private void post(String state, String text) {
        Intent i = new Intent(ACTION_UPDATE).setPackage(getPackageName())
                .putExtra(EXTRA_STATE, state)
                .putExtra(EXTRA_TEXT, text)
                .putExtra(EXTRA_PERCENT, percent);
        sendBroadcast(i);
        if (STATE_PROGRESS.equals(state)) updateNotification(text, percent);
    }

    private void updateNotification(String text, int pct) {
        notifications.notify(NOTIFICATION, build(text, pct));
    }

    private Notification build(String text, int pct) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent content = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent cancel = PendingIntent.getService(this, 2,
                new Intent(this, DownloadService.class).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_delete, "Cancel", cancel).build());
        if (pct >= 0) b.setProgress(100, pct, false);
        else b.setProgress(0, 0, true);
        return b.build();
    }

    @Override public void onDestroy() {
        cancelRequested = true;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
