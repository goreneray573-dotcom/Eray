package com.eray.hafiza;

import android.content.Context;
import android.util.Base64;
import android.util.Base64OutputStream;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Gemini API istemcisi. Ek kütüphane yok; ses dosyası belleğe alınmadan akışla gönderilir. */
final class Gemini {

    static final class ApiError extends IOException {
        final int code;
        ApiError(int code, String msg) { super(msg); this.code = code; }
    }

    private static final String TRANSCRIBE_PROMPT =
            "Bu ses kaydını olduğu gibi, kelimesi kelimesine yazıya dök. Konuşma hangi dildeyse o dilde yaz. " +
            "Farklı konuşmacıları ayırt edebiliyorsan satır başında 'Kişi 1:', 'Kişi 2:' diye belirt. " +
            "Anlaşılmayan yerler için [anlaşılmıyor] yaz. Kayıtta konuşma yoksa yalnızca [konuşma yok] yaz. " +
            "Yorum ya da özet ekleme, sadece metni ver.";

    static String key(Context c) {
        return Store.prefs(c).getString("key", "").trim();
    }

    static String model(Context c) {
        String m = Store.prefs(c).getString("model", "").trim();
        return m.isEmpty() ? "gemini-flash-latest" : m;
    }

    /** Ses dosyasını yazıya döker. Dosya base64 olarak doğrudan bağlantıya akıtılır. */
    static String transcribe(Context c, android.net.Uri audio) throws IOException {
        HttpURLConnection h = open(c);
        h.setChunkedStreamingMode(64 * 1024);
        try (OutputStream raw = h.getOutputStream();
             InputStream in = c.getContentResolver().openInputStream(audio)) {
            if (in == null) throw new IOException("Ses dosyası açılamadı");
            write(raw, "{\"contents\":[{\"role\":\"user\",\"parts\":[{\"inline_data\":{\"mime_type\":\"audio/aac\",\"data\":\"");
            OutputStream keepOpen = new FilterOutputStream(raw) {
                @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
                @Override public void close() throws IOException { flush(); }
            };
            try (Base64OutputStream b64 = new Base64OutputStream(keepOpen, Base64.NO_WRAP)) {
                byte[] buf = new byte[48 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) b64.write(buf, 0, n);
            }
            write(raw, "\"}},{\"text\":" + JSONObject.quote(TRANSCRIBE_PROMPT) + "}]}]}");
        }
        return readAnswer(h);
    }

    /** Kayıtlara dayanarak soruyu cevaplar. history: {"user"|"model", metin} */
    static String ask(Context c, String context, List<String[]> history, String question) throws Exception {
        String now = new SimpleDateFormat("dd MMMM yyyy EEEE, HH:mm", new Locale("tr")).format(new Date());
        String system = "Sen kullanıcının kişisel hafıza asistanısın. Kullanıcının ses kayıtlarının yazıya dökülmüş " +
                "hâlleri tarih ve saatleriyle sana veriliyor. Şu an: " + now + ". " +
                "Cevaplarını Türkçe, kısa ve maddeli ver. Özetlerde önemli olayları, kararları, verilen sözleri, " +
                "yapılacakları, isimleri, tarihleri ve rakamları öne çıkar; gerekiyorsa günlere göre grupla. " +
                "Kayıtlarda olmayan bilgiyi uydurma; emin değilsen bunu söyle.";

        JSONArray contents = new JSONArray();
        for (String[] m : history) {
            contents.put(new JSONObject().put("role", m[0])
                    .put("parts", new JSONArray().put(new JSONObject().put("text", m[1]))));
        }
        String ctx = context.isEmpty() ? "(Seçilen dönemde yazıya dökülmüş kayıt yok.)" : context;
        contents.put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                .put(new JSONObject().put("text", "KAYITLAR:\n" + ctx + "\n\nSORU: " + question))));

        JSONObject body = new JSONObject()
                .put("system_instruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", system))))
                .put("contents", contents);

        HttpURLConnection h = open(c);
        byte[] out = body.toString().getBytes(StandardCharsets.UTF_8);
        h.setFixedLengthStreamingMode(out.length);
        try (OutputStream os = h.getOutputStream()) { os.write(out); }
        return readAnswer(h);
    }

    private static HttpURLConnection open(Context c) throws IOException {
        String k = key(c);
        if (k.isEmpty()) throw new IOException("Gemini API anahtarı girilmedi (⚙ Ayarlar)");
        URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model(c) + ":generateContent");
        HttpURLConnection h = (HttpURLConnection) url.openConnection();
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setConnectTimeout(20_000);
        h.setReadTimeout(600_000);
        h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        h.setRequestProperty("x-goog-api-key", k);
        return h;
    }

    private static void write(OutputStream os, String s) throws IOException {
        os.write(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String readAnswer(HttpURLConnection h) throws IOException {
        try {
            int code = h.getResponseCode();
            InputStream in = code < 300 ? h.getInputStream() : h.getErrorStream();
            String resp = readAll(in);
            if (code >= 300) {
                String msg = resp;
                try { msg = new JSONObject(resp).getJSONObject("error").getString("message"); } catch (Exception ignored) { }
                throw new ApiError(code, "Gemini hatası (" + code + "): " + msg);
            }
            JSONObject j = new JSONObject(resp);
            JSONArray cands = j.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) throw new ApiError(400, "Gemini boş cevap döndü");
            JSONObject content = cands.getJSONObject(0).optJSONObject("content");
            JSONArray parts = content == null ? null : content.optJSONArray("parts");
            StringBuilder sb = new StringBuilder();
            if (parts != null) for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.getJSONObject(i);
                if (!p.optBoolean("thought", false)) sb.append(p.optString("text", ""));
            }
            return sb.toString().trim();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Cevap okunamadı: " + e.getMessage());
        } finally {
            h.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream i = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = i.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }
}
