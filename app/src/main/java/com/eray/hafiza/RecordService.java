package com.eray.hafiza;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;

import java.util.Date;

/**
 * Basınca başlar, durdurulana kadar kaydeder. Kayıt 30 dakikalık parçalara bölünür;
 * her parça bitince arka planda yazıya dökülür. 16 kHz mono AAC: saatte ~14 MB.
 */
public class RecordService extends Service {
    static final String ACTION_STOP = "com.eray.hafiza.STOP";
    private static final String CHANNEL = "kayit";
    private static final long CHUNK_MS = 30 * 60 * 1000L;

    static volatile boolean running;
    static volatile long startedAt;
    static volatile String currentName;
    static volatile String lastError;

    private MediaRecorder rec;
    private ParcelFileDescriptor pfd;
    private PowerManager.WakeLock wakeLock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable rotate = () -> {
        try {
            stopChunk();
            startChunk();
        } catch (Exception e) {
            fail(e);
        }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopAll();
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;

        startInForeground();
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hafiza:kayit");
        wakeLock.acquire(24 * 60 * 60 * 1000L);
        try {
            lastError = null;
            startChunk();
            running = true;
            startedAt = System.currentTimeMillis();
            Transcriber.ping();
        } catch (Exception e) {
            fail(e);
        }
        return START_NOT_STICKY;
    }

    private void startChunk() throws Exception {
        String name = "kayit_" + Store.nameFmt().format(new Date()) + ".aac";
        Uri uri = Store.create(this, "audio/aac", name);
        pfd = getContentResolver().openFileDescriptor(uri, "w");
        if (pfd == null) throw new IllegalStateException("Ses dosyası açılamadı");

        rec = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
        rec.setAudioSource(MediaRecorder.AudioSource.MIC);
        rec.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS);
        rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        rec.setAudioChannels(1);
        rec.setAudioSamplingRate(16000);
        rec.setAudioEncodingBitRate(32000);
        rec.setOutputFile(pfd.getFileDescriptor());
        rec.prepare();
        rec.start();
        currentName = name;
        handler.postDelayed(rotate, CHUNK_MS);
    }

    private void stopChunk() {
        handler.removeCallbacks(rotate);
        if (rec != null) {
            try { rec.stop(); } catch (RuntimeException ignored) { }
            rec.release();
            rec = null;
        }
        if (pfd != null) {
            try { pfd.close(); } catch (Exception ignored) { }
            pfd = null;
        }
        currentName = null;
        Transcriber.kick(this);
    }

    private void stopAll() {
        stopChunk();
        running = false;
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        Transcriber.ping();
    }

    private void fail(Exception e) {
        lastError = "Kayıt hatası: " + e.getMessage();
        stopAll();
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Ses kaydı",
                NotificationManager.IMPORTANCE_LOW));

        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, RecordService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Hafıza kaydediyor")
                .setContentText("Durdurmak için dokunun ya da Durdur'a basın")
                .setUsesChronometer(true)
                .setWhen(System.currentTimeMillis())
                .setOngoing(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Durdur", stop).build())
                .build();

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(1, n);
        }
    }

    @Override
    public void onDestroy() {
        if (running) {
            stopChunk();
            running = false;
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
