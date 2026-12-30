package com.eray.mucize;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;

/** Listedeki en yakın hatırlatmayı kurar; çalınca gösterir ve sıradakini kurar. */
public class Alarms extends BroadcastReceiver {
    static final String FIRE = "com.eray.mucize.CAL", DONE = "com.eray.mucize.YAPTIM", TICK = "com.eray.mucize.ISARETLE";

    @Override public void onReceive(Context c, Intent in) {
        String a = in.getAction() == null ? "" : in.getAction();
        if (a.equals(DONE) || a.equals(TICK)) {
            Store.mark(c, in.getStringExtra("id"), in.getStringExtra("d"));
            if (a.equals(DONE)) c.getSystemService(NotificationManager.class).cancel(in.getIntExtra("nid", 0));
        } else fire(c);
        Widget.refresh(c);
    }

    static JSONArray list(Context c) { try { return new JSONArray(Store.read(c, Store.ALARMS)); } catch (Exception e) { return new JSONArray(); } }

    static void fire(Context c) {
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
        }
        Store.write(c, Store.ALARMS, rest.toString());
        next(c, rest);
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

    static void show(Context c, JSONObject o) {
        channels(c);
        boolean task = "task".equals(o.optString("k"));
        String id = o.optString("id"), d = o.optString("d");
        int nid = task ? (id + d).hashCode() : id.hashCode();
        PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, task ? "gorev" : "gun").setSmallIcon(R.drawable.ic_stat).setColor(0xFF2148B8)
                .setContentTitle(o.optString("t")).setContentText(o.optString("b")).setStyle(new Notification.BigTextStyle().bigText(o.optString("b")))
                .setAutoCancel(true).setContentIntent(open).setShowWhen(true);
        if (task) {
            Intent in = new Intent(c, Alarms.class).setAction(DONE).setData(Uri.parse("mucize:" + id + "/" + d)).putExtra("id", id).putExtra("d", d).putExtra("nid", nid);
            b.addAction(new Notification.Action.Builder(null, o.optInt("g") == 1 ? "Bir tane yaptım" : "Yaptım",
                    PendingIntent.getBroadcast(c, 3, in, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
        }
        c.getSystemService(NotificationManager.class).notify(nid, b.build());
    }
}
