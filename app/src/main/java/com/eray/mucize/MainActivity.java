package com.eray.mucize;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationManager;
import android.appwidget.AppWidgetManager;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String HOST = "mucize.yerel";
    private WebView web;
    private FrameLayout root;
    private boolean ready;
    private boolean dark;
    private int top, bottom;
    private String export;
    private MediaPlayer player;

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF2148B8);
        web = new WebView(this);
        web.setBackgroundColor(0xFF2148B8);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHapticFeedbackEnabled(false);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        bars(false);
        root.setOnApplyWindowInsetsListener((v, in) -> { insets(in); return in; });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(Math.min(s.getTextZoom(), 125));
        web.addJavascriptInterface(new Bridge(), "N");
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) Log.e("Mucize", m.message() + " @" + m.sourceId() + ":" + m.lineNumber());
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String p = r.getUrl().getPath();
                if (HOST.equals(r.getUrl().getHost()) && p != null) try {
                    String t = p.endsWith(".js") ? "text/javascript" : p.endsWith(".css") ? "text/css" : p.endsWith(".woff2") ? "font/woff2" : "text/html";
                    return new WebResourceResponse(t, t.startsWith("text") ? "utf-8" : null, getAssets().open(p.substring(1)));
                } catch (Exception ignored) { }
                return new WebResourceResponse("text/plain", "utf-8", 404, "Yok", null, new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOST.equals(r.getUrl().getHost()); }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { recreate(); return true; }
        });
        web.loadUrl("https://" + HOST + "/index.html");
        Alarms.channels(this);
    }

    private void insets(WindowInsets in) {
        float d = getResources().getDisplayMetrics().density;
        int ime = 0, t, n;
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bar = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            t = bar.top; n = bar.bottom; ime = in.getInsets(WindowInsets.Type.ime()).bottom;
        } else {
            t = in.getSystemWindowInsetTop(); n = in.getSystemWindowInsetBottom();
            if (n > 130 * d) { ime = n; n = 0; }
        }
        root.setPadding(0, 0, 0, ime);
        top = Math.round(t / d); bottom = ime > 0 ? 0 : Math.round(n / d);
        if (ready) js("setInsets(" + top + "," + bottom + ")");
    }

    private void bars(boolean dk) {
        dark = dk;
        int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!dark && ready) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(f);
    }

    private void js(String s) { web.evaluateJavascript(s, null); }

    @Override protected void onResume() { super.onResume(); web.onResume(); if (ready) js("onResume()"); }
    private boolean night() { return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES; }
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); if (ready) js("onNight()"); }

    @Override protected void onPause() { super.onPause(); Widget.refresh(this); }
    @Override protected void onDestroy() { if (player != null) player.release(); root.removeAllViews(); web.destroy(); super.onDestroy(); }

    @Override public void onBackPressed() {
        if (!ready) { super.onBackPressed(); return; }
        web.evaluateJavascript("onBack()", r -> { if (!"true".equals(r)) moveTaskToBack(true); });
    }

    @Override protected void onActivityResult(int q, int r, Intent i) {
        super.onActivityResult(q, r, i);
        if (r != RESULT_OK || i == null || i.getData() == null) { export = null; return; }
        Uri u = i.getData();
        if (q == 7 && export != null) {
            boolean ok = false;
            try (OutputStream o = getContentResolver().openOutputStream(u, "wt")) { o.write(export.getBytes(StandardCharsets.UTF_8)); ok = true; } catch (Exception e) { Log.e("Mucize", "yedek", e); }
            export = null; js("onExported(" + ok + ")");
        } else if (q == 8) {
            String t = "";
            try (InputStream in = getContentResolver().openInputStream(u)) {
                ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[65536]; int n;
                while ((n = in.read(b)) > 0 && o.size() < 40_000_000) o.write(b, 0, n);
                t = new String(o.toByteArray(), StandardCharsets.UTF_8);
            } catch (Exception e) { Log.e("Mucize", "yedek", e); }
            js("onImport(" + JSONObject.quote(t) + ")");
        }
    }

    private final class Bridge {
        @JavascriptInterface public String load() { return Store.read(MainActivity.this, Store.STATE); }
        @JavascriptInterface public void save(String s) { Store.write(MainActivity.this, Store.STATE, s); }
        @JavascriptInterface public String drain() { return Store.drain(MainActivity.this); }
        @JavascriptInterface public boolean night() { return MainActivity.this.night(); }
        @JavascriptInterface public String ver() { return BuildConfig.VERSION_NAME; }
        @JavascriptInterface public void ready() { runOnUiThread(() -> { ready = true; js("setInsets(" + top + "," + bottom + ")"); MainActivity.this.bars(dark); }); }
        @JavascriptInterface public void bars(boolean dk) { runOnUiThread(() -> MainActivity.this.bars(dk)); }
        @JavascriptInterface public void keepOn(boolean on) { runOnUiThread(() -> { if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }); }
        @JavascriptInterface public void sync(String s) { try { JSONArray a = new JSONArray(s); Store.write(MainActivity.this, Store.ALARMS, s); Alarms.next(MainActivity.this, a); } catch (Exception e) { Log.e("Mucize", "alarm", e); } }
        @JavascriptInterface public void widget(String s) { Store.write(MainActivity.this, Store.WIDGET, s); Widget.refresh(MainActivity.this); }
        @JavascriptInterface public boolean notifOk() { return getSystemService(NotificationManager.class).areNotificationsEnabled(); }
        @JavascriptInterface public void askNotif() { runOnUiThread(() -> { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9); }); }
        @JavascriptInterface public void notifFix() { runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()))); }
        @JavascriptInterface public boolean batOk() { return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }
        @SuppressLint("BatteryLife")
        @JavascriptInterface public void askBat() { runOnUiThread(() -> {
            try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) { } }
        }); }
        @JavascriptInterface public void play(String s) { runOnUiThread(() -> {
            if (player != null) { player.release(); player = null; }
            player = MediaPlayer.create(MainActivity.this, Alarms.sound(s));
            if (player != null) { player.setOnCompletionListener(m -> { m.release(); if (player == m) player = null; }); player.start(); }
        }); }
        @JavascriptInterface public void playSay(String s, String text) { play(s); if (!text.isEmpty()) runOnUiThread(() -> Speaker.say(MainActivity.this, text, s, false, null)); }
        @JavascriptInterface public boolean pinWidget() { AppWidgetManager m = getSystemService(AppWidgetManager.class); return m.isRequestPinAppWidgetSupported() && m.requestPinAppWidget(new ComponentName(MainActivity.this, Widget.class), null, null); }
        @JavascriptInterface public void vib(String k) {
            Vibrator v = getSystemService(Vibrator.class);
            if (v == null || !v.hasVibrator()) return;
            v.vibrate("big".equals(k) ? VibrationEffect.createWaveform(new long[]{0, 25, 70, 25, 70, 60}, new int[]{0, 90, 0, 140, 0, 230}, -1) : VibrationEffect.createOneShot("tap".equals(k) ? 18 : 9, "tap".equals(k) ? 150 : 80));
        }
        @JavascriptInterface public void share(String b64, String text) {
            try (FileOutputStream o = new FileOutputStream(new File(getCacheDir(), "mucize.png"))) { o.write(Base64.decode(b64, Base64.DEFAULT)); } catch (Exception e) { Log.e("Mucize", "paylaş", e); return; }
            Intent i = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, ShareProvider.URI).putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri("", ShareProvider.URI));
            runOnUiThread(() -> startActivity(Intent.createChooser(i, "Çinini paylaş")));
        }
        @JavascriptInterface public void exportFile(String name, String text) { runOnUiThread(() -> { export = text; pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE, name), 7); }); }
        @JavascriptInterface public void importFile() { runOnUiThread(() -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), 8)); }
        private void pick(Intent i, int q) { try { startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), q); } catch (Exception e) { js("onExported(false)"); } }
    }
}
