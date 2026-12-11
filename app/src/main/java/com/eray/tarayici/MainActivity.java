package com.eray.tarayici;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_STORAGE = 1;
    private static final int REQ_IMPORT = 2;
    private static final int BLUE = 0xFF1565C0;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile boolean cancel = false;
    private boolean running = false;
    private int pendingMode = -1; // izin dönüşünde başlatılacak tarama (1 = dosya, 2 = tam)

    private SignatureDb db;
    private TextView subtitle, status;
    private ProgressBar progress;
    private Button btnApps, btnFiles, btnFull, btnCancel;
    private CheckBox cbSystem;
    private final List<Finding> results = new ArrayList<>();
    private ResultAdapter adapter;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 21) getWindow().setStatusBarColor(BLUE);
        db = new SignatureDb(this);
        setContentView(buildUi());
        refreshSubtitle();
    }

    // ---------------------------------------------------------------- Arayüz

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF4F6FA);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(BLUE);
        header.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = new TextView(this);
        title.setText("🛡️ Virüs Tarayıcı");
        title.setTextColor(Color.WHITE);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        subtitle = new TextView(this);
        subtitle.setTextColor(0xCCFFFFFF);
        subtitle.setTextSize(13);
        header.addView(title);
        header.addView(subtitle);
        root.addView(header);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(14), 0);

        btnFull = bigButton("⚡  TAM DERİN TARAMA", BLUE);
        btnFull.setOnClickListener(v -> startFiles(true));
        body.addView(btnFull);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        btnApps = bigButton("📱  Uygulamalar", 0xFF37474F);
        btnFiles = bigButton("📁  Dosyalar", 0xFF37474F);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(52), 1f);
        half.setMargins(0, dp(8), dp(4), 0);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, dp(52), 1f);
        half2.setMargins(dp(4), dp(8), 0, 0);
        row.addView(btnApps, half);
        row.addView(btnFiles, half2);
        btnApps.setOnClickListener(v -> startApps(false));
        btnFiles.setOnClickListener(v -> startFiles(false));
        body.addView(row);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        cbSystem = new CheckBox(this);
        cbSystem.setText("Sistem uygulamalarının imzasını da kontrol et");
        cbSystem.setTextSize(13);
        row2.addView(cbSystem, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button sig = new Button(this);
        sig.setText("İmzalar");
        sig.setAllCaps(false);
        sig.setOnClickListener(v -> signaturesDialog());
        row2.addView(sig);
        body.addView(row2);

        status = new TextView(this);
        status.setText("Derin tarama her dosyayı baştan sona okur ve içini inceler. İnternet gerekmez.");
        status.setTextSize(14);
        status.setTextColor(0xFF263238);
        status.setPadding(0, dp(6), 0, dp(4));
        body.addView(status);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        body.addView(progress);

        btnCancel = new Button(this);
        btnCancel.setText("Durdur");
        btnCancel.setVisibility(View.GONE);
        btnCancel.setOnClickListener(v -> cancel = true);
        body.addView(btnCancel);

        root.addView(body);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setPadding(dp(10), dp(4), dp(10), dp(10));
        list.setClipToPadding(false);
        adapter = new ResultAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> openFinding(results.get(pos)));
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private Button bigButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
        return b;
    }

    private void refreshSubtitle() {
        int extra = db.extraCount();
        subtitle.setText("İmza veritabanı: " + db.size() + " kayıt"
                + (extra > 0 ? " (" + extra + " güncel)" : " — güncellemek için “İmzalar”"));
    }

    private void setRunning(boolean r) {
        running = r;
        if (r) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progress.setVisibility(r ? View.VISIBLE : View.GONE);
        btnCancel.setVisibility(r ? View.VISIBLE : View.GONE);
        btnApps.setEnabled(!r);
        btnFiles.setEnabled(!r);
        btnFull.setEnabled(!r);
        btnApps.setAlpha(r ? .5f : 1f);
        btnFiles.setAlpha(r ? .5f : 1f);
        btnFull.setAlpha(r ? .5f : 1f);
    }

    // ---------------------------------------------------------------- Tarama

    private void startApps(boolean thenNothing) {
        if (running) return;
        results.clear();
        adapter.notifyDataSetChanged();
        runScan(false, true);
    }

    private void startFiles(boolean full) {
        if (running) return;
        if (!hasStorage()) {
            pendingMode = full ? 2 : 1;
            askStorage();
            return;
        }
        results.clear();
        adapter.notifyDataSetChanged();
        runScan(true, full);
    }

    private void runScan(boolean files, boolean apps) {
        cancel = false;
        setRunning(true);
        final boolean sys = cbSystem.isChecked();
        final long t0 = System.currentTimeMillis();
        worker.execute(() -> {
            List<Finding> found = new ArrayList<>();
            int appCount = 0, fileCount = 0;
            long fileBytes = 0;
            if (apps) {
                final int[] total = {0};
                found.addAll(new AppScanner(this, db).scan(sys, new AppScanner.Progress() {
                    public void update(int done, int t, String name) {
                        total[0] = done;
                        ui("Uygulamalar taranıyor (" + done + "/" + t + "): " + name);
                    }
                    public boolean cancelled() { return cancel; }
                }));
                appCount = total[0];
            }
            if (files && !cancel) {
                File root = Environment.getExternalStorageDirectory();
                FileScanner fs = new FileScanner(this, db);
                final long f0 = System.currentTimeMillis();
                found.addAll(fs.scan(root, new FileScanner.Progress() {
                    public void update(int n, long b, String path) {
                        double sec = Math.max(0.5, (System.currentTimeMillis() - f0) / 1000.0);
                        ui("Derin tarama: " + n + " dosya, " + FileScanner.human(b) + " okundu ("
                                + Math.round(b / sec / 1048576) + " MB/sn, "
                                + Runtime.getRuntime().availableProcessors() + " çekirdek)\n"
                                + path.replace(root.getAbsolutePath(), ""));
                    }
                    public boolean cancelled() { return cancel; }
                }));
                fileCount = fs.scannedFiles;
                fileBytes = fs.bytes.get();
            }
            found.sort((a, b) -> b.level - a.level);
            int danger = 0, warn = 0;
            for (Finding f : found) {
                if (f.level == Finding.TEHLIKE) danger++;
                else if (f.level == Finding.DIKKAT) warn++;
            }
            long sec = (System.currentTimeMillis() - t0) / 1000;
            StringBuilder s = new StringBuilder(cancel ? "Durduruldu. " : "Tarama bitti. ");
            if (apps) s.append(appCount).append(" uygulama");
            if (apps && files) s.append(", ");
            if (files) s.append(fileCount).append(" dosya (").append(FileScanner.human(fileBytes)).append(")");
            s.append(" tarandı (").append(sec).append(" sn).\n");
            if (danger == 0 && warn == 0) s.append("✅ Tehdit bulunamadı.");
            else s.append("🔴 ").append(danger).append(" tehlikeli   🟠 ").append(warn).append(" kontrol edilmeli");
            final String msg = s.toString();
            runOnUiThread(() -> {
                results.clear();
                results.addAll(found);
                adapter.notifyDataSetChanged();
                status.setText(msg);
                setRunning(false);
            });
        });
    }

    private long lastUi = 0;
    private void ui(String text) {
        long now = System.currentTimeMillis();
        if (now - lastUi < 120) return;
        lastUi = now;
        runOnUiThread(() -> status.setText(text));
    }

    // ---------------------------------------------------------------- İzinler

    private boolean hasStorage() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void askStorage() {
        if (Build.VERSION.SDK_INT >= 30) {
            new AlertDialog.Builder(this)
                    .setTitle("Dosya erişimi gerekli")
                    .setMessage("Tüm dosyaları tarayabilmek için açılacak ekranda “Tüm dosyalara erişime izin ver” seçeneğini açın, sonra geri dönün.\n\nDosyalarınız hiçbir yere gönderilmez; tarama tamamen telefonda yapılır.")
                    .setPositiveButton("Ayarları aç", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                        }
                    })
                    .setNegativeButton("Vazgeç", (d, w) -> pendingMode = -1)
                    .show();
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingMode > 0 && hasStorage() && !running) {
            boolean full = pendingMode == 2;
            pendingMode = -1;
            startFiles(full);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_STORAGE) {
            if (hasStorage() && pendingMode > 0) {
                boolean full = pendingMode == 2;
                pendingMode = -1;
                startFiles(full);
            } else {
                pendingMode = -1;
                Toast.makeText(this, "İzin verilmedi; dosyalar taranamaz.", Toast.LENGTH_LONG).show();
            }
        }
    }

    // ---------------------------------------------------------------- Sonuçlar

    private void openFinding(Finding f) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(f.title)
                .setMessage(f.detail)
                .setNeutralButton("Kapat", null);
        if (f.pkg != null) {
            b.setPositiveButton("Kaldır", (d, w) -> {
                Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + f.pkg));
                try { startActivity(i); } catch (Exception e) { openAppSettings(f.pkg); }
            });
            b.setNegativeButton("Uygulama ayarları", (d, w) -> openAppSettings(f.pkg));
        } else if (f.path != null) {
            b.setPositiveButton("Dosyayı sil", (d, w) -> confirmDelete(f));
        }
        b.show();
    }

    private void openAppSettings(String pkg) {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)));
    }

    private void confirmDelete(Finding f) {
        new AlertDialog.Builder(this)
                .setTitle("Silinsin mi?")
                .setMessage(f.path + "\n\nBu dosya kalıcı olarak silinecek, geri alınamaz.")
                .setPositiveButton("Sil", (d, w) -> {
                    if (new File(f.path).delete()) {
                        results.remove(f);
                        adapter.notifyDataSetChanged();
                        Toast.makeText(this, "Silindi.", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Silinemedi.", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    // ---------------------------------------------------------------- İmzalar

    private void signaturesDialog() {
        String[] items = {
                "İnternetten güncelle (abuse.ch MalwareBazaar)",
                "Dosyadan içe aktar (.txt / .csv / .zip)",
                "İndirilen imzaları sil"
        };
        new AlertDialog.Builder(this)
                .setTitle("İmza veritabanı (" + db.size() + ")")
                .setItems(items, (d, which) -> {
                    if (which == 0) updateOnline();
                    else if (which == 1) {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("*/*");
                        startActivityForResult(i, REQ_IMPORT);
                    } else {
                        db.clearExtra();
                        refreshSubtitle();
                        Toast.makeText(this, "Ek imzalar silindi.", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void updateOnline() {
        SharedPreferences sp = getSharedPreferences("ayar", MODE_PRIVATE);
        EditText key = new EditText(this);
        key.setHint("Auth-Key");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        key.setText(sp.getString("key", ""));
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(key, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Son 48 saatin zararlı imzaları")
                .setMessage("abuse.ch ücretsiz bir anahtar istiyor: auth.abuse.ch adresinden giriş yapıp “Auth-Key” oluşturun ve buraya yapıştırın. Anahtar yalnızca bu telefonda saklanır.")
                .setView(box)
                .setPositiveButton("İndir", (d, w) -> {
                    String k = key.getText().toString().trim();
                    sp.edit().putString("key", k).apply();
                    status.setText("İmzalar indiriliyor…");
                    progress.setVisibility(View.VISIBLE);
                    worker.execute(() -> {
                        String msg;
                        try {
                            int n = db.downloadMalwareBazaar(k);
                            msg = "İmzalar güncellendi: " + n + " yeni kayıt.";
                        } catch (Exception e) {
                            msg = "Güncelleme başarısız: " + e.getMessage();
                        }
                        final String m = msg;
                        runOnUiThread(() -> {
                            progress.setVisibility(running ? View.VISIBLE : View.GONE);
                            status.setText(m);
                            refreshSubtitle();
                        });
                    });
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        worker.execute(() -> {
            String msg;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                int n = db.importBytes(SignatureDb.readAll(in, 256L * 1024 * 1024));
                msg = n + " yeni imza eklendi.";
            } catch (Exception e) {
                msg = "İçe aktarılamadı: " + e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> {
                status.setText(m);
                refreshSubtitle();
            });
        });
    }

    @Override
    protected void onDestroy() {
        cancel = true;
        worker.shutdownNow();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Liste

    private class ResultAdapter extends BaseAdapter {
        public int getCount() { return results.size(); }
        public Object getItem(int i) { return results.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View convert, ViewGroup parent) {
            Finding f = results.get(pos);
            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.WHITE);
            bg.setCornerRadius(dp(10));
            card.setBackground(bg);
            ListView.LayoutParams lp = new ListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            card.setLayoutParams(lp);

            int color = f.level == Finding.TEHLIKE ? 0xFFD32F2F : f.level == Finding.DIKKAT ? 0xFFF57C00 : 0xFF2E7D32;
            View strip = new View(MainActivity.this);
            GradientDrawable sb = new GradientDrawable();
            sb.setColor(color);
            sb.setCornerRadius(dp(10));
            strip.setBackground(sb);
            card.addView(strip, new LinearLayout.LayoutParams(dp(6), ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout texts = new LinearLayout(MainActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(12), dp(10), dp(12), dp(10));
            TextView t = new TextView(MainActivity.this);
            String tag = f.level == Finding.TEHLIKE ? "TEHLİKELİ" : f.level == Finding.DIKKAT ? "KONTROL EDİN" : "BİLGİ";
            t.setText(tag + " · " + f.title);
            t.setTextColor(color);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setTextSize(15);
            TextView d = new TextView(MainActivity.this);
            d.setText(f.detail);
            d.setTextSize(12);
            d.setTextColor(0xFF455A64);
            d.setMaxLines(5);
            texts.addView(t);
            texts.addView(d);
            card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout wrap = new LinearLayout(MainActivity.this);
            wrap.setPadding(0, dp(4), 0, dp(4));
            wrap.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return wrap;
        }
    }
}
