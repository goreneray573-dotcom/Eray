# Virüs Tarayıcı (Android)

Tamamen telefonda çalışan basit bir zararlı yazılım tarayıcısı. Dosyalarınız hiçbir yere gönderilmez.

- **Uygulama taraması:** erişilebilirlik hizmeti (açık mı), cihaz yöneticisi (etkin mi), SMS, üstte gösterme, gizli simge, mağaza dışı yükleme gibi bankacılık truva atı ve casus yazılım işaretlerini puanlar; APK'nın SHA-256 imzasını veritabanıyla karşılaştırır.
- **Dosya taraması:** tüm dahili depolamayı gezer; imza eşleşmesi, EICAR test dosyası, çift uzantı (`fatura.pdf.apk`), indirilen APK'ların izinleri, Windows programları.
- **İmzalar:** dahili liste + abuse.ch MalwareBazaar son 48 saat (ücretsiz Auth-Key ile) veya dosyadan içe aktarma.

Not: Google Play Protect'in ya da ticari bir antivirüsün yerini tutmaz; ek bir kontrol aracıdır.

Derleme GitHub Actions ile otomatik yapılır; APK "Releases" bölümüne konur.
