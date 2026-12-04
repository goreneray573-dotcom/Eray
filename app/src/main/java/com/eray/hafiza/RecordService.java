package com.eray.hafiza;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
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
import android.os.Process;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Ses kaydı + cihaz üzerinde yazıya dökme.
 * Kayıt 5 dakikalık parçalara bölünür; her parça biter bitmez Whisper ile yazıya dökülür.
 * Ses modeli yalnızca iş varken bellekte durur, iş bitince hemen boşaltılır.
 */
public class RecordService extends Service {
    static final String ACTION_START = "com.eray.hafiza.START";
    static final String ACTION_STOP = "com.eray.hafiza.STOP";
    static final String ACTION_TRANSCRIBE = "com.eray.hafiza.TRANSCRIBE";
    private static final String CHANNEL = "hafiza";
    private static final long CHUNK_MS = 5 * 60 * 1000L;

    static volatile boolean recording;
    static volatile long startedAt;
    static volatile String currentName;
    static volatile String lastError;
    static volatile String work = "";

    private MediaRecorder rec;
    private ParcelFileDescriptor pfd;
    private PowerManager.WakeLock wakeLock;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean queued = new AtomicBoolean(false);
    private volatile boolean working;

    private final Runnable rotate = () -> {
        try {
            stopChunk();
            startChunk();
        } catch (Exception e) {
            fail(e);
        }
    };

    static void transcribeLater(Context c) {
        if (recording || !Models.ready(c) || Store.tree(c) == null || pendingCount(c) == 0) return;
        try {
            c.startForegroundService(new Intent(c, RecordService.class).setAction(ACTION_TRANSCRIBE));
        } catch (Exception ignored) { }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            if (recording) stopRecording();
            schedule();
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action) && !recording) {
            foreground(true);
            try {
                lastError = null;
                acquireWake();
                startChunk();
                recording = true;
                startedAt = System.currentTimeMillis();
            } catch (Exception e) {
                fail(e);
            }
            UiBus.ping();
            return START_NOT_STICKY;
        }
        foreground(recording);
        schedule();
        return START_NOT_STICKY;
    }

    // ---------------- Kayıt ----------------

    private void startChunk() throws Exception {
        String name = "kayit_" + Store.nameFmt().format(new Date()) + ".aac";
        Uri uri = Store.create(this, "audio/aac", name);
        pfd = getContentResolver().openFileDescriptor(uri, "w");
        if (pfd == null) throw new IllegalStateException("Ses dosyası açılamadı");
        rec = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
        rec.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION); // konuşmaya ayarlı mikrofon
        rec.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS);
        rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        rec.setAudioChannels(1);
        rec.setAudioSamplingRate(Audio.RATE);
        rec.setAudioEncodingBitRate(32000);
        rec.setOutputFile(pfd.getFileDescriptor());
        rec.prepare();
        rec.start();
        currentName = name;
        main.postDelayed(rotate, CHUNK_MS);
    }

    private void stopChunk() {
        main.removeCallbacks(rotate);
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
        schedule();
    }

    private void stopRecording() {
        stopChunk();
        recording = false;
        releaseWake();
        foreground(false);
        UiBus.ping();
    }

    private void fail(Exception e) {
        lastError = "Kayıt hatası: " + e.getMessage();
        if (recording || rec != null) stopRecording();
        maybeStop();
    }

    // ---------------- Yazıya dökme ----------------

    private void schedule() {
        if (queued.compareAndSet(false, true)) worker.execute(this::transcribeAll);
    }

    private void transcribeAll() {
        queued.set(false);
        working = true;
        Native.cancelWhisper(false);
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT);
        long whisper = 0;
        try {
            if (!Models.ready(this)) {
                work = "Yazıya dökmek için önce modelleri indirin (⚙ Ayarlar).";
                return;
            }
            while (true) {
                List<Store.Entry> todo = pending(this);
                if (todo.isEmpty()) break;
                for (int i = 0; i < todo.size(); i++) {
                    Store.Entry e = todo.get(i);
                    work = "Yazıya dökülüyor… (" + (todo.size() - i) + " parça)";
                    UiBus.ping();
                    notifyStatus();
                    String text;
                    short[] pcm = Audio.decode(this, e.uri);
                    float[] speech = Audio.speechOnly(pcm);
                    pcm = null; // belleği hemen bırak
                    if (speech == null) {
                        text = Store.NO_SPEECH;
                    } else {
                        if (whisper == 0) {
                            Ai.init(this);
                            whisper = Native.whisperLoad(Models.whisperFile(this).getPath());
                            if (whisper == 0) throw new IllegalStateException("Ses modeli açılamadı");
                        }
                        byte[] out = Native.whisperRun(whisper, speech, Device.threads(), "tr");
                        if (out == null) return; // iptal
                        text = new String(out, StandardCharsets.UTF_8).trim();
                        if (text.isEmpty()) text = Store.NO_SPEECH;
                    }
                    Store.writeText(this, base(e.name) + ".txt", text);
                }
            }
            work = "";
        } catch (Throwable t) {
            work = "Yazıya dökme hatası: " + t.getMessage();
        } finally {
            if (whisper != 0) Native.whisperFree(whisper); // ses modeli bellekten tamamen çıkar
            working = false;
            UiBus.ping();
            main.post(this::maybeStop);
        }
    }

    private static int pendingCount(Context c) {
        return pending(c).size();
    }

    private static List<Store.Entry> pending(Context c) {
        List<Store.Entry> all = Store.list(c);
        Set<String> done = new HashSet<>();
        for (Store.Entry e : all) if (e.name.endsWith(".txt")) done.add(base(e.name));
        List<Store.Entry> out = new ArrayList<>();
        for (Store.Entry e : all) {
            if (e.time >= 0 && e.name.endsWith(".aac") && !done.contains(base(e.name))
                    && !e.name.equals(currentName)) out.add(e);
        }
        out.sort((a, b) -> a.name.compareTo(b.name));
        return out;
    }

    private static String base(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(0, i) : name;
    }

    private void maybeStop() {
        if (recording || working || queued.get()) return;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    // ---------------- Bildirim ----------------

    private void foreground(boolean mic) {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
            if (mic) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            startForeground(1, n, type);
        } else {
            startForeground(1, n);
        }
    }

    private void notifyStatus() {
        main.post(() -> getSystemService(NotificationManager.class).notify(1, buildNotification()));
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Kayıt ve yazıya dökme",
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .setContentIntent(open);
        if (recording || rec != null) {
            PendingIntent stop = PendingIntent.getService(this, 1,
                    new Intent(this, RecordService.class).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.setContentTitle("Hafıza kaydediyor")
                    .setUsesChronometer(true)
                    .setWhen(startedAt > 0 ? startedAt : System.currentTimeMillis())
                    .addAction(new Notification.Action.Builder(null, "Durdur", stop).build());
        } else {
            b.setContentTitle("Hafıza").setContentText(work.isEmpty() ? "Yazıya dökülüyor…" : work);
        }
        return b.build();
    }

    private void acquireWake() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hafiza:kayit");
        wakeLock.acquire(24 * 60 * 60 * 1000L);
    }

    private void releaseWake() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }

    @Override
    public void onDestroy() {
        if (recording) {
            main.removeCallbacks(rotate);
            if (rec != null) { try { rec.stop(); } catch (RuntimeException ignored) { } rec.release(); rec = null; }
            if (pfd != null) { try { pfd.close(); } catch (Exception ignored) { } pfd = null; }
            recording = false;
            currentName = null;
        }
        releaseWake();
        Native.cancelWhisper(true);
        worker.shutdown();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
