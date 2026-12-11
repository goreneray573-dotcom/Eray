package com.eray.tarayici;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Yüklü uygulamaları tarar. */
public class AppScanner {
    public interface Progress { void update(int done, int total, String name); boolean cancelled(); }

    private static final Set<String> TRUSTED_STORES = new HashSet<>(Arrays.asList(
            "com.android.vending",               // Google Play
            "com.sec.android.app.samsungapps",   // Galaxy Store
            "com.huawei.appmarket",              // AppGallery
            "com.xiaomi.market", "com.xiaomi.mipicks",
            "com.heytap.market", "com.oppo.market",
            "com.bbk.appstore",                  // vivo
            "com.amazon.venezia"
    ));
    private static final long MAX_HASH = 80L * 1024 * 1024;

    private final Context ctx;
    private final SignatureDb db;

    public AppScanner(Context ctx, SignatureDb db) {
        this.ctx = ctx;
        this.db = db;
    }

    @SuppressWarnings("deprecation")
    public List<Finding> scan(boolean includeSystem, Progress p) {
        PackageManager pm = ctx.getPackageManager();
        int flags = PackageManager.GET_PERMISSIONS | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS;
        List<PackageInfo> all;
        try {
            all = pm.getInstalledPackages(flags);
        } catch (RuntimeException e) {
            // Çok fazla uygulamada Binder sınırı aşılabilir: bileşensiz tekrar dene, sonra tek tek al.
            all = new ArrayList<>();
            for (PackageInfo light : pm.getInstalledPackages(0)) {
                try { all.add(pm.getPackageInfo(light.packageName, flags)); }
                catch (Exception ex) { all.add(light); }
            }
        }

        String enabledA11y = Settings.Secure.getString(ctx.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabledA11y == null) enabledA11y = "";
        DevicePolicyManager dpm = (DevicePolicyManager) ctx.getSystemService(Context.DEVICE_POLICY_SERVICE);

        List<Finding> out = new ArrayList<>();
        int i = 0;
        for (PackageInfo pi : all) {
            if (p.cancelled()) break;
            i++;
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null || pi.packageName.equals(ctx.getPackageName())) continue;
            boolean system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            if (system && !includeSystem) continue;

            String label = String.valueOf(pm.getApplicationLabel(ai));
            p.update(i, all.size(), label);

            Risk r = Risk.ofPackage(pi);

            // Etkin erişilebilirlik / etkin cihaz yöneticisi = gerçekten çalışan yetki
            boolean a11yOn = !r.accessibilityServices.isEmpty()
                    && enabledA11y.contains(pi.packageName + "/");
            if (a11yOn) r.add(3, "Erişilebilirlik hizmeti ŞU AN AÇIK");
            if (dpm != null) {
                for (String rc : r.adminReceivers) {
                    try {
                        if (dpm.isAdminActive(new ComponentName(pi.packageName, rc))) {
                            r.add(3, "Cihaz yöneticisi ŞU AN ETKİN");
                            break;
                        }
                    } catch (Exception ignored) { }
                }
            }

            // Kaynak: sistem / önceden yüklü / mağaza => güvenilir. Sadece paket yükleyiciyle
            // (dosyadan, tarayıcıdan, mesajdan) kurulanlar "mağaza dışı" sayılır.
            Source src = sourceOf(pm, pi.packageName, ai, system);

            boolean hashHit = false;
            if (ai.sourceDir != null) {
                File apk = new File(ai.sourceDir);
                if (apk.length() <= MAX_HASH && db.contains(SignatureDb.sha256(apk))) hashHit = true;
            }

            int level;
            if (hashHit) {
                level = Finding.TEHLIKE;
                r.reasons.add(0, "BİLİNEN ZARARLI YAZILIM İMZASI EŞLEŞTİ");
            } else if (src.trusted) {
                // Telefonla gelen ve mağazadan kurulan uygulamalar (Samsung, WhatsApp, Facebook...)
                // çok izin ister; bu normaldir. Bunlar yalnızca imza eşleşirse işaretlenir.
                continue;
            } else {
                r.add(2, "Mağaza dışından yüklenmiş" + (src.name == null ? "" : " (" + src.name + ")"));
                if (pm.getLaunchIntentForPackage(pi.packageName) == null && r.score > 2)
                    r.add(2, "Ana ekranda simgesi yok (gizlenmiş olabilir)");
                boolean strong = a11yOn || r.reasons.toString().contains("ŞU AN ETKİN");
                if (r.score >= 7 && strong) level = Finding.TEHLIKE;
                else if (r.score >= 5) level = Finding.DIKKAT;
                else continue;
            }

            StringBuilder d = new StringBuilder(pi.packageName);
            for (String s : r.reasons) d.append("\n• ").append(s);
            out.add(new Finding(level, label, d.toString(), pi.packageName, null));
        }
        out.sort((a, b) -> b.level - a.level);
        return out;
    }

    static class Source { boolean trusted; String name; }

    @SuppressWarnings("deprecation")
    static Source sourceOf(PackageManager pm, String pkg, ApplicationInfo ai, boolean system) {
        Source s = new Source();
        String installing = null, initiating = null;
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                InstallSourceInfo info = pm.getInstallSourceInfo(pkg);
                installing = info.getInstallingPackageName();
                initiating = info.getInitiatingPackageName();
            } else {
                installing = pm.getInstallerPackageName(pkg);
            }
        } catch (Exception ignored) { }
        s.name = initiating != null ? initiating : installing;

        if (system) { s.trusted = true; return s; }
        if ((installing != null && TRUSTED_STORES.contains(installing))
                || (initiating != null && TRUSTED_STORES.contains(initiating))) { s.trusted = true; return s; }
        // Yükleyici yoksa: telefonla birlikte gelen (Samsung'un kaldırılabilir hazır uygulamaları,
        // operatör uygulamaları) ya da bilgisayardan kurulmuş demektir.
        if (installing == null && initiating == null) { s.trusted = true; return s; }
        // Yükleyici bir sistem uygulaması ama paket yükleyici değilse (Samsung/Google kurulum
        // sihirbazı, Smart Switch, operatör yükleyicisi) => önceden yüklü sayılır.
        String inst = installing != null ? installing : initiating;
        if (!inst.contains("packageinstaller") && isSystemApp(pm, inst)) { s.trusted = true; return s; }
        s.trusted = false;
        return s;
    }

    static boolean isSystemApp(PackageManager pm, String pkg) {
        try {
            ApplicationInfo a = pm.getApplicationInfo(pkg, 0);
            return (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (Exception e) {
            return false;
        }
    }
}
