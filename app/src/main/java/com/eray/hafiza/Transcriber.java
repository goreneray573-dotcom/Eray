package com.eray.hafiza;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Yazıya dökülmemiş ses parçalarını sırayla Gemini'ye gönderir; .txt olarak yanına kaydeder. */
final class Transcriber {
    private static final ExecutorService EX = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean queued = new AtomicBoolean(false);

    static volatile String status = "";
    static volatile Runnable listener;

    static void ping() {
        Runnable l = listener;
        if (l != null) MAIN.post(l);
    }

    static void kick(Context ctx) {
        Context c = ctx.getApplicationContext();
        if (!queued.compareAndSet(false, true)) return;
        EX.execute(() -> {
            queued.set(false);
            run(c);
        });
    }

    private static void run(Context c) {
        if (Gemini.key(c).isEmpty() || Store.tree(c) == null) return;
        List<Store.Entry> all = Store.list(c);
        Set<String> done = new HashSet<>();
        for (Store.Entry e : all) if (e.name.endsWith(".txt")) done.add(base(e.name));

        all.sort((a, b) -> a.name.compareTo(b.name));
        int left = 0;
        for (Store.Entry e : all) if (isPending(e, done)) left++;

        for (Store.Entry e : all) {
            if (!isPending(e, done)) continue;
            status = "Yazıya dökülüyor… (" + left + " parça kaldı)";
            ping();
            String text;
            try {
                text = Gemini.transcribe(c, e.uri);
                if (text.isEmpty()) text = "[konuşma yok]";
            } catch (Gemini.ApiError err) {
                if (err.code == 400) {
                    text = "[yazıya dökülemedi: " + err.getMessage() + "]";
                } else {
                    status = err.getMessage() + " — sonra tekrar denenecek.";
                    ping();
                    return;
                }
            } catch (IOException err) {
                status = "İnternet yok ya da bağlantı koptu — sonra tekrar denenecek.";
                ping();
                return;
            }
            try {
                Store.writeText(c, base(e.name) + ".txt", text);
            } catch (IOException err) {
                status = "Klasöre yazılamadı: " + err.getMessage();
                ping();
                return;
            }
            left--;
        }
        status = "";
        ping();
    }

    private static boolean isPending(Store.Entry e, Set<String> done) {
        return e.time >= 0 && e.name.endsWith(".aac") && !done.contains(base(e.name))
                && !e.name.equals(RecordService.currentName);
    }

    private static String base(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(0, i) : name;
    }
}
