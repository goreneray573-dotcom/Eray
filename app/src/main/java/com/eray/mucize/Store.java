package com.eray.mucize;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Bütün veri uygulamanın kendi klasöründe, atomik yazılan dosyalarda durur. */
final class Store {
    static final String STATE = "durum.json", ALARMS = "alarm.json", WIDGET = "widget.json", PENDING = "bekleyen.json";
    private static final Object LOCK = new Object();

    static String read(Context c, String name) {
        synchronized (LOCK) {
            try { return new String(new AtomicFile(new File(c.getFilesDir(), name)).readFully(), StandardCharsets.UTF_8); }
            catch (Exception e) { return null; }
        }
    }

    static boolean write(Context c, String name, String text) {
        synchronized (LOCK) {
            AtomicFile f = new AtomicFile(new File(c.getFilesDir(), name));
            FileOutputStream o = null;
            try { o = f.startWrite(); o.write(text.getBytes(StandardCharsets.UTF_8)); f.finishWrite(o); return true; }
            catch (Exception e) { if (o != null) f.failWrite(o); return false; }
        }
    }

    static String drain(Context c) {
        synchronized (LOCK) {
            String s = read(c, PENDING);
            if (s != null) new AtomicFile(new File(c.getFilesDir(), PENDING)).delete();
            return s == null ? "[]" : s;
        }
    }

    static JSONObject widget(Context c) {
        try { return new JSONObject(read(c, WIDGET)); } catch (Exception e) { return new JSONObject(); }
    }

    static String today(JSONObject w) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(System.currentTimeMillis() - w.optInt("cut") * 3600000L));
    }

    static JSONObject item(JSONObject w, String day, String id) {
        JSONObject days = w.optJSONObject("days");
        JSONArray a = days == null ? null : days.optJSONArray(day);
        for (int i = 0; a != null && i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("i"))) return a.optJSONObject(i);
        return null;
    }

    /** Bildirimden ya da widget'tan işaretleme: uygulama açılınca asıl kayda işlenir. */
    static void mark(Context c, String id, String day) {
        synchronized (LOCK) {
            try {
                JSONObject w = widget(c), it = item(w, day, id);
                if (it != null && it.optInt("x") == 1) return;
                String s = read(c, PENDING);
                JSONArray p = s == null ? new JSONArray() : new JSONArray(s);
                p.put(new JSONObject().put("id", id).put("d", day).put("at", System.currentTimeMillis()));
                write(c, PENDING, p.toString());
                if (it != null) {
                    int n = it.optInt("n") + 1;
                    it.put("n", n);
                    if (n >= it.optInt("g", 1)) it.put("x", 1);
                    write(c, WIDGET, w.toString());
                }
            } catch (Exception ignored) { }
        }
    }
}
