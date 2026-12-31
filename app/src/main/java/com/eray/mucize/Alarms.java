package com.eray.mucize;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;

/** Listedeki en yakın hatırlatmayı kurar; çalınca gösterir ve sıradakini kurar. */
public class Alarms extends BroadcastReceiver {
    static final String FIRE = "com.eray.mucize.CAL", DONE = "com.eray.mucize.YAPTIM", TICK = "com.eray.mucize.ISARETLE", SNOOZE = "com.eray.mucize.ERTELE";

    @Override public void onReceive(Context c, Intent in) {
        String a = in.getAction() == null ? "" : in.getAction();
        if (a.equals(DONE) || a.equals(TICK)) {
            Store.mark(c, in.getStringExtra("id"), in.getStringExtra("d"));
            if (a.equals(DONE)) c.getSystemService(NotificationManager.class).cancel(in.getIntExtra("nid", 0));
        } else if (a.equals(SNOOZE)) {
            try {
                JSONArray l = list(c);
                l.put(new JSONObject(in.getStringExtra("o")).put("at", System.currentTimeMillis() + 600000L));
                Store.write(c, Store.ALARMS, l.toString());
                next(c, l);
            } catch (Exception ignored) { }
            c.getSystemService(NotificationManager.class).cancel(in.getIntExtra("nid", 0));
        } else {
            JSONObject o = fire(c);
            boolean loud = o != null && o.optInt("l") == 1;
            if (o != null && o.optInt("v") == 1 && c.getSystemService(NotificationManager.class).areNotificationsEnabled() && Speaker.allowed(c, loud)) {
                PendingResult r = goAsync();
                Speaker.say(c, o.optString("t"), o.optString("s"), loud, r::finish);
            }
        }
        Widget.refresh(c);
    }

    static JSONArray list(Context c) { try { return new JSONArray(Store.read(c, Store.ALARMS)); } catch (Exception e) { return new JSONArray(); } }

    /** Çalan trompet varsa onu döndürür. */
    static JSONObject fire(Context c) {
        JSONObject call = null;
        long now = System.currentTimeMillis();
        JSONArray l = list(c), rest = new JSONArray();
        JSONObject w = Store.widget(c);
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null) continue;
            long at = o.optLong("at");
            if (at > now + 1500) { rest.put(o); continue; }
            if (now - at > 3 * 3600000L) continue; // telefon kapalıyken çoktan geçmiş
            JSONObject it = Store.item(w, o.optString("d"), o.optString("id"));
            if (it != null && it.optInt("x") == 1) continue;
            show(c, o);
            if ("tr".equals(o.optString("k"))) call = o;
        }
        Store.write(c, Store.ALARMS, rest.toString());
        next(c, rest);
        return call;
    }

    static void next(Context c, JSONArray l) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, Alarms.class).setAction(FIRE), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long at = Long.MAX_VALUE;
        for (int i = 0; i < l.length(); i++) if (l.optJSONObject(i) != null) at = Math.min(at, l.optJSONObject(i).optLong("at", Long.MAX_VALUE));
        if (at == Long.MAX_VALUE) { am.cancel(pi); return; }
        boolean exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); }
    }

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("gorev", "Görev hatırlatmaları", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel("gun", "Günlük özetler ve mektuplar", NotificationManager.IMPORTANCE_DEFAULT));
    }

    static int sound(String s) {
        switch (s == null ? "" : s) { case "kisa": return R.raw.trompet_kisa; case "kraliyet": return R.raw.trompet_kraliyet; case "zafer": return R.raw.trompet_zafer; default: return R.raw.trompet_hucum; }
    }

    /** Kanalın sesi sonradan değişemez; her ses ve düzey için ayrı kanal, eskiler silinir. */
    private static String trumpet(Context c, String s, boolean loud) {
        String res = c.getResources().getResourceEntryName(sound(s)), id = res + (loud ? "_alarm" : "");
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        for (NotificationChannel x : nm.getNotificationChannels()) if (x.getId().startsWith("trompet") && !x.getId().equals(id)) nm.deleteNotificationChannel(x.getId());
        NotificationChannel ch = new NotificationChannel(id, "Trompet: iş vakti", NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(Uri.parse("android.resource://" + c.getPackageName() + "/raw/" + res), new AudioAttributes.Builder().setUsage(loud ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 180, 90, 180, 90, 420});
        nm.createNotificationChannel(ch);
        return id;
    }

    static void show(Context c, JSONObject o) {
        channels(c);
        boolean task = "task".equals(o.optString("k")), tr = "tr".equals(o.optString("k"));
        String id = o.optString("id"), d = o.optString("d");
        int nid = task ? (id + d).hashCode() : id.hashCode();
        PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, tr ? trumpet(c, o.optString("s"), o.optInt("l") == 1) : task ? "gorev" : "gun").setSmallIcon(R.drawable.ic_stat).setColor(0xFF2148B8)
                .setContentTitle(o.optString("t")).setContentText(o.optString("b")).setStyle(new Notification.BigTextStyle().bigText(o.optString("b")))
                .setAutoCancel(true).setContentIntent(open).setShowWhen(true);
        if (tr) {
            b.setCategory(o.optInt("l") == 1 ? Notification.CATEGORY_ALARM : Notification.CATEGORY_REMINDER);
            b.addAction(new Notification.Action.Builder(null, "Başlıyorum", open).build());
            Intent in = new Intent(c, Alarms.class).setAction(SNOOZE).setData(Uri.parse("mucize:s/" + id)).putExtra("o", o.toString()).putExtra("nid", nid);
            b.addAction(new Notification.Action.Builder(null, "10 dakika sonra", PendingIntent.getBroadcast(c, 6, in, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
        }
        if (task) {
            Intent in = new Intent(c, Alarms.class).setAction(DONE).setData(Uri.parse("mucize:" + id + "/" + d)).putExtra("id", id).putExtra("d", d).putExtra("nid", nid);
            b.addAction(new Notification.Action.Builder(null, o.optInt("g") == 1 ? "Bir tane yaptım" : "Yaptım",
                    PendingIntent.getBroadcast(c, 3, in, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
        }
        c.getSystemService(NotificationManager.class).notify(nid, b.build());
    }
}
