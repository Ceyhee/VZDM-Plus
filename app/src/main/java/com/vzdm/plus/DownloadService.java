package com.vzdm.plus;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.util.List;

public final class DownloadService extends Service {
    public static final String ACTION_PAUSE_ALL = "com.vzdm.plus.PAUSE_ALL";
    public static final String ACTION_RESUME_ALL = "com.vzdm.plus.RESUME_ALL";
    private static final String CHANNEL_ID = "downloads";
    private static final int NOTIFICATION_ID = 1001;

    private DownloadEngine engine;
    private DownloadStore store;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean foregroundStarted = false;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateNotification();
            handler.postDelayed(this, 1000L);
        }
    };

    private final DownloadStore.Listener listener = this::updateNotification;

    private Notification buildNotification() {
        List<DownloadItem> activeItems = this.engine.activeItems();
        List<DownloadItem> waitingItems = this.engine.waitingItems();

        String title;
        String subtitle;
        int progress = -1;

        if (activeItems.isEmpty()) {
            if (!waitingItems.isEmpty()) {
                title = waitingItems.size() + " download menunggu jaringan";
                subtitle = Settings.wifiOnly(this) && !this.engine.isOnWifi()
                        ? "Otomatis lanjut saat WiFi terhubung"
                        : "Otomatis lanjut saat koneksi kembali";
            } else {
                title = "VZDM+";
                subtitle = "Menyiapkan download...";
            }
        } else if (activeItems.size() == 1) {
            DownloadItem item = activeItems.get(0);
            title = item.fileName != null ? item.fileName : "Mengunduh...";
            progress = item.percent();
            if (item.status == DownloadItem.Status.MERGING) {
                subtitle = "Menyimpan ke Download • " + Math.max(0, progress) + "%";
            } else {
                StringBuilder sb = new StringBuilder();
                if (progress >= 0) {
                    sb.append(progress).append("% • ");
                }
                sb.append(Fmt.bytes(item.downloadedBytes()));
                long est = item.estimatedTotalBytes();
                if (est > 0) {
                    sb.append(" / ").append(Fmt.bytes(est));
                }
                sb.append(" • ").append(Fmt.speed(item.speedBps));
                long eta = item.etaSeconds();
                if (eta >= 0) {
                    sb.append(" • ").append(Fmt.eta(eta));
                }
                subtitle = sb.toString();
            }
        } else {
            long totalSpeed = 0L;
            long sumDownloaded = 0L;
            long sumTotal = 0L;
            boolean allKnown = true;
            for (DownloadItem item : activeItems) {
                totalSpeed += item.speedBps;
                long est = item.estimatedTotalBytes();
                if (est > 0) {
                    sumDownloaded += item.downloadedBytes();
                    sumTotal += est;
                } else {
                    allKnown = false;
                }
            }
            if (allKnown && sumTotal > 0) {
                progress = (int) Math.min(100L, (sumDownloaded * 100L) / sumTotal);
            }
            title = activeItems.size() + " download berjalan" + (progress >= 0 ? " (" + progress + "%)" : "");
            subtitle = Fmt.speed(totalSpeed) + (waitingItems.isEmpty() ? "" : " • " + waitingItems.size() + " antre");
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent pauseIntent = new Intent(this, DownloadService.class);
        pauseIntent.setAction(ACTION_PAUSE_ALL);
        PendingIntent pausePi = PendingIntent.getService(this, 1, pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(android.R.drawable.ic_media_pause, "Jeda semua", pausePi);

        if (progress >= 0) {
            b.setProgress(100, progress, false);
        } else {
            b.setProgress(0, 0, true);
        }
        return b.build();
    }

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Download", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Progress download VZDM+");
            nm.createNotificationChannel(ch);
        }
    }

    private void startForegroundWith(Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            this.foregroundStarted = true;
        } catch (Exception ignored) {
        }
    }

    private void updateNotification() {
        if (!this.engine.hasActiveOrQueued()) {
            stopForeground(true);
            stopSelf();
            return;
        }
        NotificationManager nm = (NotificationManager) getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        this.store = DownloadStore.get(this);
        this.engine = DownloadEngine.get(this);
        createChannel();
        this.store.addListener(this.listener);
        startForegroundWith(buildNotification());
        this.handler.post(this.ticker);
    }

    @Override
    public void onDestroy() {
        this.handler.removeCallbacks(this.ticker);
        if (this.store != null) {
            this.store.removeListener(this.listener);
        }
        super.onDestroy();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String act = intent.getAction();
            if (ACTION_PAUSE_ALL.equals(act)) {
                this.engine.pauseAll();
            } else if (ACTION_RESUME_ALL.equals(act)) {
                this.engine.resumeAll();
            }
        }
        if (!this.foregroundStarted) {
            startForegroundWith(buildNotification());
        }
        updateNotification();
        return START_STICKY;
    }
}
