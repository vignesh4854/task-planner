package com.taskplanner.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

import androidx.core.app.NotificationCompat;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Plays the (custom) alarm sound in a loop and asks Android to show the alarm popup
 * (the app's own screen, via a full-screen intent) until every ringing alarm is answered.
 */
public class AlarmService extends Service {
    static final String ACTION_STOP = "com.taskplanner.app.STOP_ALARM";
    static final String EXTRA_ALARM = "tp_alarm";
    private static final String CHANNEL = "tp_alarm_ring";
    private static final int NOTIF_ID = 4242;
    private static final long AUTO_STOP_MS = 2 * 60 * 1000;

    /** Alarms that are ringing right now: {taskId, date, title, body}. */
    private static final List<String[]> active = new ArrayList<String[]>();

    static synchronized List<String[]> snapshot() {
        return new ArrayList<String[]>(active);
    }

    static synchronized boolean isRinging() {
        return !active.isEmpty();
    }

    static synchronized void addActive(String taskId, String date, String title, String body) {
        for (String[] a : active) {
            if (a[0].equals(taskId) && a[1].equals(date) && a[2].equals(title)) return;
        }
        active.add(new String[]{taskId, date, title, body});
    }

    /** Returns how many alarms are still ringing after removing this one. */
    static synchronized int removeActive(String taskId, String date) {
        for (int i = active.size() - 1; i >= 0; i--) {
            String[] a = active.get(i);
            if (a[0].equals(taskId) && a[1].equals(date)) active.remove(i);
        }
        return active.size();
    }

    static synchronized void clearActive() {
        active.clear();
    }

    private MediaPlayer player;
    private Vibrator vibrator;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoStop = new Runnable() {
        @Override
        public void run() {
            stopRinging();
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopRinging();
            return START_NOT_STICKY;
        }
        String title = intent != null ? intent.getStringExtra("title") : "";
        String body = intent != null ? intent.getStringExtra("body") : "";
        String path = intent != null ? intent.getStringExtra("path") : "";
        String taskId = intent != null ? intent.getStringExtra("taskId") : "";
        String date = intent != null ? intent.getStringExtra("date") : "";
        addActive(taskId == null ? "" : taskId, date == null ? "" : date, title == null ? "" : title, body == null ? "" : body);

        Notification n = buildNotification();
        try {
            startForegroundCompat(n);
        } catch (Exception e) {
            // could not become a foreground service: show the notification normally and keep playing
            try {
                ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).notify(NOTIF_ID, n);
            } catch (Exception ignored) {
            }
        }
        if (player == null) startSound(path);
        if (vibrator == null) startVibration();
        handler.removeCallbacks(autoStop);
        handler.postDelayed(autoStop, AUTO_STOP_MS);
        return START_NOT_STICKY;
    }

    private Notification buildNotification() {
        List<String[]> now = snapshot();
        String title = "Task reminder";
        String text = "";
        if (now.size() == 1) {
            title = now.get(0)[2].isEmpty() ? title : now.get(0)[2];
            text = now.get(0)[3];
        } else if (now.size() > 1) {
            title = now.size() + " alarms";
            StringBuilder sb = new StringBuilder();
            for (String[] a : now) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(a[2]);
            }
            text = sb.toString();
        }
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
        // Opening the app with this extra shows the alarm popup (also over the lock screen)
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent openPi = null;
        if (open != null) {
            open.putExtra(EXTRA_ALARM, true);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            openPi = PendingIntent.getActivity(this, 5, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }
        Intent stop = new Intent(this, AlarmService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stop, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .addAction(0, "Silence", stopPi);
        if (openPi != null) {
            b.setContentIntent(openPi);
            b.setFullScreenIntent(openPi, true);
        }
        return b.build();
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void startSound(String path) {
        releasePlayer();
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
        boolean ok = false;
        if (path != null && !path.isEmpty() && new File(path).exists()) {
            ok = tryPlay(path, null, attrs);
        }
        if (!ok) {
            Uri def = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (def == null) def = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            tryPlay(null, def, attrs);
        }
    }

    private boolean tryPlay(String path, Uri uri, AudioAttributes attrs) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(attrs);
            if (path != null) mp.setDataSource(path);
            else mp.setDataSource(this, uri);
            mp.setLooping(true);
            mp.prepare();
            mp.start();
            player = mp;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private void startVibration() {
        try {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator == null) return;
            long[] pattern = {0, 600, 400};
            if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0));
            else vibrator.vibrate(pattern, 0);
        } catch (Exception ignored) {
        }
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            player.release();
            player = null;
        }
    }

    private void stopRinging() {
        handler.removeCallbacks(autoStop);
        releasePlayer();
        try {
            if (vibrator != null) vibrator.cancel();
        } catch (Exception ignored) {
        }
        vibrator = null;
        clearActive();
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(autoStop);
        releasePlayer();
        try {
            if (vibrator != null) vibrator.cancel();
        } catch (Exception ignored) {
        }
        clearActive();
        super.onDestroy();
    }
}
