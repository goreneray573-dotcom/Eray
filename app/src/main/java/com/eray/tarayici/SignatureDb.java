package com.eray.tarayici;

import android.content.Context;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** SHA-256 imza veritabanı: dahili liste + indirilen/içe aktarılan liste. */
public class SignatureDb {
    private static final Pattern HEX64 = Pattern.compile("(?i)(?<![0-9a-f])[0-9a-f]{64}(?![0-9a-f])");
    private static final String EXTRA = "imzalar_ek.txt";

    private final Context ctx;
    private final Set<String> hashes = new HashSet<>();
    private int builtIn;

    public SignatureDb(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        reload();
    }

    public synchronized void reload() {
        hashes.clear();
        try (InputStream in = ctx.getAssets().open("imzalar.txt")) {
            parseInto(in, hashes);
        } catch (IOException ignored) { }
        builtIn = hashes.size();
        File f = new File(ctx.getFilesDir(), EXTRA);
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                parseInto(in, hashes);
            } catch (IOException ignored) { }
        }
    }

    public synchronized int size() { return hashes.size(); }
    public synchronized int extraCount() { return hashes.size() - builtIn; }

    public synchronized boolean contains(String sha256) {
        return sha256 != null && hashes.contains(sha256.toLowerCase());
    }

    private static int parseInto(InputStream in, Set<String> out) throws IOException {
        int n = 0;
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = r.readLine()) != null) {
            if (line.startsWith("#")) continue;
            Matcher m = HEX64.matcher(line);
            while (m.find()) {
                if (out.add(m.group().toLowerCase())) n++;
            }
        }
        return n;
    }

    /** Verilen metin/zip içeriğindeki 64 haneli hash'leri ek listeye ekler. Eklenen sayıyı döner. */
    public synchronized int importBytes(byte[] data) throws IOException {
        if (data.length > 4 && data[0] == 'P' && data[1] == 'K') {
            data = unzipFirst(data);
        }
        Set<String> found = new HashSet<>();
        parseInto(new ByteArrayInputStream(data), found);
        if (found.isEmpty()) throw new IOException("İçerikte SHA-256 imzası bulunamadı.");

        Set<String> existingExtra = new HashSet<>();
        File f = new File(ctx.getFilesDir(), EXTRA);
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) { parseInto(in, existingExtra); }
        }
        int before = existingExtra.size();
        existingExtra.addAll(found);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            for (String h : existingExtra) { w.write(h); w.write('\n'); }
        }
        reload();
        return existingExtra.size() - before;
    }

    public synchronized void clearExtra() {
        new File(ctx.getFilesDir(), EXTRA).delete();
        reload();
    }

    /** abuse.ch MalwareBazaar son 48 saatlik listesini indirir (ücretsiz Auth-Key gerekir). */
    public int downloadMalwareBazaar(String authKey) throws IOException {
        String key = authKey.trim();
        if (key.isEmpty()) throw new IOException("Anahtar boş.");
        URL url = new URL("https://mb-api.abuse.ch/v2/files/exports/" + key + "/recent.csv");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("Auth-Key", key);
        c.setRequestProperty("User-Agent", "VirusTarayici/1.0");
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new IOException("Sunucu yanıtı: HTTP " + code + (code == 401 || code == 403 ? " (anahtar geçersiz)" : ""));
        }
        byte[] body;
        try (InputStream in = c.getInputStream()) { body = readAll(in, 64L * 1024 * 1024); }
        finally { c.disconnect(); }
        return importBytes(body);
    }

    public static byte[] readAll(InputStream in, long max) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int r;
        long total = 0;
        while ((r = in.read(buf)) > 0) {
            total += r;
            if (total > max) throw new IOException("Dosya çok büyük.");
            bo.write(buf, 0, r);
        }
        return bo.toByteArray();
    }

    private static byte[] unzipFirst(byte[] zip) throws IOException {
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (!e.isDirectory()) return readAll(z, 256L * 1024 * 1024);
            }
        }
        throw new IOException("Zip boş.");
    }

    public static String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[1 << 16];
            int r;
            while ((r = in.read(buf)) > 0) md.update(buf, 0, r);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
