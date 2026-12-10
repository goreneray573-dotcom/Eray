package com.kalkan.guard;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

public class MainActivity extends Activity {

    private static final int REQ_VPN = 1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status, stats, listInfo, recentView;
    private Button toggle, update, battery;

    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Blocklist.load(this);

        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = text("Kalkan", 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);
        root.addView(text("İnternetten gelen zararlı yazılım ve oltalama sitelerini engeller.", 15));

        status = text("", 20);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setPadding(0, dp(24), 0, dp(8));
        root.addView(status);

        toggle = new Button(this);
        toggle.setOnClickListener(v -> onToggle());
        root.addView(toggle);

        battery = new Button(this);
        battery.setText("Arka planda kapanmasın (pil kısıtlamasını kaldır)");
        battery.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        });
        root.addView(battery);

        stats = text("", 15);
        stats.setPadding(0, dp(16), 0, 0);
        root.addView(stats);

        listInfo = text("", 14);
        listInfo.setPadding(0, dp(16), 0, dp(4));
        root.addView(listInfo);

        update = new Button(this);
        update.setText("Listeyi şimdi güncelle");
        update.setOnClickListener(v -> onUpdate());
        root.addView(update);

        TextView recentTitle = text("Son engellenenler", 16);
        recentTitle.setTypeface(Typeface.DEFAULT_BOLD);
        recentTitle.setPadding(0, dp(24), 0, dp(4));
        root.addView(recentTitle);

        recentView = text("", 14);
        root.addView(recentView);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresher);
    }

    private void onToggle() {
        if (GuardVpnService.running) {
            startService(new Intent(this, GuardVpnService.class).setAction(GuardVpnService.ACTION_STOP));
            handler.postDelayed(this::refresh, 300);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        }
        Intent consent = VpnService.prepare(this);
        if (consent != null) {
            startActivityForResult(consent, REQ_VPN);
        } else {
            onActivityResult(REQ_VPN, RESULT_OK, null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VPN && resultCode == RESULT_OK) {
            startForegroundService(new Intent(this, GuardVpnService.class).setAction(GuardVpnService.ACTION_START));
            handler.postDelayed(this::refresh, 500);
        }
    }

    private void onUpdate() {
        update.setEnabled(false);
        update.setText("Güncelleniyor…");
        new Thread(() -> {
            int n = Blocklist.update(getApplicationContext());
            handler.post(() -> {
                update.setEnabled(true);
                update.setText(n < 0 ? "Güncellenemedi, tekrar dene" : "Listeyi şimdi güncelle");
                refresh();
            });
        }).start();
    }

    private void refresh() {
        boolean on = GuardVpnService.running;
        PowerManager pm = getSystemService(PowerManager.class);
        battery.setVisibility(pm.isIgnoringBatteryOptimizations(getPackageName())
                ? android.view.View.GONE : android.view.View.VISIBLE);
        status.setText(on ? "Koruma AÇIK" : "Koruma KAPALI");
        status.setTextColor(on ? Color.rgb(0x1B, 0x7F, 0x3B) : Color.rgb(0xB3, 0x26, 0x1E));
        toggle.setText(on ? "Korumayı kapat" : "Korumayı aç");

        stats.setText("Kontrol edilen istek: " + GuardVpnService.queries.get()
                + "\nEngellenen: " + GuardVpnService.blocked.get());

        String when = Blocklist.lastUpdated == 0 ? "henüz indirilmedi"
                : DateFormat.getDateTimeInstance().format(new Date(Blocklist.lastUpdated));
        listInfo.setText("Listedeki zararlı alan adı: " + Blocklist.size() + "\nSon güncelleme: " + when);

        List<String> recent = GuardVpnService.recentBlocked();
        recentView.setText(recent.isEmpty() ? "Henüz yok." : String.join("\n", recent));
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setGravity(Gravity.START);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
