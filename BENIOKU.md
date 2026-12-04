# Hafıza – cihaz üzerinde çalışan yapay zekâ (Android)

Hiçbir veri internete gitmez. Ses kaydı, yazıya dökme (Whisper) ve özetleme (Qwen3) tamamen cihazda çalışır.
İnternet yalnızca ilk açılışta modelleri bir kez indirmek için gerekir.

- Kayıt: basınca başlar, durdurana kadar sürer; 5 dakikalık parçalar (16 kHz mono AAC, saatte ~14 MB).
- Yazıya dökme: sessiz kısımlar atlanır, sadece konuşma işlenir; ses modeli iş bitince bellekten çıkar.
- Yapay zekâ: 10 hazır istek; düşünme süresi Kapalı / Kısa / Orta / Uzun / Sınırsız.
- Uzun dönemler: gün → hafta → ay özetleri bir kez hesaplanır ve saklanır.
- İşlemci: en hızlı çekirdekler kullanılır, işlemciye özel hızlandırma (dotprod, i8mm, SVE) otomatik seçilir.
- Bellek: bağlam uzunluğu o anki boş belleğe göre ayarlanır; her cevaptan sonra geçici bellek tamamen geri verilir.

Derleme GitHub Actions ile otomatik yapılır (.github/workflows/apk.yml).
