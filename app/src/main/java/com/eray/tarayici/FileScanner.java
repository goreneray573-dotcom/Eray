package com.eray.tarayici;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Depolamadaki dosyaları tarar. */
public class FileScanner {
    public interface Progress { void update(int files, String path); boolean cancelled(); }

    private static final long MAX_HASH = 60L * 1024 * 1024;
    private static final Set<String> DOC_EXT = new HashSet<>(Arrays.asList(
            "pdf", "doc", "docx", "xls", "xlsx", "jpg", "jpeg", "png", "mp4", "mp3", "txt", "zip"));
    private static final Set<String> EXEC_EXT = new HashSet<>(Arrays.asList(
            "apk", "exe", "scr", "bat", "cmd", "vbs", "js", "jar", "msi", "ps1", "com", "pif"));
    private static final Set<String> WIN_EXEC = new HashSet<>(Arrays.asList(
            "exe", "scr", "bat", "cmd", "vbs", "msi", "ps1", "pif", "com"));

    // EICAR test dizesi parça parça kurulur ki uygulamanın kendisi virüs sanılmasın.
    private static final byte[] EICAR_HEAD = new StringBuilder("X5O!P%@AP[4\\PZX54(P^)7CC)7}$")
            .append("EICAR-STANDARD-").append("ANTIVIRUS-").toString().getBytes(StandardCharsets.US_ASCII);

    private final Context ctx;
    private final SignatureDb db;
    public int scannedFiles = 0;

    public FileScanner(Context ctx, SignatureDb db) {
        this.ctx = ctx;
        this.db = db;
    }

    public List<Finding> scan(File root, Progress p) {
        List<Finding> out = new ArrayList<>();
        Deque<File> stack = new ArrayDeque<>();
        stack.push(root);
        String skip1 = new File(root, "Android/data").getAbsolutePath();
        String skip2 = new File(root, "Android/obb").getAbsolutePath();
        while (!stack.isEmpty() && !p.cancelled()) {
            File dir = stack.pop();
            File[] list = dir.listFiles();
            if (list == null) continue;
            for (File f : list) {
                if (p.cancelled()) break;
                String abs = f.getAbsolutePath();
                if (f.isDirectory()) {
                    if (!abs.equals(skip1) && !abs.equals(skip2)) stack.push(f);
                    continue;
                }
                scannedFiles++;
                if (scannedFiles % 25 == 0) p.update(scannedFiles, abs);
                Finding fd = check(f);
                if (fd != null) out.add(fd);
            }
        }
        p.update(scannedFiles, "");
        out.sort((a, b) -> b.level - a.level);
        return out;
    }

    private Finding check(File f) {
        String name = f.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        String ext = extOf(lower);
        long len = f.length();

        // 1) İmza (SHA-256) eşleşmesi
        if (len > 0 && len <= MAX_HASH) {
            String h = SignatureDb.sha256(f);
            if (db.contains(h)) {
                return new Finding(Finding.TEHLIKE, name,
                        "BİLİNEN ZARARLI YAZILIM İMZASI EŞLEŞTİ\n" + f.getAbsolutePath() + "\nSHA-256: " + h,
                        null, f.getAbsolutePath());
            }
        }
        // 2) EICAR test dosyası (sonunda farklı satır sonları olsa bile)
        if (len >= EICAR_HEAD.length && len <= 128 && startsWith(f, EICAR_HEAD)) {
            return new Finding(Finding.TEHLIKE, name,
                    "EICAR antivirüs test dosyası (zararsız deneme virüsü)\n" + f.getAbsolutePath(),
                    null, f.getAbsolutePath());
        }

        List<String> reasons = new ArrayList<>();
        int level = Finding.TEMIZ;

        // 3) Çift uzantı: fatura.pdf.apk gibi
        String base = lower.substring(0, Math.max(0, lower.length() - ext.length() - 1));
        String innerExt = extOf(base);
        if (EXEC_EXT.contains(ext) && DOC_EXT.contains(innerExt)) {
            reasons.add("Çift uzantı (." + innerExt + "." + ext + "): belge gibi görünen program — sık kullanılan bir tuzak");
            level = Finding.TEHLIKE;
        }

        // 4) APK dosyaları: izinlerini incele
        if ("apk".equals(ext)) {
            Risk r = apkRisk(f);
            if (r == null) {
                reasons.add("APK dosyası (okunamadı/bozuk)");
                level = Math.max(level, Finding.DIKKAT);
            } else {
                reasons.addAll(r.reasons);
                boolean strong = !r.accessibilityServices.isEmpty() || !r.adminReceivers.isEmpty();
                if (r.score >= 7 && strong) level = Math.max(level, Finding.TEHLIKE);
                else if (r.score >= 5) level = Math.max(level, Finding.DIKKAT);
                else if (level == Finding.TEMIZ) reasons.add("APK dosyası — belirgin risk görülmedi");
            }
        } else if (WIN_EXEC.contains(ext) && level == Finding.TEMIZ) {
            reasons.add("Windows programı/betiği (telefonda çalışmaz, bilgisayara aktarırsanız dikkat)");
            level = Finding.DIKKAT;
        }

        if (reasons.isEmpty()) return null;
        StringBuilder d = new StringBuilder(f.getAbsolutePath());
        for (String s : reasons) d.append("\n• ").append(s);
        return new Finding(level, name, d.toString(), null, f.getAbsolutePath());
    }

    @SuppressWarnings("deprecation")
    private Risk apkRisk(File f) {
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(f.getAbsolutePath(),
                    PackageManager.GET_PERMISSIONS | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS);
            if (pi == null) return null;
            Risk r = Risk.ofPackage(pi);
            r.reasons.add(0, "Paket: " + pi.packageName);
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean startsWith(File f, byte[] head) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[head.length];
            int off = 0, r;
            while (off < b.length && (r = in.read(b, off, b.length - off)) > 0) off += r;
            return off == b.length && Arrays.equals(b, head);
        } catch (Exception e) {
            return false;
        }
    }

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(i + 1) : "";
    }
}
