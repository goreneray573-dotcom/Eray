package com.eray.mucize;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;

/** Ana ekran widget'ı: bugünün çinisi ve dokununca işaretlenen sıradaki görevler. */
public class Widget extends AppWidgetProvider {
    private static final int[] ROW = {R.id.r0, R.id.r1, R.id.r2}, TICK = {R.id.t0, R.id.t1, R.id.t2}, TEXT = {R.id.x0, R.id.x1, R.id.x2};

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { refresh(c); }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, Widget.class));
        if (ids.length > 0) m.updateAppWidget(ids, build(c));
    }

    private static RemoteViews build(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        JSONObject w = Store.widget(c), days = w.optJSONObject("days");
        String today = Store.today(w);
        JSONArray l = days == null ? null : days.optJSONArray(today);
        int n = l == null ? 0 : l.length(), done = 0;
        for (int i = 0; i < n; i++) if (l.optJSONObject(i).optInt("x") == 1) done++;
        v.setImageViewBitmap(R.id.tile, tile(l, n, done));
        v.setTextViewText(R.id.head, n == 0 ? "Bugün boş" : done == n ? "Çini tamam!" : done + " / " + n + " yaprak");
        PendingIntent open = PendingIntent.getActivity(c, 4, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.root, open);
        int k = 0;
        for (int i = 0; i < n && k < 3; i++) {
            JSONObject o = l.optJSONObject(i);
            if (o.optInt("x") == 1) continue;
            String id = o.optString("i"), t = o.optString("e") + " " + o.optString("t");
            if (o.optInt("g", 1) > 1) t += " " + o.optInt("n") + "/" + o.optInt("g");
            v.setViewVisibility(ROW[k], View.VISIBLE);
            v.setTextViewText(TEXT[k], t);
            v.setImageViewBitmap(TICK[k], star(color(o)));
            Intent in = new Intent(c, Alarms.class).setAction(Alarms.TICK).setData(Uri.parse("mucize:w/" + id + "/" + today)).putExtra("id", id).putExtra("d", today);
            v.setOnClickPendingIntent(ROW[k], PendingIntent.getBroadcast(c, 5, in, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            k++;
        }
        for (int i = k; i < 3; i++) v.setViewVisibility(ROW[i], View.GONE);
        v.setViewVisibility(R.id.none, k == 0 ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.none, n == 0 ? "Dokun, ilk yaprağı ekle." : "Bugünlük bu kadar, eline sağlık.");
        return v;
    }

    private static int color(JSONObject o) { try { return Color.parseColor(o.optString("c")); } catch (Exception e) { return 0xFF2148B8; } }

    private static Path starPath(float cx, float cy, float r) {
        Path p = new Path();
        for (int i = 0; i < 16; i++) { double a = Math.PI * i / 8; float q = i % 2 == 0 ? r : r * .7654f, x = cx + (float) Math.sin(a) * q, y = cy - (float) Math.cos(a) * q; if (i == 0) p.moveTo(x, y); else p.lineTo(x, y); }
        p.close(); return p;
    }

    private static Bitmap star(int col) {
        Bitmap b = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888); Canvas g = new Canvas(b); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); Path s = starPath(36, 36, 31);
        p.setColor(Color.WHITE); g.drawPath(s, p); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6); p.setColor(col); g.drawPath(s, p); return b;
    }

    private static Path petal(float r0, float r1, float w) {
        Path p = new Path(); float L = r1 - r0;
        p.moveTo(0, -r0); p.cubicTo(w * 1.2f, -(r0 + L * .25f), w * 1.05f, -(r0 + L * .7f), 0, -r1); p.cubicTo(-w * 1.05f, -(r0 + L * .7f), -w * 1.2f, -(r0 + L * .25f), 0, -r0); p.close(); return p;
    }

    private static Bitmap tile(JSONArray l, int n, int done) {
        final int S = 320; Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888); Canvas g = new Canvas(b); g.scale(S / 100f, S / 100f); g.translate(50, 50);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG); s.setStyle(Paint.Style.STROKE); s.setStrokeWidth(1.1f);
        boolean full = n > 0 && done == n; int line = full ? 0xFF13235E : 0xFF9FB0D4; s.setColor(line);
        g.drawColor(0xFFFCFDFF);
        for (int i = 0; i < 4; i++) {
            g.save(); g.rotate(i * 90); g.translate(50, 50);
            for (int k = 0; k < 8; k++) { g.save(); g.rotate(k * 45 + 22.5f); Path q = petal(6, 22, 5); if (full) { f.setColor(0xFF13A3B0); g.drawPath(q, f); } g.drawPath(q, s); g.restore(); }
            f.setColor(full ? 0xFFF2B430 : 0xFFFCFDFF); g.drawCircle(0, 0, 7.5f, f); g.drawCircle(0, 0, 7.5f, s); g.restore();
        }
        int m = Math.max(n, 1), show = n == 0 ? 8 : n; float w = Math.min(15, (float) Math.PI * 54 / Math.max(show, 5) * .82f); Path pt = petal(11, 43, w), in = petal(20, 35, w * .42f);
        for (int i = 0; i < show; i++) {
            g.save(); g.rotate(i * 360f / show); f.setColor(Color.WHITE); boolean x = n > 0 && l.optJSONObject(i % m).optInt("x") == 1;
            if (x) f.setColor(color(l.optJSONObject(i))); g.drawPath(pt, f);
            if (x) { f.setColor(0xD9FFFFFF); g.drawPath(in, f); s.setColor(0xFF13235E); }
            g.drawPath(pt, s); s.setColor(line); g.restore();
        }
        Path c = starPath(0, 0, 12); f.setColor(full ? 0xFFF2B430 : Color.WHITE); g.drawPath(c, f); g.drawPath(c, s);
        return b;
    }
}
