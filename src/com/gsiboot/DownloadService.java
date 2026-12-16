package com.gsiboot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/**
 * Foreground service that owns the catalog download queue. One transfer runs at a time;
 * queued entries persist in the shared preferences, can be paused/resumed together and
 * can wait for Wi-Fi when the Wi-Fi-only option is enabled.
 */
public class DownloadService extends Service {
    static final String ACTION_START = "com.gsiboot.action.DOWNLOAD_START";
    static final String ACTION_PUMP = "com.gsiboot.action.DOWNLOAD_PUMP";
    static final String ACTION_CANCEL = "com.gsiboot.action.DOWNLOAD_CANCEL";
    static final String ACTION_PAUSE = "com.gsiboot.action.DOWNLOAD_PAUSE";
    static final String ACTION_RESUME = "com.gsiboot.action.DOWNLOAD_RESUME";
    static final String ACTION_UPDATE = "com.gsiboot.action.DOWNLOAD_UPDATE";

    static final String EXTRA_ENTRY = "entry";
    static final String EXTRA_STATE = "state";
    static final String EXTRA_TEXT = "text";
    static final String EXTRA_PERCENT = "percent";
    static final String STATE_PROGRESS = "progress", STATE_DONE = "done",
            STATE_ERROR = "error", STATE_CANCELLED = "cancelled", STATE_QUEUED = "queued",
            STATE_PAUSED = "paused", STATE_WAITING = "waiting";

    private static final String CHANNEL = "downloads";
    private static final int NOTIFICATION = 41;

    private static volatile boolean cancelRequested;
    private static volatile boolean pauseRequested;

    private Thread worker;
    private NotificationManager notifications;
    private String title = "GSI download";
    private int percent = -1;
    private String activeLabel = "";

    // ------------------------------------------------------------ static queue API

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE);
    }

    /** Adds an entry to the persistent queue and starts the worker when allowed. */
    static synchronized boolean enqueue(Context c, Sources.Entry entry) {
        if (entry == null) return false;
        SharedPreferences p = prefs(c);
        List<Sources.Entry> queue = DownloadQueue.decode(p.getString(DownloadQueue.KEY, "[]"));
        if (!DownloadQueue.add(queue, entry)) return false;
        p.edit().putString(DownloadQueue.KEY, DownloadQueue.encode(queue)).apply();
        send(c, STATE_QUEUED, L.f("%s queued", entry.label()), -1);
        pump(c);
        return true;
    }

    static void start(Context c, Sources.Entry entry) {
        enqueue(c, entry);
    }

    /** Starts the next queued entry when the queue is not paused and the network allows it. */
    static void pump(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean(DownloadQueue.PAUSED_KEY, false)) return;
        if (DownloadQueue.decode(p.getString(DownloadQueue.KEY, "[]")).isEmpty()) return;
        if (wifiOnly(c) && !isWifi(c)) {
            send(c, STATE_WAITING, L.t("Waiting for Wi-Fi"), -1);
            return;
        }
        try {
            Intent i = new Intent(c, DownloadService.class).setAction(ACTION_PUMP);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception ignored) {
        }
    }

    /** Pauses the whole queue, cancelling the active transfer (it resumes from the front). */
    static void pause(Context c) {
        prefs(c).edit().putBoolean(DownloadQueue.PAUSED_KEY, true).apply();
        pauseRequested = true;
        cancelRequested = true;
        send(c, STATE_PAUSED, L.t("Queue paused"), -1);
        try {
            c.startService(new Intent(c, DownloadService.class).setAction(ACTION_PAUSE));
        } catch (Exception ignored) {
        }
    }

    static void resume(Context c) {
        prefs(c).edit().putBoolean(DownloadQueue.PAUSED_KEY, false).apply();
        pauseRequested = false;
        cancelRequested = false;
        send(c, STATE_WAITING, L.t("Resuming queue"), -1);
        pump(c);
    }

    static void cancel(Context c) {
        cancelRequested = true;
        try {
            c.startService(new Intent(c, DownloadService.class).setAction(ACTION_CANCEL));
        } catch (Exception ignored) {
        }
    }

    static void clearQueue(Context c) {
        // Dropping every pending entry also cancels the active transfer.
        prefs(c).edit().putString(DownloadQueue.KEY, "[]").putBoolean(DownloadQueue.PAUSED_KEY, false).apply();
        cancel(c);
        send(c, STATE_CANCELLED, L.t("Queue cleared"), -1);
    }

    static void setWifiOnly(Context c, boolean on) {
        prefs(c).edit().putBoolean(DownloadQueue.WIFI_KEY, on).apply();
    }

    static boolean wifiOnly(Context c) {
        return prefs(c).getBoolean(DownloadQueue.WIFI_KEY, false);
    }

    static boolean isWifi(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            return caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
        } catch (Exception e) {
            return true;
        }
    }

    private static void send(Context c, String state, String text, int pct) {
        try {
            Intent i = new Intent(ACTION_UPDATE).setPackage(c.getPackageName())
                    .putExtra(EXTRA_STATE, state)
                    .putExtra(EXTRA_TEXT, text)
                    .putExtra(EXTRA_PERCENT, pct);
            c.sendBroadcast(i);
        } catch (Exception ignored) {
        }
    }

    private static synchronized Sources.Entry popNext(Context c) {
        SharedPreferences p = prefs(c);
        List<Sources.Entry> queue = DownloadQueue.decode(p.getString(DownloadQueue.KEY, "[]"));
        Sources.Entry e = DownloadQueue.pop(queue);
        if (e != null) p.edit().putString(DownloadQueue.KEY, DownloadQueue.encode(queue)).apply();
        return e;
    }

    private static synchronized void requeueFront(Context c, Sources.Entry entry) {
        if (entry == null) return;
        SharedPreferences p = prefs(c);
        List<Sources.Entry> queue = new ArrayList<>(DownloadQueue.decode(p.getString(DownloadQueue.KEY, "[]")));
        if (!DownloadQueue.contains(queue, DownloadQueue.slug(entry))) queue.add(0, entry);
        p.edit().putString(DownloadQueue.KEY, DownloadQueue.encode(queue)).apply();
    }

    // ------------------------------------------------------------ service lifecycle

    @Override public void onCreate() {
        super.onCreate();
        L.set(this);
        title = L.t("GSI download");
        notifications = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, L.t("GSI downloads"),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(L.t("Progress for catalog GSI downloads"));
            notifications.createNotificationChannel(channel);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_CANCEL.equals(action)) {
            cancelRequested = true;
            updateNotification(L.t("Cancelling…"), -1);
            if (worker == null) stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_PAUSE.equals(action)) {
            pauseRequested = true;
            cancelRequested = true;
            if (worker == null) {
                send(this, STATE_PAUSED, L.t("Queue paused"), -1);
                stopIdle();
            } else updateNotification(L.t("Pausing…"), -1);
            return START_NOT_STICKY;
        }
        if (ACTION_RESUME.equals(action)) {
            prefs(this).edit().putBoolean(DownloadQueue.PAUSED_KEY, false).apply();
            pauseRequested = false;
            cancelRequested = false;
            if (worker == null) pump(this);
            return START_NOT_STICKY;
        }
        if (!ACTION_PUMP.equals(action) && !ACTION_START.equals(action)) return START_NOT_STICKY;
        if (worker != null && worker.isAlive()) return START_NOT_STICKY;
        if (prefs(this).getBoolean(DownloadQueue.PAUSED_KEY, false)) {
            stopIdle();
            return START_NOT_STICKY;
        }
        if (wifiOnly(this) && !isWifi(this)) {
            send(this, STATE_WAITING, L.t("Waiting for Wi-Fi"), -1);
            stopIdle();
            return START_NOT_STICKY;
        }
        Sources.Entry entry = popNext(this);
        if (entry == null) {
            stopIdle();
            return START_NOT_STICKY;
        }
        startWorker(entry);
        return START_NOT_STICKY;
    }

    /** Stops a startForegroundService() invocation that has no work to do without tripping ANR. */
    private void stopIdle() {
        try {
            startForeground(NOTIFICATION, build(L.t("Waiting for Wi-Fi"), -1));
            stopForeground(true);
        } catch (Exception ignored) {
        }
        stopSelf();
    }

    private void startWorker(final Sources.Entry entry) {
        activeLabel = entry.label();
        title = L.t("Downloading…") + " " + entry.label();
        percent = -1;
        cancelRequested = false;
        pauseRequested = false;
        try {
            startForeground(NOTIFICATION, build(L.t("Preparing…"), -1));
        } catch (Exception e) {
            requeueFront(this, entry);
            post(STATE_ERROR, L.f("Could not start the download service: %s", e.getMessage()));
            stopSelf();
            return;
        }
        send(this, STATE_PROGRESS, L.t("Downloading…") + " " + entry.label(), -1);
        worker = new Thread(() -> {
            String state = STATE_DONE;
            String message = L.f("%s downloaded", entry.label());
            try {
                Root.init(this);
                GsiDownload.run(this, entry, new GsiDownload.Observer() {
                    @Override public void line(String s) { post(STATE_PROGRESS, s); }

                    @Override public boolean cancelled() { return cancelRequested; }

                    @Override public void progress(int pct, String text) {
                        percent = pct;
                        updateNotification(text, pct);
                    }
                });
            } catch (GsiDownload.Cancelled cancelled) {
                if (pauseRequested) {
                    requeueFront(this, entry);
                    state = STATE_PAUSED;
                    message = L.f("Paused: %s", entry.label());
                } else {
                    state = STATE_CANCELLED;
                    message = L.t("Download cancelled");
                }
            } catch (Throwable t) {
                state = STATE_ERROR;
                message = L.f("Download failed: %s", t.getMessage());
                post(STATE_PROGRESS, message);
            } finally {
                boolean wasPaused = pauseRequested;
                pauseRequested = false;
                cancelRequested = false;
                stopForeground(true);
                worker = null;
                if (STATE_DONE.equals(state)) post(STATE_DONE, message);
                else if (STATE_PAUSED.equals(state)) {
                    prefs(this).edit().putBoolean(DownloadQueue.PAUSED_KEY, true).apply();
                    post(STATE_PAUSED, message);
                } else post(state, message);
                stopSelf();
                if (!wasPaused && !prefs(this).getBoolean(DownloadQueue.PAUSED_KEY, false)) {
                    new Handler(Looper.getMainLooper()).post(() -> pump(this));
                }
            }
        }, "gsi-download");
        worker.start();
    }

    private void post(String state, String text) {
        send(this, state, text, percent);
        if (STATE_PROGRESS.equals(state)) updateNotification(text, percent);
    }

    private void updateNotification(String text, int pct) {
        if (notifications == null) return;
        try {
            notifications.notify(NOTIFICATION, build(L.t(text), pct));
        } catch (Exception ignored) {
        }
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
                .setContentText(L.t(text))
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_delete, L.t("Cancel"), cancel).build());
        if (pct >= 0) b.setProgress(100, pct, false);
        else b.setProgress(0, 0, true);
        return b.build();
    }

    @Override public void onDestroy() {
        if (worker != null) cancelRequested = true;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
