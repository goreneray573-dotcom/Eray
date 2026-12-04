# Hafıza – Ses kaydeden ve özetleyen yapay zekâ (Android)

## APK nasıl alınır (bilgisayar gerekmez)
1. github.com'da ücretsiz hesap aç, yeni bir depo (repository) oluştur.
2. "Add file → Upload files" ile bu klasördeki TÜM dosyaları yükle (.github klasörü dahil).
3. "Actions" sekmesinde "APK derle" işi otomatik çalışır (~5 dk).
4. "Releases" bölümünden Hafiza.apk dosyasını telefona indirip kur
   (bilinmeyen kaynaklardan yüklemeye izin vermen istenebilir).

Alternatif: Klasörü Android Studio ile aç → Build → Build APK.

## İlk açılış
- Ayarlar → kayıtların saklanacağı klasörü seç (örn. Hafiza adında yeni klasör).
- Gemini API anahtarını yapıştır: https://aistudio.google.com/apikey (ücretsiz).

## Nasıl çalışır
- Kırmızı düğme: basınca kayıt başlar, durdurana kadar sürer (ekran kapalıyken de).
- Kayıt 30 dakikalık parçalara bölünür (16 kHz mono AAC, saatte ~14 MB).
- Her parça bitince Gemini ile yazıya dökülür, yanına .txt olarak kaydedilir.
- Sohbetler aylık "sohbet_YYYY-AA.txt" dosyalarına kaydedilir.
- 10 hazır mesaj + serbest soru; yapay zekâ tüm yazıya dökülmüş kayıtları bilir.

Not: Ses dosyaları yazıya dökülmek için Google Gemini'ye gönderilir.
Başkalarının konuşmalarını kaydederken onların haberi olsun.
