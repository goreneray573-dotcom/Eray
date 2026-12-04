package com.eray.hafiza;

import android.app.ActivityManager;
import android.content.Context;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

/** Cihazın işlemci ve belleğini ölçer; yapay zekâ ayarlarını buna göre seçer. */
final class Device {
    private static int threads = -1;

    /**
     * Hızlı çekirdek sayısı. big.LITTLE işlemcilerde yavaş çekirdekler hesaplamayı geciktirir
     * (diğerleri onları bekler), bu yüzden en yavaş küme dışarıda bırakılır.
     */
    static synchronized int threads() {
        if (threads > 0) return threads;
        int n = Runtime.getRuntime().availableProcessors();
        List<Long> freqs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            long f = readLong("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (f > 0) freqs.add(f);
        }
        int t;
        if (freqs.size() == n && n > 0) {
            long min = Long.MAX_VALUE;
            for (long f : freqs) min = Math.min(min, f);
            int fast = 0;
            for (long f : freqs) if (f > min) fast++;
            t = fast == 0 ? n : fast;            // tek kümeli işlemci: hepsi
            if (n >= 4) t = Math.max(t, 4);       // çok az hızlı çekirdek varsa 4'e tamamla
        } else {
            t = Math.min(4, n);
        }
        threads = Math.max(1, Math.min(t, 8));
        return threads;
    }

    static long totalRam(Context c) {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return mi.totalMem;
    }

    static long availRam(Context c) {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return mi.availMem;
    }

    /** O anki boş belleğe göre en büyük güvenli bağlam (belirteç) uzunluğu. */
    static int maxContext(Context c, Models.Llm m) {
        long free = availRam(c) - 400L * 1024 * 1024;           // sisteme pay bırak
        long tokens = Math.max(0, free / 2) / m.kvBytesPerToken; // boş belleğin en fazla yarısı
        int ctx = (int) Math.min(m.maxCtx, tokens);
        ctx = (ctx / 1024) * 1024;
        return Math.max(2048, ctx);
    }

    private static long readLong(String path) {
        try (BufferedReader r = new BufferedReader(new FileReader(path))) {
            return Long.parseLong(r.readLine().trim());
        } catch (Exception e) {
            return -1;
        }
    }
}
