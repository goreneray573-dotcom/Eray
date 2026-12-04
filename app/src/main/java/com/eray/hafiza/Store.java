package com.eray.hafiza;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Kullanıcının seçtiği klasördeki ses kayıtları, yazı dökümleri ve sohbet günlüğü. */
final class Store {
    static final String PREFS = "hafiza";
    /** Bağlam için en fazla bu kadar karakter gönderilir (yeni kayıtlar önce). */
    private static final int CONTEXT_BUDGET = 3_000_000;

    static final class Entry {
        String id, name;
        Uri uri;
        long time;
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Uri tree(Context c) {
        String s = prefs(c).getString("tree", null);
        return s == null ? null : Uri.parse(s);
    }

    static String folderLabel(Context c) {
        Uri t = tree(c);
        if (t == null) return "Seçilmedi";
        String id = DocumentsContract.getTreeDocumentId(t);
        int i = id.indexOf(':');
        String path = i >= 0 ? id.substring(i + 1) : id;
        return path.isEmpty() ? "Ana depolama" : path;
    }

    static SimpleDateFormat nameFmt() {
        return new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US);
    }

    static long parseTime(String name) {
        if (name == null || !name.startsWith("kayit_") || name.length() < 25) return -1;
        try {
            Date d = nameFmt().parse(name.substring(6, 25));
            return d == null ? -1 : d.getTime();
        } catch (Exception e) {
            return -1;
        }
    }

    static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        Uri tree = tree(c);
        if (tree == null) return out;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree));
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME};
        try (Cursor cur = c.getContentResolver().query(children, cols, null, null, null)) {
            if (cur == null) return out;
            while (cur.moveToNext()) {
                Entry e = new Entry();
                e.id = cur.getString(0);
                e.name = cur.getString(1);
                e.uri = DocumentsContract.buildDocumentUriUsingTree(tree, e.id);
                e.time = parseTime(e.name);
                out.add(e);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static Uri create(Context c, String mime, String name) throws IOException {
        Uri tree = tree(c);
        if (tree == null) throw new IOException("Kayıt klasörü seçilmedi");
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree));
        Uri u = DocumentsContract.createDocument(c.getContentResolver(), parent, mime, name);
        if (u == null) throw new IOException("Dosya oluşturulamadı: " + name);
        return u;
    }

    static void writeText(Context c, String name, String text) throws IOException {
        Uri u = create(c, "text/plain", name);
        try (OutputStream os = c.getContentResolver().openOutputStream(u, "w")) {
            if (os == null) throw new IOException("Yazılamadı: " + name);
            os.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    static String readText(Context c, Uri u) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) return "";
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }

    /** Her konuşma aylık sohbet dosyasına eklenir: sohbet_2026-12.txt */
    static void appendLog(Context c, String text) {
        try {
            String name = "sohbet_" + new SimpleDateFormat("yyyy-MM", Locale.US).format(new Date()) + ".txt";
            Uri target = null;
            for (Entry e : list(c)) if (name.equals(e.name)) { target = e.uri; break; }
            if (target == null) target = create(c, "text/plain", name);
            ContentResolver cr = c.getContentResolver();
            OutputStream os;
            try {
                os = cr.openOutputStream(target, "wa");
            } catch (Exception e) {
                // "wa" desteklemeyen sağlayıcılar için: oku + yeniden yaz
                String old = readText(c, target);
                os = cr.openOutputStream(target, "wt");
                if (os != null) os.write(old.getBytes(StandardCharsets.UTF_8));
            }
            if (os == null) return;
            try (OutputStream o = os) {
                o.write(text.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    /** [from, to) aralığındaki yazı dökümlerini tarih sırasıyla birleştirir. */
    static String buildContext(Context c, long from, long to, boolean onlyLast) {
        List<Entry> txt = new ArrayList<>();
        for (Entry e : list(c)) {
            if (e.time >= 0 && e.name.endsWith(".txt") && e.time >= from && e.time < to) txt.add(e);
        }
        txt.sort((a, b) -> Long.compare(b.time, a.time)); // yeniden eskiye
        if (onlyLast && txt.size() > 1) txt = txt.subList(0, 1);

        SimpleDateFormat show = new SimpleDateFormat("dd.MM.yyyy EEEE HH:mm", new Locale("tr"));
        List<String> blocks = new ArrayList<>();
        int total = 0;
        for (Entry e : txt) {
            String body;
            try { body = readText(c, e.uri).trim(); } catch (IOException ex) { continue; }
            if (body.isEmpty()) continue;
            String block = "### Kayıt: " + show.format(new Date(e.time)) + "\n" + body + "\n\n";
            if (total + block.length() > CONTEXT_BUDGET) break;
            total += block.length();
            blocks.add(block);
        }
        Collections.reverse(blocks); // kronolojik sıra
        StringBuilder sb = new StringBuilder(total);
        for (String b : blocks) sb.append(b);
        return sb.toString();
    }
}
