package com.eray.hafiza;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;

/**
 * Cihaz üzerindeki yapay zekâ. Yalnızca 10 hazır isteği anlar.
 * Uzun dönemler için kademeli özet kullanır: gün → hafta → ay. Her ara özet bir kez
 * hesaplanır ve saklanır; aynı iş bir daha yapılmaz (işlemci ve pil boşa harcanmaz).
 */
final class Brain {

    static final class Quick {
        final String label, task, range;
        Quick(String label, String task, String range) { this.label = label; this.task = task; this.range = range; }
    }

    static final Quick[] QUICK = {
            new Quick("Bugünü özetle", "Bugünkü kayıtları özetle. Önemli konuşmaları, kararları ve yapılacakları belirt.", "today"),
            new Quick("Dünü özetle", "Dünkü kayıtları özetle. Önemli konuşmaları, kararları ve yapılacakları belirt.", "yesterday"),
            new Quick("Bu haftayı özetle", "Bu haftaki kayıtları gün gün özetle.", "week"),
            new Quick("Geçen haftayı özetle", "Geçen haftaki kayıtları gün gün özetle.", "lastweek"),
            new Quick("Bu ayı özetle", "Bu ayki kayıtları haftalara göre özetle; öne çıkan konuları belirt.", "month"),
            new Quick("Son 3 ayı özetle", "Son 3 aydaki kayıtları aylara göre özetle; öne çıkan konuları ve değişimleri belirt.", "3months"),
            new Quick("Bu yılı özetle", "Bu yılki kayıtları aylara göre özetle; yılın en önemli olaylarını belirt.", "year"),
            new Quick("Son kaydı özetle", "En son konuşma kaydını özetle.", "last"),
            new Quick("Bugünün yapılacakları", "Bugünkü kayıtlardan bir yapılacaklar listesi çıkar. Her madde için kimin yapacağını ve varsa saatini yaz.", "today"),
            new Quick("Haftanın sözleri ve tarihleri", "Bu haftaki kayıtlarda geçen sözleri, randevuları, tarihleri, saatleri ve önemli rakamları listele.", "week"),
    };

    interface Out {
        void status(String s);
        /** false dönerse durur. */
        boolean piece(String text, boolean thinking);
    }

    private static final String SYSTEM =
            "Sen Hafıza'sın: kullanıcının ses kayıtlarını bilen kişisel asistan. Her zaman Türkçe yaz. " +
            "Yalnızca verilen kayıtlara dayan; kayıtlarda olmayan bir şeyi asla uydurma, emin değilsen söyle. " +
            "Kısa başlıklar ve maddeler kullan. Kayıtlar otomatik yazıya döküldüğü için bazı kelimeler hatalı olabilir; anlamı bağlamdan çıkar.";

    private static final String DIGEST_TASK =
            "Aşağıdaki konuşma dökümlerini kısa maddelerle Türkçe özetle. Şunları mutlaka koru: önemli olaylar, " +
            "kararlar, verilen sözler, yapılacak işler, randevular, tarihler, saatler, isimler ve rakamlar. " +
            "Gereksiz ayrıntıyı at. Kayıtta olmayanı ekleme.";

    private static final int ANSWER_TOKENS = 1500;
    private static final int DIGEST_TOKENS = 700;
    private static final int OVERHEAD = 400;

    private final Context c;
    private long llm;
    private String llmPath;
    private volatile boolean cancelled;

    Brain(Context c) { this.c = c.getApplicationContext(); }

    void cancel() {
        cancelled = true;
        Native.cancelLlm(true);
    }

    /** Modeli bellekten tamamen çıkarır. */
    synchronized void release() {
        if (llm != 0) { Native.llmFree(llm); llm = 0; llmPath = null; }
    }

    private synchronized long model() throws IOException {
        String path = Models.llmFile(c).getPath();
        if (llm != 0 && path.equals(llmPath)) return llm;
        release();
        Ai.init(c);
        llm = Native.llmLoad(path);
        if (llm == 0) throw new IOException("Yapay zekâ modeli açılamadı");
        llmPath = path;
        return llm;
    }

    // ---------------- Ana iş ----------------

    String run(Quick q, int think, Out out) throws Exception {
        cancelled = false;
        Native.cancelLlm(false);
        out.status("Model hazırlanıyor…");
        model();

        Models.Llm spec = Models.llm(c);
        int ctx = Device.maxContext(c, spec);
        int thinkReserve = think == 0 ? 0 : think < 0 ? ctx / 3 : Math.min(think, ctx / 3);
        int thinkBudget = think < 0 ? -1 : Math.min(think, thinkReserve);
        int inputBudget = ctx - ANSWER_TOKENS - thinkReserve - OVERHEAD;

        // 1) Kayıtları günlere göre topla
        out.status("Kayıtlar okunuyor…");
        long[] r = range(q.range);
        List<Store.Entry> files = Store.transcripts(c, r[0], r[1]);
        Map<String, List<String[]>> days = new LinkedHashMap<>(); // gün -> {saat, metin}
        SimpleDateFormat dayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.US);
        for (Store.Entry e : files) {
            String t = Store.readText(c, e.uri);
            if (Store.isEmptyTranscript(t)) continue;
            Date d = new Date(e.time);
            List<String[]> list = days.get(dayKey.format(d));
            if (list == null) days.put(dayKey.format(d), list = new ArrayList<>());
            list.add(new String[]{hm.format(d), t.trim()});
        }
        if ("last".equals(q.range) && !days.isEmpty()) { // sadece en son konuşma
            String lastDay = null;
            for (String k : days.keySet()) lastDay = k;
            List<String[]> l = days.get(lastDay);
            String[] last = l.get(l.size() - 1);
            days.clear();
            List<String[]> one = new ArrayList<>();
            one.add(last);
            days.put(lastDay, one);
        }
        if (days.isEmpty()) {
            out.piece("Bu dönem için yazıya dökülmüş konuşma bulamadım." +
                    (RecordService.work.isEmpty() ? "" : "\n(" + RecordService.work + ")"), false);
            return "";
        }

        // 2) Sığdır: ham metin → günlük özet → haftalık → aylık
        String material = rawDays(days);
        if (count(material) > inputBudget) {
            List<String[]> digests = new ArrayList<>(); // {başlık, özet}
            int i = 0;
            for (Map.Entry<String, List<String[]>> d : days.entrySet()) {
                out.status("Günlük özetler hazırlanıyor… (" + (++i) + "/" + days.size() + ")");
                digests.add(new String[]{d.getKey(), dayDigest(d.getKey(), d.getValue(), ctx), d.getKey()});
            }
            material = join(digests);
            if (count(material) > inputBudget) {
                digests = groupDigest(digests, "hafta", ctx, out);
                material = join(digests);
            }
            if (count(material) > inputBudget) {
                digests = groupDigest(digests, "ay", ctx, out);
                material = join(digests);
            }
            material = fitTail(material, inputBudget);
        }

        // 3) Asıl cevap (seçilen düşünme süresiyle)
        out.status(think == 0 ? "Yazıyor…" : "Düşünüyor…");
        String now = new SimpleDateFormat("d MMMM yyyy EEEE, HH:mm", new Locale("tr")).format(new Date());
        String user = "Şu an: " + now + "\n\nKAYITLAR:\n" + material + "\n\nGÖREV: " + q.task;
        StringBuilder answer = new StringBuilder();
        int rc = Native.llmGenerate(model(), chatml(SYSTEM, user), ctx, Device.threads(), thinkBudget, ANSWER_TOKENS,
                (b, thinking) -> {
                    String s = new String(b, StandardCharsets.UTF_8);
                    if (!thinking) answer.append(s);
                    return !cancelled && out.piece(s, thinking);
                });
        check(rc);
        return answer.toString();
    }

    // ---------------- Özet katmanları ----------------

    private String dayDigest(String day, List<String[]> items, int ctx) throws Exception {
        StringBuilder raw = new StringBuilder();
        for (String[] it : items) raw.append('[').append(it[0]).append("] ").append(it[1]).append("\n\n");
        String key = sha1(raw.toString());
        File f = new File(cacheDir(), "gun_" + day + ".txt");
        String cached = readCache(f, key);
        if (cached != null) return cached;
        String digest = summarize(raw.toString(), ctx);
        writeCache(f, key, digest);
        return digest;
    }

    /** Özetleri haftalara ya da aylara toplar. Her öğe: {anahtar, özet, ilk gün}. */
    private List<String[]> groupDigest(List<String[]> in, String unit, int ctx, Out out) throws Exception {
        Map<String, List<String[]>> groups = new LinkedHashMap<>();
        SimpleDateFormat parse = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        for (String[] d : in) {
            String g;
            if ("hafta".equals(unit)) {
                Calendar cal = Calendar.getInstance(new Locale("tr"));
                cal.setFirstDayOfWeek(Calendar.MONDAY);
                cal.setMinimalDaysInFirstWeek(4);
                cal.setTime(parse.parse(d[2]));
                g = String.format(Locale.US, "%d-H%02d", cal.getWeekYear(), cal.get(Calendar.WEEK_OF_YEAR));
            } else {
                g = d[2].substring(0, 7);
            }
            List<String[]> l = groups.get(g);
            if (l == null) groups.put(g, l = new ArrayList<>());
            l.add(d);
        }
        List<String[]> result = new ArrayList<>();
        int i = 0;
        for (Map.Entry<String, List<String[]>> g : groups.entrySet()) {
            out.status(("hafta".equals(unit) ? "Haftalık" : "Aylık") + " özetler hazırlanıyor… (" + (++i) + "/" + groups.size() + ")");
            String text = join(g.getValue());
            String key = sha1(text);
            File f = new File(cacheDir(), unit + "_" + g.getKey() + ".txt");
            String cached = readCache(f, key);
            if (cached == null) {
                cached = summarize(text, ctx);
                writeCache(f, key, cached);
            }
            result.add(new String[]{g.getKey(), cached, g.getValue().get(0)[2]});
        }
        return result;
    }

    /** Bağlama sığmayan metni parçalara bölüp özetler; gerekirse tekrar eder. */
    private String summarize(String text, int ctx) throws Exception {
        int budget = ctx - DIGEST_TOKENS - OVERHEAD;
        if (count(text) <= budget) return quiet(DIGEST_TASK + "\n\n" + text);
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int curTok = 0;
        for (String line : text.split("\n")) {
            int t = count(line) + 1;
            if (t > budget) { // tek satır bile sığmıyor: karakterle böl
                int step = Math.max(200, line.length() * budget / t / 2);
                for (int p = 0; p < line.length(); p += step) {
                    if (cur.length() > 0) { parts.add(cur.toString()); cur.setLength(0); curTok = 0; }
                    parts.add(line.substring(p, Math.min(line.length(), p + step)));
                }
                continue;
            }
            if (curTok + t > budget && cur.length() > 0) { parts.add(cur.toString()); cur.setLength(0); curTok = 0; }
            cur.append(line).append('\n');
            curTok += t;
        }
        if (cur.length() > 0) parts.add(cur.toString());
        StringBuilder joined = new StringBuilder();
        for (String p : parts) joined.append(quiet(DIGEST_TASK + "\n\n" + p)).append("\n\n");
        return summarize(joined.toString(), ctx);
    }

    /** Düşünmesiz, kısa ara üretim. */
    private String quiet(String user) throws Exception {
        if (cancelled) throw new CancellationException();
        StringBuilder sb = new StringBuilder();
        int ctx = Device.maxContext(c, Models.llm(c));
        int rc = Native.llmGenerate(model(), chatml(SYSTEM, user), ctx, Device.threads(), 0, DIGEST_TOKENS,
                (b, thinking) -> { if (!thinking) sb.append(new String(b, StandardCharsets.UTF_8)); return !cancelled; });
        check(rc);
        return sb.toString().trim();
    }

    // ---------------- Yardımcılar ----------------

    private static void check(int rc) throws IOException {
        if (rc == 1) throw new CancellationException();
        if (rc == -1) throw new IOException("Yeterli boş bellek yok. Diğer uygulamaları kapatıp tekrar deneyin.");
        if (rc == -2) throw new IOException("Metin bu cihazın belleğine sığmadı.");
        if (rc < 0) throw new IOException("Yapay zekâ hesaplama hatası (" + rc + ")");
    }

    private int count(String s) throws IOException {
        return Native.llmCount(model(), s);
    }

    private static String chatml(String system, String user) {
        return "<|im_start|>system\n" + system + "<|im_end|>\n<|im_start|>user\n" + user
                + "<|im_end|>\n<|im_start|>assistant\n";
    }

    private static String rawDays(Map<String, List<String[]>> days) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<String[]>> d : days.entrySet()) {
            sb.append("### ").append(dayTitle(d.getKey())).append('\n');
            for (String[] it : d.getValue()) sb.append('[').append(it[0]).append("] ").append(it[1]).append('\n');
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String join(List<String[]> items) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (String[] d : items) {
            sb.append("### ").append(d[0].length() == 10 ? dayTitle(d[0]) : groupTitle(d[0])).append('\n').append(d[1]).append("\n\n");
        }
        return sb.toString();
    }

    private static String dayTitle(String key) throws Exception {
        Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(key);
        return new SimpleDateFormat("d MMMM yyyy EEEE", new Locale("tr")).format(d);
    }

    private static String groupTitle(String key) {
        if (key.contains("-H")) return key.substring(0, 4) + " yılı " + Integer.parseInt(key.substring(6)) + ". hafta";
        try {
            Date d = new SimpleDateFormat("yyyy-MM", Locale.US).parse(key);
            return new SimpleDateFormat("MMMM yyyy", new Locale("tr")).format(d);
        } catch (Exception e) {
            return key;
        }
    }

    /** Hâlâ sığmıyorsa en eski kısmı kırpar (en yeni bilgi korunur). */
    private String fitTail(String s, int budget) throws IOException {
        int t = count(s);
        while (t > budget && s.length() > 1000) {
            int cut = (int) ((long) s.length() * (t - budget) / t) + 200;
            s = s.substring(Math.min(cut, s.length() - 500));
            t = count(s);
        }
        return s;
    }

    private File cacheDir() {
        File d = new File(c.getFilesDir(), "ozet");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    private static String readCache(File f, String key) {
        if (!f.isFile()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            String s = new String(b, 0, off, StandardCharsets.UTF_8);
            int nl = s.indexOf('\n');
            if (nl < 0 || !s.substring(0, nl).equals("KEY:" + key)) return null;
            return s.substring(nl + 1);
        } catch (IOException e) {
            return null;
        }
    }

    private static void writeCache(File f, String key, String body) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(("KEY:" + key + "\n" + body).getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) { }
    }

    private static String sha1(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    /** Zaman aralığı {başlangıç, bitiş} ms. */
    static long[] range(String key) {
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
            case "week":
            case "lastweek": {
                c.setFirstDayOfWeek(Calendar.MONDAY);
                c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
                long w = c.getTimeInMillis();
                if (w > today) w -= 7 * day;
                return "week".equals(key) ? new long[]{w, now} : new long[]{w - 7 * day, w};
            }
            case "month": c.set(Calendar.DAY_OF_MONTH, 1); return new long[]{c.getTimeInMillis(), now};
            case "3months": c.add(Calendar.MONTH, -3); return new long[]{c.getTimeInMillis(), now};
            case "year": c.set(Calendar.DAY_OF_YEAR, 1); return new long[]{c.getTimeInMillis(), now};
            default: return new long[]{0, now};
        }
    }
}
