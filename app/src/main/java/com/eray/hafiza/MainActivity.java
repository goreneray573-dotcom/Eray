package com.eray.hafiza;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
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
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    /** {buton yazısı, yapay zekâya giden soru, zaman aralığı} */
    private static final String[][] QUICK = {
            {"Bugünü özetle", "Bugünkü kayıtları özetle.", "today"},
            {"Dünü özetle", "Dünkü kayıtları özetle.", "yesterday"},
            {"Bu haftayı özetle", "Bu haftaki kayıtları gün gün özetle.", "week"},
            {"Geçen haftayı özetle", "Geçen haftaki kayıtları gün gün özetle.", "lastweek"},
            {"Bu ayı özetle", "Bu ayki kayıtları haftalara göre özetle.", "month"},
            {"Son 3 ayı özetle", "Son 3 aydaki kayıtları aylara göre özetle; öne çıkan konuları ve değişimleri belirt.", "3months"},
            {"Bu yılı özetle", "Bu yılki kayıtları aylara göre özetle.", "year"},
            {"Son kaydı özetle", "En son ses kaydını özetle.", "last"},
            {"Bugünün yapılacakları", "Bugünkü kayıtlardan bir yapılacaklar listesi çıkar.", "today"},
            {"Bu haftaki sözler ve tarihler", "Bu haftaki kayıtlarda geçen sözleri, randevuları, tarihleri ve önemli rakamları listele.", "week"},
    };

    private static final int REQ_FOLDER = 1, REQ_PERM = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<String[]> history = new ArrayList<>();

    private LinearLayout chat;
    private ScrollView chatScroll;
    private EditText input;
    private Button recBtn;
    private TextView status;
    private TextView pendingFolderLabel;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            if (RecordService.running) handler.postDelayed(this, 1000);
        }
    };

    // ---------- Arayüz ----------

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F4F5F7"));
        root.setFitsSystemWindows(true);
        root.setPadding(dp(12), dp(8), dp(12), dp(8));

        // Başlık
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Hafıza");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#1C1C1E"));
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button settings = flatButton("⚙ Ayarlar");
        settings.setOnClickListener(v -> showSettings());
        top.addView(settings);
        root.addView(top);

        // Kayıt düğmesi
        recBtn = new Button(this);
        recBtn.setAllCaps(false);
        recBtn.setTextSize(18);
        recBtn.setTypeface(Typeface.DEFAULT_BOLD);
        recBtn.setTextColor(Color.WHITE);
        recBtn.setOnClickListener(v -> toggleRecording());
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(64));
        rp.topMargin = dp(8);
        root.addView(recBtn, rp);

        status = new TextView(this);
        status.setTextSize(13);
        status.setTextColor(Color.parseColor("#6B6B70"));
        status.setPadding(dp(4), dp(6), dp(4), dp(2));
        root.addView(status);

        // Sohbet
        chatScroll = new ScrollView(this);
        chat = new LinearLayout(this);
        chat.setOrientation(LinearLayout.VERTICAL);
        chat.setPadding(0, dp(8), 0, dp(8));
        chatScroll.addView(chat);
        root.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // 10 hazır mesaj
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        for (String[] q : QUICK) {
            Button b = flatButton(q[0]);
            b.setBackground(round(Color.WHITE, 18, Color.parseColor("#D8D8DC")));
            b.setOnClickListener(v -> ask(q[0], q[1], q[2]));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(40));
            cp.rightMargin = dp(6);
            chips.addView(b, cp);
        }
        chipsScroll.addView(chips);
        root.addView(chipsScroll);

        // Mesaj kutusu
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, dp(8), 0, 0);
        input = new EditText(this);
        input.setHint("Kayıtların hakkında bir şey sor…");
        input.setTextSize(16);
        input.setMaxLines(4);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setBackground(round(Color.WHITE, 22, Color.parseColor("#D8D8DC")));
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        bottom.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        Button send = new Button(this);
        send.setText("➤");
        send.setTextSize(20);
        send.setTextColor(Color.WHITE);
        send.setBackground(round(Color.parseColor("#2F6FEB"), 24, 0));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(48), dp(48));
        sp.leftMargin = dp(8);
        bottom.addView(send, sp);
        send.setOnClickListener(v -> sendTyped());
        root.addView(bottom);

        setContentView(root);

        addBubble("Merhaba! Kayıt düğmesine bastığında, sen durdurana kadar sesi kaydederim. " +
                "Kayıtlar 30 dakikalık parçalar hâlinde seçtiğin klasöre kaydedilir ve otomatik olarak yazıya dökülür. " +
                "Sonra aşağıdaki hazır mesajlarla ya da kendi sorunla kayıtlarını özetleyebilirim.", false);

        if (Store.tree(this) == null || Gemini.key(this).isEmpty()) showSettings();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Transcriber.listener = this::refresh;
        Transcriber.kick(this);
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Transcriber.listener = null;
        handler.removeCallbacks(tick);
    }

    private void refresh() {
        if (RecordService.running) {
            long s = (System.currentTimeMillis() - RecordService.startedAt) / 1000;
            recBtn.setText(String.format(Locale.US, "■  Kaydı durdur   %02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60));
            recBtn.setBackground(round(Color.parseColor("#1C1C1E"), 16, 0));
        } else {
            recBtn.setText("●  Kaydı başlat");
            recBtn.setBackground(round(Color.parseColor("#E5484D"), 16, 0));
        }
        String st = RecordService.lastError != null ? RecordService.lastError : Transcriber.status;
        if (st == null || st.isEmpty()) st = "Klasör: " + Store.folderLabel(this);
        status.setText(st);
    }

    private TextView addBubble(String text, boolean mine) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(16);
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.15f);
        t.setTextColor(mine ? Color.WHITE : Color.parseColor("#1C1C1E"));
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setBackground(round(mine ? Color.parseColor("#2F6FEB") : Color.WHITE, 18, 0));
        t.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.85));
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

    // ---------- Yapay zekâ ----------

    private void sendTyped() {
        String q = input.getText().toString().trim();
        if (q.isEmpty()) return;
        input.setText("");
        ask(q, q, "all");
    }

    private void ask(String shown, String question, String range) {
        if (Gemini.key(this).isEmpty() || Store.tree(this) == null) { showSettings(); return; }
        addBubble(shown, true);
        TextView answer = addBubble("Düşünüyorum…", false);
        List<String[]> hist = new ArrayList<>(history);
        Context app = getApplicationContext();

        worker.execute(() -> {
            String out;
            try {
                long[] r = range(range);
                String ctx = Store.buildContext(app, r[0], r[1], "last".equals(range));
                if (ctx.isEmpty() && !"all".equals(range)) {
                    out = "Bu dönem için yazıya dökülmüş ses kaydı bulamadım." +
                            (Transcriber.status.isEmpty() ? "" : "\n(" + Transcriber.status + ")");
                } else {
                    out = Gemini.ask(app, ctx, hist, question);
                }
            } catch (Exception e) {
                out = "Hata: " + e.getMessage();
            }
            String time = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US).format(new Date());
            Store.appendLog(app, "[" + time + "] Sen: " + question + "\n[" + time + "] Hafıza: " + out + "\n\n");
            String result = out;
            handler.post(() -> {
                answer.setText(result);
                history.add(new String[]{"user", question});
                history.add(new String[]{"model", result});
                while (history.size() > 12) history.remove(0);
                scrollDown();
            });
        });
    }

    /** Zaman aralığı: {başlangıç, bitiş} milisaniye */
    private static long[] range(String key) {
        Calendar c = Calendar.getInstance(new Locale("tr"));
        long now = System.currentTimeMillis() + 60_000;
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        long today = c.getTimeInMillis();
        long day = 24L * 60 * 60 * 1000;
        switch (key) {
            case "today": return new long[]{today, now};
            case "yesterday": return new long[]{today - day, today};
            case "week": {
                c.setFirstDayOfWeek(Calendar.MONDAY);
                c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
                long w = c.getTimeInMillis();
                if (w > today) w -= 7 * day;
                return new long[]{w, now};
            }
            case "lastweek": {
                c.setFirstDayOfWeek(Calendar.MONDAY);
                c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
                long w = c.getTimeInMillis();
                if (w > today) w -= 7 * day;
                return new long[]{w - 7 * day, w};
            }
            case "month": c.set(Calendar.DAY_OF_MONTH, 1); return new long[]{c.getTimeInMillis(), now};
            case "3months": c.add(Calendar.MONTH, -3); return new long[]{c.getTimeInMillis(), now};
            case "year": c.set(Calendar.DAY_OF_YEAR, 1); return new long[]{c.getTimeInMillis(), now};
            default: return new long[]{0, now}; // "all" ve "last"
        }
    }

    // ---------- Kayıt ----------

    private void toggleRecording() {
        if (RecordService.running) {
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
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), REQ_PERM);
            return;
        }
        RecordService.lastError = null;
        startForegroundService(new Intent(this, RecordService.class));
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 300);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code != REQ_PERM) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            toggleRecording();
        } else {
            Toast.makeText(this, "Kayıt için mikrofon izni gerekli", Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Ayarlar ----------

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        TextView info = new TextView(this);
        info.setText("1) Kayıtların saklanacağı klasörü seç.\n" +
                "2) Gemini API anahtarını yapıştır. Ücretsiz almak için: aistudio.google.com/apikey");
        info.setTextSize(14);
        box.addView(info);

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
        pendingFolderLabel = new TextView(this);
        pendingFolderLabel.setText("Seçili: " + Store.folderLabel(this));
        box.addView(pendingFolderLabel);

        EditText key = new EditText(this);
        key.setHint("Gemini API anahtarı");
        key.setSingleLine(true);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setText(Gemini.key(this));
        box.addView(key);

        EditText model = new EditText(this);
        model.setHint("Model (boş = gemini-flash-latest)");
        model.setSingleLine(true);
        model.setText(Store.prefs(this).getString("model", ""));
        box.addView(model);

        new AlertDialog.Builder(this)
                .setTitle("Ayarlar")
                .setView(box)
                .setPositiveButton("Kaydet", (d, w) -> {
                    Store.prefs(this).edit()
                            .putString("key", key.getText().toString().trim())
                            .putString("model", model.getText().toString().trim())
                            .apply();
                    Transcriber.kick(this);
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
        if (pendingFolderLabel != null) pendingFolderLabel.setText("Seçili: " + Store.folderLabel(this));
        refresh();
        Transcriber.kick(this);
    }

    // ---------- Yardımcılar ----------

    private Button flatButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(Color.parseColor("#1C1C1E"));
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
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
