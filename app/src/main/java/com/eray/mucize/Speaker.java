package com.eray.mucize;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import java.util.Locale;

/** Trompet bitince sözü telefonun kendi sesiyle okur. */
final class Speaker {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable end;
    private TextToSpeech tts;
    private boolean closed;

    private Speaker(Runnable end) { this.end = end; }

    /** Telefon sessizdeyse (ve alarm düzeyi seçilmediyse) konuşma. */
    static boolean allowed(Context c, boolean loud) {
        int f = c.getSystemService(NotificationManager.class).getCurrentInterruptionFilter();
        if (loud) return f != NotificationManager.INTERRUPTION_FILTER_NONE;
        return c.getSystemService(AudioManager.class).getRingerMode() == AudioManager.RINGER_MODE_NORMAL && f <= NotificationManager.INTERRUPTION_FILTER_ALL;
    }

    static void say(Context ctx, String text, String sound, boolean loud, Runnable end) {
        Speaker s = new Speaker(end);
        long wait = "kraliyet".equals(sound) ? 4100 : "kisa".equals(sound) ? 1300 : 2500, t0 = SystemClock.elapsedRealtime();
        s.h.postDelayed(s::close, 9300);
        s.tts = new TextToSpeech(ctx.getApplicationContext(), st -> s.h.post(() -> {
            if (s.closed) return;
            if (st != TextToSpeech.SUCCESS || s.tts.setLanguage(new Locale("tr", "TR")) < 0) { Log.w("MucizeSes", "Türkçe ses yok"); s.close(); return; }
            s.tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(loud ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            s.tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String i) { Log.i("MucizeSes", "okunuyor"); }
                @Override public void onDone(String i) { s.h.post(s::close); }
                @Override public void onError(String i) { Log.w("MucizeSes", "okunamadı"); s.h.post(s::close); }
            });
            s.h.postDelayed(() -> { if (!s.closed) s.tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cagri"); }, Math.max(0, wait - (SystemClock.elapsedRealtime() - t0)));
        }));
    }

    private void close() {
        if (closed) return;
        closed = true;
        try { if (tts != null) tts.shutdown(); } catch (Exception ignored) { }
        if (end != null) end.run();
    }
}
