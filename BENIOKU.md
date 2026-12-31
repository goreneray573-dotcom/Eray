# Mucize

Görevleri çiniye, emeği başarıma çeviren Android uygulaması. Her görev günün çinisinde bir yaprak boyar, her başarım duvara bir çini ekler.

- Arayüz ve mantık: `app/src/main/assets` (`core.js` mantık, `data.js` içerik ve 188 başarım, `tile.js` çini üreteci, `ui.js` ekranlar)
- Android kabuğu: `app/src/main/java` (hatırlatıcı, widget, paylaşım, yedek)
- Testler: `node ci/test.js`, `python3 ci/ui.py ekran`, sanal telefonda `ci/dene.py`

`mucize` dalına her gönderimde GitHub Actions APK'yı derler, sanal telefonda dener ve `mucize-son` sürümüne koyar.

Yazı tipleri: Gabarito ve Hanken Grotesk (SIL OFL, `licenses/`).
