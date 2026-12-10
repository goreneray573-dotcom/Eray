# Kalkan – Zararlı Site Engelleyici (Android)

Telefonda yerel bir VPN kurar ve yalnızca DNS isteklerini denetler:

- **URLhaus** (zararlı yazılım dağıtan alan adları) ve **malware-filter** (oltalama/phishing) listelerindeki sitelere bağlantı kurulmaz.
- Diğer istekler Cloudflare'in zararlı yazılım filtreli DNS'ine (**1.1.1.2**) gider; bu da ikinci bir koruma katmanıdır.
- Liste her 24 saatte bir otomatik, istenirse elle güncellenir.
- Normal internet trafiği VPN'den geçmez, hız etkilenmez. Hiçbir veri bizim bir sunucumuza gönderilmez.

Gereksinim: Android 10 veya üstü.

## APK'yı derleme

**GitHub ile (bilgisayar gerekmez):** Bu klasörü bir GitHub deposuna yükleyin. `Actions` sekmesinde "APK derle" kendiliğinden çalışır; bitince sayfanın altındaki **Kalkan-apk** dosyasını indirin, içindeki `app-debug.apk`'yı telefona kurun.

**Android Studio ile:** Klasörü açın → *Build › Build APK(s)*.

## Kullanım

1. Uygulamayı açın, **Korumayı aç**'a basın, VPN iznini onaylayın.
2. Test: tarayıcıda `malware.testcategory.com` adresini açın; açılmamalı ve "Son engellenenler"de görünmeli.
3. Sürekli açık kalsın isterseniz: *Ayarlar › Ağ › VPN › Kalkan › Her zaman açık VPN*.

## Bilinmesi gerekenler

- **Özel DNS** (Ayarlar › Ağ › Özel DNS) açıksa Android VPN'in DNS'ini atlar; "Kapalı" veya "Otomatik" yapın.
- Chrome'un *Güvenli DNS* ayarı açıksa Chrome kendi DNS'ini kullanabilir; *Ayarlar › Gizlilik › Güvenli DNS kullan*'ı kapatın.
- Başka bir VPN ile aynı anda çalışmaz (Android tek VPN'e izin verir).
- Bu bir **site engelleyicidir**, antivirüs değildir: zaten yüklü bir uygulamayı taramaz, doğrudan IP adresiyle kurulan bağlantıları yakalamaz. Uygulamaları yalnızca Play Store'dan kurmak ve Play Protect'i açık tutmak hâlâ önemlidir.
