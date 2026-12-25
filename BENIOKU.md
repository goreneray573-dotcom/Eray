# Borazan 🎺

Trompetli sohbet uygulaması (Android 8+). APK: [Borazan.apk](https://github.com/goreneray573-dotcom/Eray/releases/download/borazan-son/Borazan.apk)

- `borazan` dalına yapılan her itmede GitHub Actions APK'yı derler, sanal telefonda gerçek mesajlaşmayla dener (`ci/dene.py`) ve geçerse yayınlar.
- Mesajlar iki yoldan gider: EMQX genel MQTT sunucusu (anlık; yedeği HiveMQ) ve ntfy.sh (12 saat saklar). İçerik telefonda AES-256-GCM ile şifrelenir, P-256 ile imzalanır.
- Meydan odasının anahtarı uygulamanın içindedir, yani herkese açıktır. Oda ve özel sohbet anahtarları yalnızca katılanlardadır.
- ntfy.sh ücretsiz sınırları: günde 250 paket, dosya başına 2 MB, dosyalar 3 saat.
- Sesli arama birebirdir: WebRTC ile telefondan telefona; bağlanamazsa ADPCM ses, AES-GCM ile şifrelenip MQTT üzerinden geçer (`Call.kt`).
