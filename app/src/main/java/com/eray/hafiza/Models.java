package com.eray.hafiza;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;

/** Yapay zekâ model dosyaları: hangi model, nereden indirilir, nerede durur. */
final class Models {

    static final class Llm {
        final String id, label, file, url;
        final long approxBytes, kvBytesPerToken;
        final int maxCtx;

        Llm(String id, String label, String file, String url, long approxBytes, long kvBytesPerToken, int maxCtx) {
            this.id = id; this.label = label; this.file = file; this.url = url;
            this.approxBytes = approxBytes; this.kvBytesPerToken = kvBytesPerToken; this.maxCtx = maxCtx;
        }
    }

    private static final long MB = 1024L * 1024;

    // Qwen3: düşünme modu olan, Türkçe dahil çok dilli açık model (Apache 2.0).
    // kvBytesPerToken = katman × KV başı × 128 × 2 (K,V) × 2 bayt
    static final Llm SMALL = new Llm("qwen3-1.7b", "Hafif — Qwen3 1.7B (≈1,1 GB, 4 GB+ RAM)",
            "Qwen3-1.7B-Q4_K_M.gguf",
            "https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf",
            1100 * MB, 28L * 8 * 128 * 2 * 2, 32768);
    static final Llm LARGE = new Llm("qwen3-4b", "Güçlü — Qwen3 4B (≈2,5 GB, 8 GB+ RAM)",
            "Qwen3-4B-Q4_K_M.gguf",
            "https://huggingface.co/unsloth/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
            2500 * MB, 36L * 8 * 128 * 2 * 2, 32768);

    static final String WHISPER_FILE = "ggml-small-q5_1.bin";
    static final String WHISPER_URL = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin";
    static final long WHISPER_BYTES = 190 * MB;

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "models");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** Kullanıcının seçimi; "auto" ise toplam RAM'e göre seçilir. */
    static Llm llm(Context c) {
        String pick = Store.prefs(c).getString("llm", "auto");
        if (SMALL.id.equals(pick)) return SMALL;
        if (LARGE.id.equals(pick)) return LARGE;
        return Device.totalRam(c) >= 7500 * MB ? LARGE : SMALL;
    }

    static File llmFile(Context c) { return new File(dir(c), llm(c).file); }
    static File whisperFile(Context c) { return new File(dir(c), WHISPER_FILE); }

    static boolean ready(Context c) {
        return llmFile(c).isFile() && whisperFile(c).isFile();
    }

    interface Progress { void on(String what, long done, long total); }

    /** Eksik modelleri indirir (kesilirse kaldığı yerden devam eder), kullanılmayan eski modelleri siler. */
    static void downloadMissing(Context c, Progress p) throws IOException {
        File w = whisperFile(c);
        if (!w.isFile()) fetch(WHISPER_URL, w, "Ses modeli", p);
        File l = llmFile(c);
        if (!l.isFile()) fetch(llm(c).url, l, "Yapay zekâ modeli", p);
        cleanup(c);
    }

    /** Seçili olmayan model dosyalarını ve yarım indirmeleri siler: diskte çöp kalmaz. */
    static void cleanup(Context c) {
        String keepL = llm(c).file;
        File[] files = dir(c).listFiles();
        if (files == null) return;
        for (File f : files) {
            String n = f.getName();
            boolean keep = n.equals(keepL) || n.equals(WHISPER_FILE)
                    || n.equals(keepL + ".part") || n.equals(WHISPER_FILE + ".part");
            //noinspection ResultOfMethodCallIgnored
            if (!keep) f.delete();
        }
    }

    private static void fetch(String url, File target, String what, Progress p) throws IOException {
        File part = new File(target.getPath() + ".part");
        for (int redirects = 0; ; ) {
            long have = part.isFile() ? part.length() : 0;
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(20_000);
            h.setReadTimeout(60_000);
            if (have > 0) h.setRequestProperty("Range", "bytes=" + have + "-");
            int code = h.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = h.getHeaderField("Location");
                h.disconnect();
                if (loc == null || ++redirects > 8) throw new IOException("İndirme yönlendirmesi başarısız");
                url = new URL(new URL(url), loc).toString();
                continue;
            }
            if (code == 416) { h.disconnect(); break; }               // zaten tamamı inmiş
            if (code != 200 && code != 206) { h.disconnect(); throw new IOException("İndirme hatası: HTTP " + code); }
            if (code == 200) have = 0;                                  // sunucu devamı desteklemiyor
            long total = have + Math.max(0, h.getContentLengthLong());
            try (InputStream in = h.getInputStream(); RandomAccessFile out = new RandomAccessFile(part, "rw")) {
                out.setLength(have);
                out.seek(have);
                byte[] buf = new byte[256 * 1024];
                long done = have, lastReport = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    if (done - lastReport > 2 * MB) { p.on(what, done, total); lastReport = done; }
                }
                p.on(what, done, total);
            } finally {
                h.disconnect();
            }
            break;
        }
        if (!part.renameTo(target)) throw new IOException("Model dosyası kaydedilemedi");
    }
}
