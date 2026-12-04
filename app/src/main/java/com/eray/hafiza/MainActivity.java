package com.eray.hafiza;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String[] THINK_LABELS = {"Kapalı", "Kısa", "Orta", "Uzun", "Sınırsız"};
    private static final int[] THINK_VALUES = {0, 512, 2048, 8192, -1};

    private static final int REQ_FOLDER = 1, REQ_PERM = 2;
    private static final int C_TEXT = Color.parseColor("#1C1C1E"), C_MUTED = Color.parseColor("#6B6B70"),
            C_BLUE = Color.parseColor("#2F6FEB"), C_RED = Color.parseColor("#E5484D"),
            C_LINE = Color.parseColor("#D8D8DC");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Brain brain;
    private volatile boolean busy;

    private LinearLayout chat, modelPanel;
    private ScrollView chatScroll;
    private Button recBtn, stopBtn, dlBtn;
    private TextView status, modelText;
    private ProgressBar dlBar;
    private final List<Button> quickButtons = new ArrayList<>();
    private final List<Button> thinkButtons = new ArrayList<>();
    private TextView folderLabelInDialog;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            if (RecordService.recording) handler.postDelayed(this, 1000);
        }
    };

    // ---------------- Arayüz ----------------

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        brain = new Brain(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F4F5F7"));
        root.setFitsSystemWindows(true);
        root.setPadding(dp(12), dp(8), dp(12), dp(8));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Hafıza");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(C_TEXT);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button settings = flat("⚙ Ayarlar");
        settings.setOnClickListener(v -> showSettings());
        top.addView(settings);
        root.addView(top);

        // Model indirme paneli
        modelPanel = new LinearLayout(this);
        modelPanel.setOrientation(LinearLayout.VERTICAL);
        modelPanel.setBackground(round(Color.WHITE, 14, C_LINE));
        modelPanel.setPadding(dp(14), dp(10), dp(14), dp(10));
        modelText = new TextView(this);
        modelText.setTextSize(14);
        modelText.setTextColor(C_TEXT);
        modelPanel.addView(modelText);
        dlBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        dlBar.setMax(1000);
        dlBar.setVisibility(View.GONE);
        modelPanel.addView(dlBar);
        dlBtn = new Button(this);
        dlBtn.setAllCaps(false);
        dlBtn.setOnClickListener(v -> download());
        modelPanel.addView(dlBtn);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = dp(8);
        root.addView(modelPanel, mp);

        recBtn = new Button(this);
        recBtn.setAllCaps(false);
        recBtn.setTextSize(18);
        recBtn.setTypeface(Typeface.DEFAULT_BOLD);
        recBtn.setTextColor(Color.WHITE);
        recBtn.setOnClickListener(v -> toggleRecording());
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(60));
        rp.topMargin = dp(8);
        root.addView(recBtn, rp);

        status = new TextView(this);
        status.setTextSize(13);
        status.setTextColor(C_MUTED);
        status.setPadding(dp(4), dp(6), dp(4), dp(2));
        root.addView(status);

        chatScroll = new ScrollView(this);
        chat = new LinearLayout(this);
        chat.setOrientation(LinearLayout.VERTICAL);
        chat.setPadding(0, dp(4), 0, dp(8));
        chatScroll.addView(chat);
        root.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // Düşünme süresi
        LinearLayout thinkRow = new LinearLayout(this);
        thinkRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView tl = new TextView(this);
        tl.setText("Düşünme:");
        tl.setTextColor(C_MUTED);
        tl.setTextSize(13);
        thinkRow.addView(tl);
        HorizontalScrollView ts = new HorizontalScrollView(this);
        ts.setHorizontalScrollBarEnabled(false);
        LinearLayout tbs = new LinearLayout(this);
        for (int i = 0; i < THINK_LABELS.length; i++) {
            final int idx = i;
            Button b = flat(THINK_LABELS[i]);
            b.setTextSize(13);
            b.setOnClickListener(v -> {
                Store.prefs(this).edit().putInt("think", idx).apply();
                paintThink();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(34));
            p.leftMargin = dp(6);
            tbs.addView(b, p);
            thinkButtons.add(b);
        }
        ts.addView(tbs);
        thinkRow.addView(ts);
        root.addView(thinkRow);

        // 10 hazır istek (iki satır, yana kaydırılır)
        HorizontalScrollView qs = new HorizontalScrollView(this);
        qs.setHorizontalScrollBarEnabled(false);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
        rows.addView(r1);
        rows.addView(r2);
        for (int i = 0; i < Brain.QUICK.length; i++) {
            Brain.Quick q = Brain.QUICK[i];
            Button b = flat(q.label);
            b.setBackground(round(Color.WHITE, 18, C_LINE));
            b.setOnClickListener(v -> ask(q));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(42));
            p.rightMargin = dp(6);
            p.topMargin = dp(6);
            (i < 5 ? r1 : r2).addView(b, p);
            quickButtons.add(b);
        }
        qs.addView(rows);
        root.addView(qs);

        stopBtn = new Button(this);
        stopBtn.setAllCaps(false);
        stopBtn.setText("■  Durdur");
        stopBtn.setTextColor(Color.WHITE);
        stopBtn.setBackground(round(C_TEXT, 18, 0));
        stopBtn.setVisibility(View.GONE);
        stopBtn.setOnClickListener(v -> brain.cancel());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(44));
        sp.topMargin = dp(6);
        root.addView(stopBtn, sp);

        setContentView(root);
        paintThink();
        addBubble("Merhaba! Ben tamamen bu cihazda çalışan bir yapay zekâyım; kayıtların hiçbir yere gönderilmez.\n\n" +
                "Kırmızı düğmeye basınca sen durdurana kadar kaydederim. Her 5 dakikalık parça bittiğinde " +
                "sessiz kısımları atlayıp yazıya dökerim. Sonra aşağıdaki 10 istekten birine dokun.", false);

        if (Store.tree(this) == null) showSettings();
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiBus.listener = this::refresh;
        RecordService.transcribeLater(this);
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        UiBus.listener = null;
        handler.removeCallbacks(tick);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Ekran arkaya geçince ve iş yokken modeli bellekten çıkar
        if (level >= TRIM_MEMORY_UI_HIDDEN && !busy) worker.execute(brain::release);
    }

    @Override
    protected void onDestroy() {
        brain.cancel();
        worker.execute(brain::release);
        worker.shutdown();
        super.onDestroy();
    }

    private void refresh() {
        if (RecordService.recording) {
            long s = (System.currentTimeMillis() - RecordService.startedAt) / 1000;
            recBtn.setText(String.format(Locale.US, "■  Kaydı durdur   %02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60));
            recBtn.setBackground(round(C_TEXT, 16, 0));
        } else {
            recBtn.setText("●  Kaydı başlat");
            recBtn.setBackground(round(C_RED, 16, 0));
        }
        String st = RecordService.lastError != null ? RecordService.lastError : RecordService.work;
        if (st == null || st.isEmpty()) st = "Klasör: " + Store.folderLabel(this) + "  ·  " + Device.threads() + " hızlı çekirdek";
        status.setText(st);

        boolean ready = Models.ready(this);
        if (!ready && dlBar.getVisibility() != View.VISIBLE) {
            Models.Llm m = Models.llm(this);
            long mb = (m.approxBytes + Models.WHISPER_BYTES) / (1024 * 1024);
            modelText.setText("Yapay zekâ modellerinin bir kez indirilmesi gerekiyor (≈" + mb + " MB). " +
                    "Wi-Fi önerilir. Sonrasında internet gerekmez.\nSeçili model: " + m.label);
            dlBtn.setText("Modelleri indir");
            dlBtn.setEnabled(true);
        }
        modelPanel.setVisibility(ready ? View.GONE : View.VISIBLE);
    }

    private void paintThink() {
        int sel = Store.prefs(this).getInt("think", 1);
        for (int i = 0; i < thinkButtons.size(); i++) {
            Button b = thinkButtons.get(i);
            boolean on = i == sel;
            b.setBackground(round(on ? C_BLUE : Color.WHITE, 17, on ? 0 : C_LINE));
            b.setTextColor(on ? Color.WHITE : C_TEXT);
        }
    }

    private TextView addBubble(String text, boolean mine) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(16);
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.15f);
        t.setTextColor(mine ? Color.WHITE : C_TEXT);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setBackground(round(mine ? C_BLUE : Color.WHITE, 18, 0));
        t.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.88));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = mine ? Gravity.END : Gravity.START;
        lp.topMargin = dp(6);
        chat.addView(t, lp);
        scrollDown();
        return t;
    }

    private void scrollDown() {
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    // ---------------- Yapay zekâ ----------------

    private void ask(Brain.Quick q) {
        if (busy) return;
        if (!Models.ready(this)) { Toast.makeText(this, "Önce modelleri indirin", Toast.LENGTH_LONG).show(); return; }
        if (Store.tree(this) == null) { showSettings(); return; }
        int think = THINK_VALUES[Store.prefs(this).getInt("think", 1)];

        addBubble(q.label, true);
        TextView thought = addBubble("", false);
        thought.setTextSize(13);
        thought.setTextColor(C_MUTED);
        thought.setTypeface(Typeface.defaultFromStyle(Typeface.ITALIC));
        thought.setBackground(round(Color.parseColor("#ECECF0"), 14, 0));
        thought.setVisibility(View.GONE);
        TextView answer = addBubble("…", false);

        StringBuilder thinkText = new StringBuilder(), ansText = new StringBuilder();
        final boolean[] expanded = {false};
        final int[] thinkTokens = {0};
        final String[] stat = {""};
        thought.setOnClickListener(v -> { expanded[0] = !expanded[0]; });

        Runnable paint = () -> {
            if (thinkText.length() > 0) {
                thought.setVisibility(View.VISIBLE);
                synchronized (thinkText) {
                    thought.setText(expanded[0]
                            ? "💭 " + thinkText.toString().trim() + "\n(gizlemek için dokun)"
                            : "💭 Düşündü: " + thinkTokens[0] + " adım (görmek için dokun)");
                }
            }
            synchronized (ansText) {
                answer.setText(ansText.length() > 0 ? ansText.toString().trim() : stat[0]);
            }
        };
        Runnable painter = new Runnable() {
            @Override public void run() {
                paint.run();
                if (busy) handler.postDelayed(this, 120);  // ekranı en fazla saniyede ~8 kez güncelle
            }
        };

        setBusy(true);
        handler.post(painter);
        Brain.Out out = new Brain.Out() {
            @Override public void status(String s) { stat[0] = s; }
            @Override public boolean piece(String text, boolean thinking) {
                if (thinking) { synchronized (thinkText) { thinkText.append(text); thinkTokens[0]++; } }
                else { synchronized (ansText) { ansText.append(text); } }
                return true;
            }
        };
        worker.execute(() -> {
            String err = null;
            try {
                brain.run(q, think, out);
            } catch (CancellationException e) {
                err = "(durduruldu)";
            } catch (Throwable e) {
                err = "Hata: " + e.getMessage();
            }
            String finalErr = err;
            String time = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US).format(new Date());
            String logged;
            synchronized (ansText) { logged = ansText.toString().trim(); }
            Store.appendLog(this, "[" + time + "] Sen: " + q.label + "\n[" + time + "] Hafıza: "
                    + (logged.isEmpty() && finalErr != null ? finalErr : logged) + "\n\n");
            handler.post(() -> {
                setBusy(false);
                paint.run();
                if (finalErr != null) {
                    synchronized (ansText) {
                        answer.setText(ansText.length() > 0 ? ansText.toString().trim() + "\n\n" + finalErr : finalErr);
                    }
                }
                scrollDown();
            });
        });
    }

    private void setBusy(boolean b) {
        busy = b;
        for (Button q : quickButtons) { q.setEnabled(!b); q.setAlpha(b ? 0.5f : 1f); }
        stopBtn.setVisibility(b ? View.VISIBLE : View.GONE);
        // Uzun düşünmede ekran kapanıp işlem yarıda kalmasın
        if (b) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    // ---------------- Model indirme ----------------

    private void download() {
        dlBtn.setEnabled(false);
        dlBtn.setText("İndiriliyor…");
        dlBar.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> {
            String err = null;
            try {
                Models.downloadMissing(this, (what, done, total) -> handler.post(() -> {
                    dlBar.setProgress(total > 0 ? (int) (done * 1000 / total) : 0);
                    modelText.setText(what + ": " + (done >> 20) + " / " + (total >> 20) + " MB");
                }));
            } catch (Exception e) {
                err = e.getMessage();
            }
            String e2 = err;
            handler.post(() -> {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                dlBar.setVisibility(View.GONE);
                if (e2 != null) {
                    modelText.setText("İndirme yarıda kaldı: " + e2 + "\nTekrar basınca kaldığı yerden devam eder.");
                    dlBtn.setText("Devam et");
                    dlBtn.setEnabled(true);
                } else {
                    Toast.makeText(this, "Modeller hazır", Toast.LENGTH_SHORT).show();
                    RecordService.transcribeLater(this);
                }
                refresh();
            });
        }, "indirme").start();
    }

    // ---------------- Kayıt ----------------

    private void toggleRecording() {
        if (RecordService.recording) {
            startService(new Intent(this, RecordService.class).setAction(RecordService.ACTION_STOP));
            handler.postDelayed(this::refresh, 300);
            return;
        }
        if (Store.tree(this) == null) { showSettings(); return; }
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty()) { requestPermissions(need.toArray(new String[0]), REQ_PERM); return; }
        RecordService.lastError = null;
        startForegroundService(new Intent(this, RecordService.class).setAction(RecordService.ACTION_START));
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 300);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code != REQ_PERM) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) toggleRecording();
        else Toast.makeText(this, "Kayıt için mikrofon izni gerekli", Toast.LENGTH_LONG).show();
    }

    // ---------------- Ayarlar ----------------

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        TextView h1 = new TextView(this);
        h1.setText("Kayıt klasörü");
        h1.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(h1);
        folderLabelInDialog = new TextView(this);
        folderLabelInDialog.setText("Seçili: " + Store.folderLabel(this));
        box.addView(folderLabelInDialog);
        Button folder = new Button(this);
        folder.setAllCaps(false);
        folder.setText("📁 Klasör seç");
        folder.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    | Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(i, REQ_FOLDER);
        });
        box.addView(folder);

        TextView h2 = new TextView(this);
        h2.setText("\nYapay zekâ modeli");
        h2.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(h2);
        long ramGb = Math.round(Device.totalRam(this) / (1024.0 * 1024 * 1024));
        TextView info = new TextView(this);
        info.setText("Bu cihaz: " + ramGb + " GB RAM, " + Runtime.getRuntime().availableProcessors()
                + " çekirdek (" + Device.threads() + " hızlı çekirdek kullanılır)");
        box.addView(info);
        RadioGroup rg = new RadioGroup(this);
        String[] ids = {"auto", Models.SMALL.id, Models.LARGE.id};
        String[] labels = {"Otomatik (cihaza göre)", Models.SMALL.label, Models.LARGE.label};
        String cur = Store.prefs(this).getString("llm", "auto");
        for (int i = 0; i < ids.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(labels[i]);
            rb.setId(View.generateViewId());
            rb.setTag(ids[i]);
            rg.addView(rb);
            if (ids[i].equals(cur)) rg.check(rb.getId());
        }
        box.addView(rg);

        new AlertDialog.Builder(this)
                .setTitle("Ayarlar")
                .setView(box)
                .setPositiveButton("Kaydet", (d, w) -> {
                    View sel = rg.findViewById(rg.getCheckedRadioButtonId());
                    if (sel != null) {
                        String pick = (String) sel.getTag();
                        if (!pick.equals(Store.prefs(this).getString("llm", "auto"))) {
                            Store.prefs(this).edit().putString("llm", pick).apply();
                            worker.execute(brain::release);
                            if (Models.ready(this)) Models.cleanup(this);
                        }
                    }
                    refresh();
                })
                .setNegativeButton("Kapat", null)
                .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_FOLDER || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri tree = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ignored) { }
        Store.prefs(this).edit().putString("tree", tree.toString()).apply();
        if (folderLabelInDialog != null) folderLabelInDialog.setText("Seçili: " + Store.folderLabel(this));
        refresh();
        RecordService.transcribeLater(this);
    }

    // ---------------- Yardımcılar ----------------

    private Button flat(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(C_TEXT);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(14), 0, dp(14), 0);
        return b;
    }

    private GradientDrawable round(int color, int radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
