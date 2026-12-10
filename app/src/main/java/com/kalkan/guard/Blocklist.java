package com.kalkan.guard;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Zararlı alan adı listesi: yükleme, güncelleme ve eşleştirme. */
public final class Blocklist {

    /** Güncel, herkese açık tehdit listeleri (hosts biçimi). */
    static final String[] SOURCES = {
            // abuse.ch URLhaus: zararlı yazılım dağıtan alan adları
            "https://urlhaus.abuse.ch/downloads/hostfile/",
            // malware-filter: oltalama (phishing) alan adları
            "https://malware-filter.gitlab.io/malware-filter/phishing-filter-hosts.txt",
    };

    private static final String FILE_NAME = "blocklist.txt";
    private static final long STALE_MS = 24L * 60 * 60 * 1000;

    private static volatile Set<String> domains = Collections.emptySet();
    public static volatile long lastUpdated = 0;

    private Blocklist() {}

    public static int size() {
        return domains.size();
    }

    /** Alan adı veya üst alan adlarından biri listedeyse true. */
    public static boolean isBlocked(String name) {
        Set<String> set = domains;
        String n = name;
        while (true) {
            if (set.contains(n)) return true;
            int dot = n.indexOf('.');
            if (dot < 0) return false;
            n = n.substring(dot + 1);
        }
    }

    public static synchronized void load(Context ctx) {
        Set<String> set = new HashSet<>();
        try (InputStream in = ctx.getAssets().open("seed.txt")) {
            parse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)), set);
        } catch (IOException ignored) {
        }
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        if (f.exists()) {
            try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                parse(r, set);
            } catch (IOException ignored) {
            }
            lastUpdated = f.lastModified();
        }
        domains = set;
    }

    public static boolean isStale(Context ctx) {
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        return !f.exists() || System.currentTimeMillis() - f.lastModified() > STALE_MS;
    }

    /** Listeleri internetten indirir. Yeni toplam alan adı sayısını döndürür; hiçbir kaynak inmezse -1. */
    public static synchronized int update(Context ctx) {
        Set<String> downloaded = new HashSet<>();
        int ok = 0;
        for (String src : SOURCES) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(src).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "Kalkan/1.0");
                if (c.getResponseCode() != 200) continue;
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                    parse(r, downloaded);
                }
                ok++;
            } catch (IOException ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
        }
        if (ok == 0 || downloaded.isEmpty()) return -1;

        File tmp = new File(ctx.getFilesDir(), FILE_NAME + ".tmp");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            for (String d : downloaded) {
                w.write(d);
                w.write('\n');
            }
        } catch (IOException e) {
            return -1;
        }
        File dst = new File(ctx.getFilesDir(), FILE_NAME);
        if (!tmp.renameTo(dst)) return -1;
        load(ctx);
        return size();
    }

    /** hosts biçimini ("0.0.0.0 alan.adi") veya düz alan adı satırlarını okur. */
    static void parse(BufferedReader r, Set<String> out) throws IOException {
        String line;
        while ((line = r.readLine()) != null) {
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split("\\s+");
            String d = parts.length >= 2 && looksLikeIp(parts[0]) ? parts[1] : parts[0];
            d = d.toLowerCase().trim();
            if (d.endsWith(".")) d = d.substring(0, d.length() - 1);
            if (d.isEmpty() || d.equals("localhost") || d.indexOf('.') < 0 || looksLikeIp(d)) continue;
            out.add(d);
        }
    }

    private static boolean looksLikeIp(String s) {
        return s.matches("[0-9.]+") || s.contains(":");
    }
}
