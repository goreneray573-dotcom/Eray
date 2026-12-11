package com.eray.tarayici;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Derin dosya taraması: her dosya baştan sona okunur (SHA-256), gerçek türü
 * içeriğinden belirlenir ve türüne göre içi incelenir. Tüm işlemci çekirdekleri kullanılır.
 */
public class FileScanner {
    public interface Progress { void update(int files, long bytes, String path); boolean cancelled(); }

    private static final File END = new File("\u0000son");
    private static final int BUF = 1 << 20;

    private static final Set<String> MEDIA_DOC_EXT = new HashSet<>(Arrays.asList(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "jpg", "jpeg", "png", "gif",
            "webp", "heic", "bmp", "mp4", "mp3", "m4a", "mov", "3gp", "mkv", "avi", "wav", "ogg", "opus"));
    private static final Set<String> WIN_EXEC = new HashSet<>(Arrays.asList(
            "exe", "scr", "bat", "cmd", "vbs", "msi", "ps1", "pif", "com"));
    private static final Set<String> SCRIPT_EXT = new HashSet<>(Arrays.asList(
            "sh", "rc", "bat", "cmd", "ps1", "vbs", "js", "html", "htm", "txt", "py", "pl"));

    // EICAR test dizesi parça parça kurulur ki uygulamanın kendisi virüs sanılmasın.
    private static final byte[] EICAR = new StringBuilder("X5O!P%@AP[4\\PZX54(P^)7CC)7}$")
            .append("EICAR-STANDARD-").append("ANTIVIRUS-").append("TEST-FILE!$H+H*")
            .toString().getBytes(StandardCharsets.US_ASCII);

    /** Telefonu bozabilecek / verileri silebilecek kabuk komutları. */
    private static final String[][] DANGEROUS_CMDS = {
            {"rm -rf /system", "Sistem dosyalarını silmeye çalışıyor"},
            {"rm -rf /data", "Tüm verileri silmeye çalışıyor"},
            {"rm -rf /sdcard", "Tüm dosyaları silmeye çalışıyor"},
            {"rm -rf /storage", "Tüm dosyaları silmeye çalışıyor"},
            {"rm -rf /*", "Tüm cihazı silmeye çalışıyor"},
            {"of=/dev/block", "Disk bölümlerinin üzerine yazıyor (telefonu açılmaz hâle getirebilir)"},
            {"/dev/block/by-name", "Disk bölümlerine doğrudan erişiyor"},
            {"mkfs.", "Disk biçimlendirme komutu"},
            {"flash_image", "Sistem bölümüne yazma komutu"},
            {"setenforce 0", "Android güvenlik korumasını (SELinux) kapatıyor"},
            {"remount /system", "Sistem bölümünü yazılabilir yapıyor"},
            {"pm uninstall", "Uygulama kaldırma komutu"},
            {"su -c", "Root yetkisiyle komut çalıştırıyor"},
            {":(){ :|:& };:", "Fork bombası (cihazı kilitler)"},
    };
    private static final String[] PDF_KEYS = {"/JavaScript", "/JS", "/Launch", "/EmbeddedFile",
            "/OpenAction", "/RichMedia", "/XFA"};

    private final Context ctx;
    private final SignatureDb db;
    public final AtomicInteger scanned = new AtomicInteger();
    public final AtomicLong bytes = new AtomicLong();
    public int scannedFiles = 0;

    public FileScanner(Context ctx, SignatureDb db) {
        this.ctx = ctx;
        this.db = db;
    }

    // ------------------------------------------------------------ Yürütme

    public List<Finding> scan(File root, Progress p) {
        final List<Finding> out = Collections.synchronizedList(new ArrayList<>());
        final BlockingQueue<File> q = new ArrayBlockingQueue<>(4096);
        int n = Math.max(2, Runtime.getRuntime().availableProcessors());
        Thread[] workers = new Thread[n];
        for (int i = 0; i < n; i++) {
            workers[i] = new Thread(() -> {
                byte[] buf = new byte[BUF];
                while (true) {
                    File f;
                    try { f = q.take(); } catch (InterruptedException e) { return; }
                    if (f == END) return;
                    if (p.cancelled()) continue;
                    try {
                        Finding fd = check(f, buf);
                        if (fd != null) out.add(fd);
                    } catch (Throwable ignored) { }
                    int c = scanned.incrementAndGet();
                    if (c % 20 == 0) p.update(c, bytes.get(), f.getAbsolutePath());
                }
            }, "tarayici-" + i);
            workers[i].start();
        }

        Deque<File> stack = new ArrayDeque<>();
        stack.push(root);
        String skip1 = new File(root, "Android/data").getAbsolutePath();
        String skip2 = new File(root, "Android/obb").getAbsolutePath();
        try {
            while (!stack.isEmpty() && !p.cancelled()) {
                File[] list = stack.pop().listFiles();
                if (list == null) continue;
                for (File f : list) {
                    if (p.cancelled()) break;
                    String abs = f.getAbsolutePath();
                    if (f.isDirectory()) {
                        if (!abs.equals(skip1) && !abs.equals(skip2)) stack.push(f);
                    } else if (f.isFile()) {
                        q.put(f);
                    }
                }
            }
            for (int i = 0; i < n; i++) q.put(END);
            for (Thread t : workers) t.join();
        } catch (InterruptedException ignored) { }

        scannedFiles = scanned.get();
        p.update(scannedFiles, bytes.get(), "");
        List<Finding> res = new ArrayList<>(out);
        res.sort((a, b) -> b.level - a.level);
        return res;
    }

    // ------------------------------------------------------------ Tek dosya

    private static class Report {
        int level = Finding.TEMIZ;
        final List<String> reasons = new ArrayList<>();
        void add(int lvl, String r) { level = Math.max(level, lvl); reasons.add(r); }
    }

    private Finding check(File f, byte[] buf) throws Exception {
        String name = f.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        String ext = extOf(lower);
        long len = f.length();
        Report r = new Report();

        // 1) Dosyayı baştan sona oku: SHA-256 + baş kısım
        byte[] head = new byte[4096];
        int headLen = 0;
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            int rd;
            while ((rd = in.read(buf)) > 0) {
                md.update(buf, 0, rd);
                if (headLen < head.length) {
                    int c = Math.min(rd, head.length - headLen);
                    System.arraycopy(buf, 0, head, headLen, c);
                    headLen += c;
                }
                bytes.addAndGet(rd);
            }
        } catch (Exception e) {
            return null; // okunamayan dosya (izin yok)
        }
        String sha = hex(md.digest());
        if (db.contains(sha)) {
            r.add(Finding.TEHLIKE, "BİLİNEN ZARARLI YAZILIM İMZASI EŞLEŞTİ (SHA-256: " + sha + ")");
        }
        if (headLen >= EICAR.length && indexOf(head, headLen, EICAR, 0) >= 0) {
            r.add(Finding.TEHLIKE, "EICAR antivirüs test dosyası (zararsız deneme virüsü)");
        }

        // 2) Gerçek tür (uzantıya değil içeriğe bakılır)
        String type = sniff(head, headLen);
        boolean isProgram = type.equals("dex") || type.equals("elf") || type.equals("pe");

        // 3) Kılık değiştirmiş program: resim/belge uzantılı ama içi program
        if (MEDIA_DOC_EXT.contains(ext) && isProgram) {
            r.add(Finding.TEHLIKE, "Gizlenmiş program: ." + ext + " gibi görünüyor ama içi " + typeName(type));
        }
        String inner = extOf(lower.substring(0, Math.max(0, lower.length() - ext.length() - 1)));
        if (MEDIA_DOC_EXT.contains(inner) && (ext.equals("apk") || WIN_EXEC.contains(ext))) {
            r.add(Finding.TEHLIKE, "Çift uzantı (." + inner + "." + ext + "): belge gibi görünen program");
        }

        // 4) Türe göre derin inceleme
        switch (type) {
            case "zip": inspectZip(f, ext, r, buf); break;
            case "elf":
                r.add(Finding.DIKKAT, "Android/Linux çalıştırılabilir dosyası (root ve istismar araçları bu türdedir)");
                break;
            case "dex":
                r.add(Finding.DIKKAT, "Tek başına Android kodu (DEX) — uygulamalar bunu gizlice yükleyebilir");
                break;
            case "pe":
                r.add(Finding.DIKKAT, "Windows programı (telefona zarar vermez, bilgisayara aktarmayın)");
                break;
            case "pdf": inspectPdf(f, len, r); break;
            case "ole": inspectOle(f, len, r); break;
            case "jpeg": case "png": case "gif": case "webp": case "bmp": case "heif":
                inspectImage(f, type, r); break;
            case "mp4": inspectMp4(f, len, r); break;
            default: break;
        }

        // 5) Betik / metin dosyalarında telefonu bozan komutlar
        if ((SCRIPT_EXT.contains(ext) || type.equals("script")) && len <= 4L * 1024 * 1024) {
            inspectScript(f, r);
        } else if (WIN_EXEC.contains(ext) && !type.equals("pe")) {
            r.add(Finding.DIKKAT, "Windows betiği/programı (telefonda çalışmaz)");
        }

        if (r.reasons.isEmpty()) return null;
        StringBuilder d = new StringBuilder(f.getAbsolutePath());
        for (String s : r.reasons) d.append("\n• ").append(s);
        return new Finding(r.level, name, d.toString(), null, f.getAbsolutePath());
    }

    // ------------------------------------------------------------ Tür tanıma

    static String sniff(byte[] h, int n) {
        if (n >= 4 && h[0] == 'P' && h[1] == 'K' && (h[2] == 3 || h[2] == 5 || h[2] == 7)) return "zip";
        if (n >= 4 && h[0] == 'd' && h[1] == 'e' && h[2] == 'x' && h[3] == '\n') return "dex";
        if (n >= 4 && h[0] == 0x7F && h[1] == 'E' && h[2] == 'L' && h[3] == 'F') return "elf";
        if (n >= 64 && h[0] == 'M' && h[1] == 'Z') {
            int pe = (h[60] & 0xFF) | (h[61] & 0xFF) << 8 | (h[62] & 0xFF) << 16 | (h[63] & 0xFF) << 24;
            if (pe > 0 && pe + 4 <= n && h[pe] == 'P' && h[pe + 1] == 'E' && h[pe + 2] == 0 && h[pe + 3] == 0) return "pe";
        }
        if (n >= 5 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F') return "pdf";
        if (n >= 8 && (h[0] & 0xFF) == 0xD0 && (h[1] & 0xFF) == 0xCF && (h[2] & 0xFF) == 0x11 && (h[3] & 0xFF) == 0xE0) return "ole";
        if (n >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return "jpeg";
        if (n >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "png";
        if (n >= 4 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8') return "gif";
        if (n >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return "webp";
        if (n >= 14 && h[0] == 'B' && h[1] == 'M') return "bmp";
        if (n >= 12 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') {
            String brand = new String(h, 8, 4, StandardCharsets.US_ASCII);
            if (brand.startsWith("hei") || brand.startsWith("mif") || brand.startsWith("avi")) return "heif";
            return "mp4";
        }
        if (n >= 2 && h[0] == '#' && h[1] == '!') return "script";
        return "?";
    }

    static String typeName(String t) {
        switch (t) {
            case "dex": return "Android kodu (DEX)";
            case "elf": return "Android/Linux programı (ELF)";
            case "pe": return "Windows programı (EXE)";
            default: return t;
        }
    }

    // ------------------------------------------------------------ ZIP / APK

    private void inspectZip(File f, String ext, Report r, byte[] buf) {
        ZipFile z;
        try { z = new ZipFile(f); }
        catch (Exception e) {
            if (ext.equals("apk")) r.add(Finding.DIKKAT, "Bozuk APK (kurulum sırasında sorun çıkarabilir)");
            return;
        }
        try {
            boolean apk = z.getEntry("AndroidManifest.xml") != null && z.getEntry("classes.dex") != null;
            long total = 0;
            int count = 0, nestedPrograms = 0, hiddenPayloads = 0;
            boolean traversal = false, bomb = false, macro = false;
            List<String> payloadNames = new ArrayList<>();

            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                count++;
                String n = e.getName();
                String nl = n.toLowerCase(Locale.ROOT);
                if (n.contains("../") || n.contains("..\\") || n.startsWith("/")) traversal = true;
                long size = e.getSize(), comp = e.getCompressedSize();
                if (size > 0) total += size;
                if (size > 50L * 1024 * 1024 && comp > 0 && size / comp > 500) bomb = true;
                if (nl.endsWith("vbaproject.bin")) macro = true;
                if (e.isDirectory()) continue;

                boolean standardCode = apk && (nl.matches("classes\\d*\\.dex") || (nl.startsWith("lib/") && nl.endsWith(".so")));
                if (standardCode) continue;

                String eext = extOf(nl.substring(nl.lastIndexOf('/') + 1));
                boolean namedProgram = eext.equals("apk") || eext.equals("dex") || eext.equals("jar")
                        || eext.equals("so") || WIN_EXEC.contains(eext);

                // İç dosyanın kendisini de baştan sona oku (ilk 3000 dosya, tanesi en fazla 40 MB)
                if (count <= 3000 && size >= 0 && size <= 40L * 1024 * 1024) {
                    try (InputStream in = z.getInputStream(e)) {
                        MessageDigest md = MessageDigest.getInstance("SHA-256");
                        byte[] h = new byte[64];
                        int hl = 0, rd;
                        while ((rd = in.read(buf)) > 0) {
                            md.update(buf, 0, rd);
                            if (hl < h.length) {
                                int c = Math.min(rd, h.length - hl);
                                System.arraycopy(buf, 0, h, hl, c);
                                hl += c;
                            }
                        }
                        if (db.contains(hex(md.digest()))) {
                            r.add(Finding.TEHLIKE, "İçindeki “" + n + "” bilinen zararlı yazılım imzasıyla eşleşti");
                        }
                        String t = sniff(h, hl);
                        boolean prog = t.equals("dex") || t.equals("elf") || t.equals("pe");
                        if (prog && !namedProgram) {
                            hiddenPayloads++;
                            if (payloadNames.size() < 3) payloadNames.add(n);
                        } else if (namedProgram) {
                            nestedPrograms++;
                            if (payloadNames.size() < 3) payloadNames.add(n);
                        }
                    } catch (Exception ignored) { }
                } else if (namedProgram) {
                    nestedPrograms++;
                }
            }

            if (total > 20L * 1024 * 1024 * 1024 || bomb)
                r.add(Finding.TEHLIKE, "ZIP bombası: açılırsa " + human(total) + " yer kaplar, depolamayı doldurup cihazı kilitleyebilir");
            if (traversal)
                r.add(Finding.TEHLIKE, "Arşiv dışına dosya yazmaya çalışan yol (“../”) — açan uygulamanın dosyalarının üzerine yazabilir");
            if (count > 200000)
                r.add(Finding.DIKKAT, "Arşivde aşırı sayıda dosya (" + count + ") — açarken uygulamayı çökertebilir");
            if (hiddenPayloads > 0)
                r.add(Finding.DIKKAT, "İçinde adı/uzantısı değiştirilmiş gizli program var: " + payloadNames);
            else if (nestedPrograms > 0)
                r.add(apk ? Finding.TEMIZ : Finding.DIKKAT, (apk ? "Uygulamanın içinde ek kod paketi var: "
                        : "Arşivin içinde program var: ") + payloadNames);
            if (macro)
                r.add(Finding.DIKKAT, "Office belgesi makro içeriyor (telefonda çalışmaz, bilgisayarda açarken dikkat)");

            if (apk) {
                Risk risk = apkRisk(f);
                if (risk != null) {
                    boolean strong = !risk.accessibilityServices.isEmpty() || !risk.adminReceivers.isEmpty();
                    int lvl = risk.score >= 7 && strong ? Finding.TEHLIKE : risk.score >= 5 ? Finding.DIKKAT : Finding.TEMIZ;
                    if (lvl > Finding.TEMIZ) {
                        for (String s : risk.reasons) r.add(lvl, s);
                    } else if (r.reasons.isEmpty()) {
                        r.add(Finding.TEMIZ, "Kurulmamış APK dosyası — belirgin risk görülmedi (" + risk.reasons.get(0) + ")");
                    }
                }
            }
        } finally {
            try { z.close(); } catch (Exception ignored) { }
        }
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

    // ------------------------------------------------------------ PDF

    private void inspectPdf(File f, long len, Report r) {
        if (len > 80L * 1024 * 1024) return;
        byte[] data = readFile(f, (int) len);
        if (data == null) return;
        Set<String> found = new HashSet<>();
        searchPdf(data, data.length, found);
        // Sıkıştırılmış akışların içine de bak (zararlı kod genelde orada saklanır)
        byte[] st = "stream".getBytes(StandardCharsets.US_ASCII);
        byte[] es = "endstream".getBytes(StandardCharsets.US_ASCII);
        int pos = 0, streams = 0;
        byte[] out = new byte[4 << 20];
        while (streams < 3000 && (pos = indexOf(data, data.length, st, pos)) >= 0) {
            int s = pos + st.length;
            if (s < data.length && data[s] == '\r') s++;
            if (s < data.length && data[s] == '\n') s++;
            int e = indexOf(data, data.length, es, s);
            if (e < 0) break;
            streams++;
            Inflater inf = new Inflater();
            try {
                inf.setInput(data, s, e - s);
                int n = inf.inflate(out);
                if (n > 0) searchPdf(out, n, found);
            } catch (Exception ignored) {
            } finally { inf.end(); }
            pos = e + es.length;
        }
        boolean js = found.contains("/JavaScript") || found.contains("/JS");
        boolean launch = found.contains("/Launch");
        boolean embed = found.contains("/EmbeddedFile");
        boolean auto = found.contains("/OpenAction");
        if (launch) r.add(Finding.TEHLIKE, "PDF açılınca program çalıştırmaya çalışıyor (/Launch)");
        if (js && auto) r.add(Finding.DIKKAT, "PDF açılır açılmaz JavaScript çalıştırıyor");
        else if (js) r.add(Finding.TEMIZ, "PDF içinde JavaScript var (formlarda normal olabilir)");
        if (embed) r.add(launch || js ? Finding.TEHLIKE : Finding.TEMIZ, "PDF içine gömülü dosya var");
        if (found.contains("/RichMedia") || found.contains("/XFA"))
            r.add(Finding.TEMIZ, "PDF eski özellikler içeriyor (Flash/XFA)");
    }

    private static void searchPdf(byte[] d, int n, Set<String> found) {
        for (String k : PDF_KEYS) {
            if (found.contains(k)) continue;
            byte[] kb = k.getBytes(StandardCharsets.US_ASCII);
            int i = 0;
            while ((i = indexOf(d, n, kb, i)) >= 0) {
                int after = i + kb.length;
                // "/JS" eşleşmesi "/JSomething" olmasın
                if (after >= n || !Character.isLetterOrDigit((char) (d[after] & 0xFF))) { found.add(k); break; }
                i = after;
            }
        }
    }

    // ------------------------------------------------------------ Eski Office (.doc/.xls)

    private void inspectOle(File f, long len, Report r) {
        if (len > 60L * 1024 * 1024) return;
        byte[] d = readFile(f, (int) len);
        if (d == null) return;
        byte[] vba = "_\0V\0B\0A\0_\0P\0R\0O\0J\0E\0C\0T\0".getBytes(StandardCharsets.ISO_8859_1);
        if (indexOf(d, d.length, vba, 0) >= 0) {
            boolean auto = indexOf(d, d.length, "AutoOpen".getBytes(StandardCharsets.US_ASCII), 0) >= 0
                    || indexOf(d, d.length, "Document_Open".getBytes(StandardCharsets.US_ASCII), 0) >= 0
                    || indexOf(d, d.length, "Workbook_Open".getBytes(StandardCharsets.US_ASCII), 0) >= 0;
            r.add(Finding.DIKKAT, auto ? "Belge açılınca otomatik çalışan makro içeriyor (bilgisayar için tehlikeli)"
                    : "Belge makro içeriyor (bilgisayarda açarken dikkat)");
        }
    }

    // ------------------------------------------------------------ Resim

    private void inspectImage(File f, String type, Report r) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true; // sadece başlık okunur, resim açılmaz
        try { BitmapFactory.decodeFile(f.getAbsolutePath(), o); } catch (Throwable ignored) { }
        if (o.outWidth <= 0 || o.outHeight <= 0) {
            if (!type.equals("heif") && !type.equals("bmp")) r.add(Finding.TEMIZ, "Bozuk resim dosyası (açılmıyor)");
            return;
        }
        long px = (long) o.outWidth * o.outHeight;
        if (px > 300_000_000L || o.outWidth > 65000 || o.outHeight > 65000) {
            r.add(Finding.TEHLIKE, "Resim bombası: " + o.outWidth + "×" + o.outHeight
                    + " piksel — açılınca galeri veya mesajlaşma uygulaması çökebilir/donabilir");
        }
    }

    // ------------------------------------------------------------ Video (MP4/MOV/3GP)

    private void inspectMp4(File f, long len, Report r) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            long off = 0;
            int boxes = 0;
            byte[] h = new byte[16];
            while (off + 8 <= len && boxes < 20000) {
                raf.seek(off);
                raf.readFully(h, 0, 8);
                long size = ((h[0] & 0xFFL) << 24) | ((h[1] & 0xFFL) << 16) | ((h[2] & 0xFFL) << 8) | (h[3] & 0xFFL);
                if (size == 1) {
                    if (off + 16 > len) break;
                    raf.readFully(h, 8, 8);
                    size = 0;
                    for (int i = 8; i < 16; i++) size = (size << 8) | (h[i] & 0xFFL);
                } else if (size == 0) {
                    size = len - off;
                }
                if (size < 8) {
                    r.add(Finding.DIKKAT, "Video yapısı bozuk/kasıtlı değiştirilmiş — oynatıcıyı çökertebilir");
                    return;
                }
                if (off + size > len) {
                    // Yarım inen dosyalarda da olur; sadece aşırı taşmayı işaretle
                    if (size > len * 2 + 1024 * 1024) {
                        r.add(Finding.DIKKAT, "Video içinde dosyadan çok büyük bölüm tanımı var — oynatıcıyı çökertebilir");
                    }
                    return;
                }
                off += size;
                boxes++;
            }
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------ Betik

    private void inspectScript(File f, Report r) {
        byte[] d = readFile(f, (int) f.length());
        if (d == null) return;
        if (!r.reasons.toString().contains("EICAR") && indexOf(d, d.length, EICAR, 0) >= 0) {
            r.add(Finding.TEHLIKE, "EICAR antivirüs test dizesi içeriyor");
        }
        String s = new String(d, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
        int hits = 0;
        for (String[] c : DANGEROUS_CMDS) {
            if (s.contains(c[0])) {
                hits++;
                r.add(hits >= 2 ? Finding.TEHLIKE : Finding.DIKKAT, "Tehlikeli komut: “" + c[0] + "” — " + c[1]);
                if (hits >= 5) break;
            }
        }
    }

    // ------------------------------------------------------------ Yardımcılar

    private static byte[] readFile(File f, int len) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] d = new byte[len];
            int off = 0, r;
            while (off < len && (r = in.read(d, off, len - off)) > 0) off += r;
            return off == len ? d : Arrays.copyOf(d, off);
        } catch (Throwable e) {
            return null;
        }
    }

    static int indexOf(byte[] d, int n, byte[] p, int from) {
        if (p.length == 0) return from;
        byte first = p[0];
        int max = n - p.length;
        outer:
        for (int i = Math.max(0, from); i <= max; i++) {
            if (d[i] != first) continue;
            for (int j = 1; j < p.length; j++) if (d[i + j] != p[j]) continue outer;
            return i;
        }
        return -1;
    }

    static String hex(byte[] b) {
        char[] hx = "0123456789abcdef".toCharArray();
        char[] c = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            c[i * 2] = hx[(b[i] >> 4) & 15];
            c[i * 2 + 1] = hx[b[i] & 15];
        }
        return new String(c);
    }

    static String human(long b) {
        if (b >= 1L << 30) return String.format(Locale.ROOT, "%.1f GB", b / (double) (1L << 30));
        if (b >= 1L << 20) return String.format(Locale.ROOT, "%.0f MB", b / (double) (1L << 20));
        return (b / 1024) + " KB";
    }

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(i + 1) : "";
    }
}
