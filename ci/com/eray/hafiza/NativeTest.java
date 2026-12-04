package com.eray.hafiza;

import java.io.DataInputStream;
import java.io.FileInputStream;
import java.io.BufferedInputStream;
import java.nio.charset.StandardCharsets;

/** CI testi: yerel çekirdeği gerçek modellerle Linux'ta çalıştırır. */
public class NativeTest {
    static int fails = 0;
    static void check(boolean ok, String what) {
        System.out.println((ok ? "TAMAM  " : "HATA   ") + what);
        if (!ok) fails++;
    }

    public static void main(String[] a) throws Exception {
        Native.init(a.length > 0 ? a[0] : ".");
        check(Native.llmLoad("/yok/model.gguf") == 0, "olmayan model 0 döner");
        check(Native.whisperLoad("/yok/w.bin") == 0, "olmayan ses modeli 0 döner");
        if (a.length < 4) { System.out.println("Modelsiz kısa test bitti"); System.exit(fails); }

        // --- Whisper ---
        long w = Native.whisperLoad(a[2]);
        check(w != 0, "ses modeli yüklendi");
        float[] pcm = readF32(a[3]);
        long t0 = System.currentTimeMillis();
        String text = new String(Native.whisperRun(w, pcm, 4, "tr"), StandardCharsets.UTF_8);
        System.out.println("Döküm (" + (System.currentTimeMillis() - t0) + " ms): " + text);
        check(!text.isEmpty(), "döküm boş değil");
        if (!text.toLowerCase().contains("toplant")) System.out.println("UYARI  döküm 'toplantı' kelimesini içermiyor (sentetik ses)");
        Native.whisperFree(w);

        // --- LLM ---
        long m = Native.llmLoad(a[1]);
        check(m != 0, "dil modeli yüklendi");
        String sys = "Sen Hafıza'sın. Her zaman Türkçe yaz.";
        String user = "KAYITLAR:\n### 4 Aralık 2026 Cuma\n[10:15] " + text +
                "\n\nGÖREV: Bugünkü kayıtlardan bir yapılacaklar listesi çıkar.";
        String prompt = "<|im_start|>system\n" + sys + "<|im_end|>\n<|im_start|>user\n" + user + "<|im_end|>\n<|im_start|>assistant\n";
        check(Native.llmCount(m, prompt) > 20, "belirteç sayımı çalışıyor");

        for (int budget : new int[]{0, 64, -1}) {
            StringBuilder think = new StringBuilder(), ans = new StringBuilder();
            t0 = System.currentTimeMillis();
            int rc = Native.llmGenerate(m, prompt, 4096, 4, budget, budget == -1 ? 300 : 200, (b, th) -> {
                (th ? think : ans).append(new String(b, StandardCharsets.UTF_8));
                return true;
            });
            long ms = System.currentTimeMillis() - t0;
            System.out.println("\n== düşünme=" + budget + " rc=" + rc + " (" + ms + " ms)\n-- düşünce: " + think + "\n-- cevap: " + ans);
            check(rc == 0, "üretim tamam (düşünme " + budget + ")");
            check(ans.toString().trim().length() > 10, "cevap boş değil (düşünme " + budget + ")");
            check(!ans.toString().contains("<think>") && !ans.toString().contains("</think>"), "cevapta etiket yok");
            if (budget == 0) check(think.length() == 0, "düşünme kapalıyken düşünce yok");
            if (budget == 64) check(think.length() > 0, "kısa düşünme çalıştı");
        }

        // İptal
        Native.cancelLlm(true);
        int rc = Native.llmGenerate(m, prompt, 4096, 4, 0, 100, (b, th) -> true);
        check(rc == 1, "iptal çalışıyor");
        Native.cancelLlm(false);

        // Çok uzun istem
        rc = Native.llmGenerate(m, prompt, 64, 4, 0, 10, (b, th) -> true);
        check(rc == -2, "uzun istem reddediliyor");

        Native.llmFree(m);
        System.out.println(fails == 0 ? "\nTÜM TESTLER GEÇTİ" : "\n" + fails + " TEST BAŞARISIZ");
        System.exit(fails);
    }

    static float[] readF32(String path) throws Exception {
        java.io.File f = new java.io.File(path);
        float[] out = new float[(int) (f.length() / 4)];
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            for (int i = 0; i < out.length; i++) out[i] = Float.intBitsToFloat(Integer.reverseBytes(in.readInt()));
        }
        return out;
    }
}
