/* İçerik: alanlar, hazır rutinler, başarımlar, sürprizler, sözler */
(function (G) {
  const CATS = {
    saglik: { n: 'Sağlık', e: '💧', c: 't' }, hareket: { n: 'Hareket', e: '🏃', c: 'r' }, zihin: { n: 'Zihin', e: '🧘', c: 'm' }, ogrenme: { n: 'Öğrenme', e: '📚', c: 'k' },
    bakim: { n: 'Kendine bakım', e: '🫧', c: 'y' }, ev: { n: 'Ev', e: '🏡', c: 'g' }, is: { n: 'İş ve okul', e: '💼', c: 'k' }, sosyal: { n: 'Sevdiklerim', e: '💛', c: 'r' }
  };
  const SLOTS = [['sabah', 'Sabah', 5], ['ogle', 'Öğle', 12], ['aksam', 'Akşam', 18], ['her', 'Gün içinde', 0]];

  // başlıktan emoji + alan tahmini
  const GUESS = [['yüz.*yıka|cilt|krem|maske', '🧴', 'bakim'], ['yatağ|yatak', '🛏️', 'ev'], ['su iç|bardak su', '💧', 'saglik'], ['ilaç|vitamin', '💊', 'saglik'], ['uyu|uyku|yat', '😴', 'saglik'], ['meyve|sebze|salata', '🍎', 'saglik'], ['kahvaltı', '🍳', 'saglik'], ['yemek|pişir', '🍲', 'ev'],
  ['koş', '🏃', 'hareket'], ['yürü', '🚶', 'hareket'], ['spor|antrenman|egzersiz|şınav|mekik|squat', '💪', 'hareket'], ['esne|yoga|pilates', '🤸', 'hareket'], ['bisiklet', '🚴', 'hareket'], ['yüz|havuz', '🏊', 'hareket'], ['dans', '💃', 'hareket'], ['futbol|maç|basket|voleybol', '⚽', 'hareket'],
  ['meditasyon|nefes', '🧘', 'zihin'], ['şükür|şükret', '🙏', 'zihin'], ['namaz|dua', '🤲', 'zihin'], ['günlük', '📔', 'zihin'], ['telefon.*(bırak|uzak)|ekran', '📵', 'zihin'], ['müzik|gitar|piyano|bağlama', '🎵', 'zihin'], ['çiz|resim|boya', '🎨', 'zihin'],
  ['kitap|oku', '📖', 'ogrenme'], ['ingilizce|almanca|kelime|dil çalış', '🗣️', 'ogrenme'], ['ders|çalış|ödev|sınav|test|soru çöz', '✏️', 'is'], ['kod|yazılım|program', '💻', 'is'], ['mail|e-posta|toplantı|rapor|sunum', '📧', 'is'], ['fatura|öde|banka', '🧾', 'is'],
  ['diş', '🪥', 'bakim'], ['duş|banyo', '🚿', 'bakim'], ['saç|tıraş', '💇', 'bakim'],
  ['bulaşık', '🍽️', 'ev'], ['çamaşır', '🧺', 'ev'], ['süpür|temizl|topla', '🧹', 'ev'], ['çöp', '🗑️', 'ev'], ['çiçek|bitki|sula', '🪴', 'ev'], ['market|alışveriş', '🛒', 'ev'],
  ['kedi', '🐱', 'sosyal'], ['köpek', '🐶', 'sosyal'], ['ara\\b|anne|baba|dede|nine|büyükanne', '📞', 'sosyal'], ['arkadaş|buluş', '👋', 'sosyal']];
  const EMOJI = '⭐ 💧 💊 😴 🍎 🥗 🍳 ☕ 🍵 🚭 🏃 🚶 💪 🤸 🚴 🏊 ⚽ 🏀 🥊 💃 🧘 🙏 🤲 📔 📵 🎵 🎸 🎨 📷 🎮 📖 📚 🗣️ ✏️ 🧠 💻 📧 🧾 💼 💰 🪥 🚿 🧴 💇 🫧 🛁 💅 👕 🍽️ 🧺 🧹 🗑️ 🪴 🛒 🛏️ 🏡 🔧 🚗 🐱 🐶 📞 👋 💛 👨‍👩‍👧 🎁 🎉 ☀️ 🌙 🌿 🔥 🎯 🏆 ✈️ ❄️'.split(' ');

  // t: başlık, e: emoji, k: alan, s: vakit, g: hedef adet, u: birim, f: odak dk, b: alt adımlar, r: günler
  const T = (t, e, k, s, x) => Object.assign({ title: t, emoji: e, cat: k, slot: s || 'her' }, x || {});
  const PACKS = [
    { id: 'sabah', n: 'Güne iyi başla', d: 'İlk yarım saatini kazan, gerisi kolay.', c: 'y', g: 'sun', t: [T('Yatağımı topla', '🛏️', 'ev', 'sabah'), T('Bir bardak su iç', '💧', 'saglik', 'sabah'), T('Beş dakika esne', '🤸', 'hareket', 'sabah', { focus: 5 }), T('Kahvaltı yap', '🍳', 'saglik', 'sabah'), T('Günün en önemli işini seç', '🎯', 'is', 'sabah')] },
    { id: 'aksam', n: 'Günü yavaşça kapat', d: 'Uykuya giden sakin yol.', c: 'k', g: 'moon', t: [T('Yarını hazırla', '👕', 'ev', 'aksam', { sub: ['Kıyafetini seç', 'Çantanı hazırla', 'Alarmını kur'] }), T('Telefonu yataktan uzağa koy', '📵', 'zihin', 'aksam'), T('Yüzünü yıka, nemlendir', '🧴', 'bakim', 'aksam'), T('On sayfa oku', '📖', 'ogrenme', 'aksam', { focus: 15 }), T('Aynı saatte yat', '😴', 'saglik', 'aksam')] },
    { id: 'su', n: 'Su ve beden', d: 'Bedenin küçük ihtiyaçları.', c: 't', g: 'drop', t: [T('Su iç', '💧', 'saglik', 'her', { goal: 8, unit: 'bardak' }), T('Bir meyve ye', '🍎', 'saglik', 'ogle'), T('Sebze ye', '🥗', 'saglik', 'aksam'), T('Vitaminini al', '💊', 'saglik', 'sabah')] },
    { id: 'hareket', n: 'Kıpırda biraz', d: 'Spor salonu gerekmez.', c: 'r', g: 'run', t: [T('Yirmi dakika yürü', '🚶', 'hareket', 'her', { focus: 20 }), T('Merdiveni kullan', '🏢', 'hareket'), T('On şınav', '💪', 'hareket', 'sabah'), T('Bir dakika plank', '⏱️', 'hareket', 'sabah'), T('Her saat ayağa kalk', '🧍', 'hareket', 'her', { goal: 6, unit: 'kez' })] },
    { id: 'spor', n: 'Güçlen', d: 'Haftada üç gün, tam vücut.', c: 'r', g: 'bolt', t: [T('Antrenman yap', '🏋️', 'hareket', 'aksam', { days: [1, 3, 5], focus: 45, sub: ['Isın', 'Squat', 'Şınav', 'Sırt', 'Karın', 'Esne'] }), T('Dinlenme yürüyüşü', '🚶', 'hareket', 'aksam', { days: [2, 4] }), T('Proteinini al', '🥚', 'saglik', 'ogle')] },
    { id: 'zihin', n: 'Kafanı boşalt', d: 'Sakinlik de çalışılır.', c: 'm', g: 'wind', t: [T('Üç dakika nefes', '🧘', 'zihin', 'sabah', { focus: 3 }), T('Üç şeye şükret', '🙏', 'zihin', 'aksam'), T('Günlüğe iki cümle yaz', '📔', 'zihin', 'aksam'), T('Sessizce bir çay iç', '🍵', 'zihin', 'ogle')] },
    { id: 'ders', n: 'Ders düzeni', d: 'Sınav haftasını beklemeden.', c: 'k', g: 'pen', t: [T('Bir blok ders çalış', '✏️', 'is', 'ogle', { focus: 25, days: [1, 2, 3, 4, 5] }), T('İkinci blok', '✏️', 'is', 'aksam', { focus: 25, days: [1, 2, 3, 4, 5] }), T('Bugünün notlarını gözden geçir', '📝', 'ogrenme', 'aksam', { days: [1, 2, 3, 4, 5] }), T('Yirmi soru çöz', '🧠', 'is', 'aksam', { goal: 20, unit: 'soru' }), T('Haftayı planla', '🗓️', 'is', 'aksam', { days: [0] })] },
    { id: 'ogren', n: 'Yeni bir şey öğren', d: 'Günde on dakika, yılda altmış saat.', c: 'g', g: 'book', t: [T('Beş yeni kelime', '🗣️', 'ogrenme', 'her', { goal: 5, unit: 'kelime' }), T('On dakika dil çalış', '🎧', 'ogrenme', 'her', { focus: 10 }), T('Bir makale oku', '📰', 'ogrenme', 'ogle'), T('Öğrendiğini birine anlat', '💬', 'sosyal', 'aksam')] },
    { id: 'ev', n: 'Ev kendini toplamıyor', d: 'Her gün azıcık, hafta sonu serbest.', c: 'g', g: 'home', t: [T('On dakika topla', '🧹', 'ev', 'aksam', { focus: 10 }), T('Bulaşıkları bitir', '🍽️', 'ev', 'aksam'), T('Çamaşır', '🧺', 'ev', 'her', { days: [3, 6], sub: ['Makineye at', 'As', 'Katla, yerleştir'] }), T('Çiçekleri sula', '🪴', 'ev', 'sabah', { days: [2, 6] }), T('Çöpü çıkar', '🗑️', 'ev', 'aksam')] },
    { id: 'bakim', n: 'Kendine bak', d: 'Bencillik değil, bakım.', c: 'y', g: 'heart', t: [T('Dişlerini fırçala', '🪥', 'bakim', 'her', { goal: 2, unit: 'kez' }), T('Duş al', '🚿', 'bakim', 'sabah'), T('Güneş kremi sür', '🧴', 'bakim', 'sabah'), T('Uzun banyo keyfi', '🛁', 'bakim', 'aksam', { days: [0] })] },
    { id: 'sevgi', n: 'Sevdiklerine yer aç', d: 'Aramayı ertelediğin o kişi.', c: 'r', g: 'people', t: [T('Ailenden birini ara', '📞', 'sosyal', 'aksam', { days: [3, 0] }), T('Birine içten bir iltifat et', '💛', 'sosyal'), T('Bir arkadaşınla buluş', '👋', 'sosyal', 'her', { days: [6] })] },
    { id: 'dijital', n: 'Ekrandan uzak', d: 'Başparmağın da dinlensin.', c: 'm', g: 'eye', t: [T('İlk yarım saat telefonsuz', '📵', 'zihin', 'sabah'), T('Yemekte telefon yok', '🍲', 'zihin', 'ogle'), T('Bir uygulamanın bildirimini kapat', '🔕', 'zihin', 'her', { days: [1] }), T('Yarım saat ekransız akşam', '🕯️', 'zihin', 'aksam', { focus: 30 })] },
    { id: 'zor', n: 'Zor günler için', d: 'Bugün ağırsa sadece bunlar yeter.', c: 't', g: 'sprout', t: [T('Bir bardak su iç', '💧', 'saglik'), T('Perdeyi aç, havalandır', '🪟', 'ev', 'sabah'), T('Bir şeyler ye', '🥣', 'saglik'), T('Beş dakika dışarı çık', '🌿', 'hareket', 'her', { focus: 5 })] },
    { id: 'para', n: 'Cebini tanı', d: 'Nereye gittiğini bilmek yeter.', c: 'g', g: 'coin', t: [T('Bugünkü harcamanı yaz', '🧾', 'is', 'aksam'), T('Kumbaraya at', '💰', 'is', 'aksam', { days: [5] }), T('Kullanmadığın bir aboneliği iptal et', '✂️', 'is', 'her', { days: [1] })] }
  ];

  PACKS.push(
    { id: 'is', n: 'İş vakti', d: 'Trompet çalınca ne yapacağın belli olsun.', c: 'k', g: 'horn', t: [T('En zor işle başla', '🎯', 'is', 'sabah', { focus: 25 }), T('Öğleden sonra ikinci tur', '💼', 'is', 'ogle', { focus: 25 }), T('Yarının listesini yaz', '📝', 'is', 'aksam'), T('Masanı topla', '🧹', 'ev', 'aksam')] },
    { id: 'sinav', n: 'Sınav kampı', d: 'Az ama her gün.', c: 'r', g: 'target', t: [T('Paragraf sorusu çöz', '📖', 'is', 'sabah', { goal: 20, unit: 'soru' }), T('Matematik sorusu çöz', '🧮', 'is', 'ogle', { goal: 20, unit: 'soru' }), T('Yanlışlarına bak', '🔍', 'ogrenme', 'aksam'), T('Konu tekrarı yap', '🧠', 'ogrenme', 'aksam', { focus: 25 }), T('Deneme çöz', '⏱️', 'is', 'sabah', { days: [6] })] },
    { id: 'uyku', n: 'Uykunu düzelt', d: 'Sabah akşamdan başlar.', c: 'm', g: 'moon', t: [T('Öğleden sonra kahve içme', '☕', 'saglik', 'ogle'), T('Işıkları kıs', '🕯️', 'saglik', 'aksam'), T('Yarım saat önce ekranı bırak', '📵', 'zihin', 'aksam'), T('Aynı saatte kalk', '⏰', 'saglik', 'sabah')] },
    { id: 'masa', n: 'Masa başı molası', d: 'Boynun ve gözlerin için.', c: 't', g: 'eye', t: [T('Gözlerini uzağa bakarak dinlendir', '👀', 'saglik', 'her', { goal: 4, unit: 'kez' }), T('Boynunu ve omuzlarını esnet', '🤸', 'hareket', 'ogle'), T('Dik otur', '🪑', 'saglik', 'her', { goal: 3, unit: 'kez' })] },
    { id: 'uret', n: 'Bir şey üret', d: 'Tüketmeye ara ver.', c: 'y', g: 'brush', t: [T('On beş dakika kendi projen', '💻', 'is', 'aksam', { focus: 15 }), T('Bir fikir not et', '💡', 'ogrenme'), T('Çiz, çal ya da yaz', '🎨', 'zihin', 'aksam', { focus: 10 })] },
    { id: 'iyilik', n: 'Küçük iyilikler', d: 'Kimse görmese de sayılır.', c: 'g', g: 'heart', t: [T('Birine yardım et', '🤝', 'sosyal'), T('Sokak hayvanlarına su koy', '🐾', 'sosyal', 'sabah'), T('Bir teşekkür mesajı yaz', '💌', 'sosyal', 'aksam', { days: [5] })] }
  );
  const RAR = { 1: { n: 'Sıradan', xp: 20, al: 10 }, 2: { n: 'Nadir', xp: 50, al: 25 }, 3: { n: 'Destansı', xp: 120, al: 60 }, 4: { n: 'Efsanevi', xp: 300, al: 150 }, 5: { n: 'Mucizevi', xp: 800, al: 400 } };
  const AG = [['ilk', 'İlkler'], ['boru', 'Trompet'], ['prog', 'Programlar'], ['seri', 'Seri'], ['tempo', 'Tempo'], ['tam', 'Tam günler'], ['toplam', 'Toplam emek'], ['vakit', 'Vakitler'], ['alan', 'Alanlar'], ['istikrar', 'Tek işte ısrar'], ['odak', 'Odak ve nefes'], ['ic', 'İç dünya'], ['ek', 'Koleksiyon'], ['gizli', 'Gizli çiniler']];
  const A = [];
  const a = (id, g, n, d, r, gl, goal, key) => A.push({ id, g, n, d, r, gl, goal, key });
  a('ilk_mucize', 'ilk', 'İlk Mucize', 'İlk görevini tamamla.', 1, 'star', 1, 'total');
  a('kendi_yolun', 'ilk', 'Kendi Yolun', 'Kendi yazdığın bir görevi tamamla.', 1, 'pen', 1, 'own');
  a('ucleme', 'ilk', 'Üçleme', 'Bir günde 3 görev tamamla.', 1, 'check', 3, 'maxday');
  a('tam_cini', 'ilk', 'Tam Çini', 'En az 3 görevli bir günün hepsini bitir.', 1, 'tulip', 1, 'perfect');
  a('kalip', 'ilk', 'Hazır Kalıp', 'Keşfet sayfasından bir rutin ekle.', 1, 'brush', 1, 'packs');
  a('sevgili_ben', 'ilk', 'Sevgili Ben', 'Günlüğüne ilk satırı yaz.', 1, 'book', 1, 'journal');
  a('derin_nefes', 'ilk', 'Derin Bir Nefes', 'Bir nefes egzersizini sonuna kadar yap.', 1, 'wind', 1, 'breath');
  a('ilk_dalis', 'ilk', 'İlk Dalış', 'Bir odak süresini tamamla.', 1, 'target', 1, 'focusN');
  a('kapsul', 'ilk', 'Zaman Kapsülü', 'Gelecekteki kendine bir mektup yaz.', 1, 'mail', 1, 'letters');
  a('kiyak', 'ilk', 'Kendine Kıyak', 'Altınlarınla kendine bir ödül al.', 1, 'gift', 1, 'bought');
  a('kural', 'ilk', 'Kural Koyan', 'Kendi başarımını tasarla.', 1, 'gem', 1, 'customs');
  a('parca', 'ilk', 'Parça Parça', 'En az 3 adımlı bir görevi bitir.', 1, 'peak', 1, 'stepped');
  [[3, 'Kıvılcım', 1], [7, 'Bir Hafta Yandı', 2], [14, 'Sönmeyen Ocak', 2], [21, 'Alışkanlık Tuttu', 3], [30, 'Bir Ay Aralıksız', 3], [50, 'Elli Gün, Elli Çini', 3], [75, 'Fırın Ustası', 4], [100, 'Yüz Günlük Ateş', 4], [150, 'Kor', 4], [200, 'İki Yüz Şafak', 4], [365, 'Güneşin Etrafında Bir Tur', 5], [500, 'Yanardağ', 5], [1000, 'Bin Bir Gün', 5]]
    .forEach(([n, t, r]) => a('seri' + n, 'seri', t, `${n} gün üst üste en az 1 görev tamamla.`, r, r >= 5 ? 'sun' : 'flame', n, 'streak'));
  [[3, 2, 'Isınma Turu', 1], [7, 2, 'Çift Vuruş', 2], [10, 2, 'On Günlük Söz', 2], [7, 3, 'Üç Kere Yedi', 2], [14, 3, 'Ritmi Buldun', 3], [21, 3, 'Metronom', 3], [30, 3, 'Saat Gibi', 3], [10, 5, 'Tam Gaz', 3], [21, 5, 'Durdurulamaz', 4], [30, 5, 'Demir İrade', 4], [50, 4, 'Çelik Zincir', 4], [100, 3, 'Yüzyıllık Çınar', 4], [14, 8, 'Fırtına', 4], [60, 6, 'Dağ Aşan', 5], [100, 5, 'Mucize Makinesi', 5], [365, 2, 'Bir Yıl Sözünde', 5]]
    .forEach(([d, m, t, r]) => a(`tempo${d}_${m}`, 'tempo', t, `${d} gün boyunca her gün en az ${m} görev tamamla.`, r, r >= 5 ? 'rocket' : r >= 4 ? 'bolt' : 'cal', d, 'run:' + m));
  [[5, 'Beş Kusursuz', 1], [10, 'Temiz İş', 2], [25, 'Usta Eli', 3], [50, 'Yarım Yüz', 3], [100, 'Çinili Köşk', 4], [250, 'Saray Duvarı', 5]].forEach(([n, t, r]) => a('tam' + n, 'tam', t, `En az 3 görevli ${n} günü eksiksiz bitir.`, r, 'tulip', n, 'perfect'));
  [[3, 'Üçü Bir Arada', 2], [7, 'Kusursuz Hafta', 3], [14, 'Çatlaksız', 4], [30, 'Kusursuz Ay', 5]].forEach(([n, t, r]) => a('tamseri' + n, 'tam', t, `${n} gün üst üste bütün görevlerini bitir (günde en az 2).`, r, 'crown', n, 'perfectRun'));
  [[10, 'Onluk', 1], [25, 'Çeyrek', 1], [50, 'Elli Elli', 1], [100, 'Yüzler Kulübü', 2], [250, 'İki Yüz Elli', 2], [500, 'Beş Yüz Fırça', 3], [1000, 'Bin Dokunuş', 4], [2500, 'Emek Dağı', 4], [5000, 'Beş Bin', 5], [10000, 'On Bin Mucize', 5]].forEach(([n, t, r]) => a('top' + n, 'toplam', t, `Toplam ${n.toLocaleString('tr-TR')} görev tamamla.`, r, r > 3 ? 'gem' : 'star', n, 'total'));
  [[5, 'Eli Çabuk', 1], [8, 'Coşkulu Gün', 2], [12, 'Karınca', 3], [16, 'Tek Kişilik Ordu', 4], [20, 'Günün Efendisi', 5]].forEach(([n, t, r]) => a('gun' + n, 'toplam', t, `Tek günde ${n} görev tamamla.`, r, 'peak', n, 'maxday'));
  [[1, 'Horozdan Önce', 1], [10, 'Sabah Kuşu', 2], [50, 'Şafak Bekçisi', 3], [150, 'Güneşi Uyandıran', 4]].forEach(([n, t, r]) => a('erken' + n, 'vakit', t, n === 1 ? 'Sabah 5 ile 8 arasında bir görev tamamla.' : `Sabah 5 ile 8 arasında ${n} görev tamamla.`, r, 'sun', n, 'early'));
  a('erkenseri7', 'vakit', 'Yedi Şafak', '7 gün üst üste sabah 9’dan önce bir görev tamamla.', 3, 'sun', 7, 'earlyRun');
  a('erkenseri30', 'vakit', 'Tan Vakti Dostu', '30 gün üst üste sabah 9’dan önce bir görev tamamla.', 5, 'sun', 30, 'earlyRun');
  a('ogle25', 'vakit', 'Güneş Tepede', 'Öğle 12 ile 14 arasında 25 görev tamamla.', 2, 'clock', 25, 'noon');
  [[10, 'Gece Kuşu', 2], [75, 'Ay Işığı Vardiyası', 3]].forEach(([n, t, r]) => a('gece' + n, 'vakit', t, `Gece 10’dan sonra ${n} görev tamamla.`, r, 'moon', n, 'late'));
  a('haftasonu', 'vakit', 'Hafta Sonu Mesaisi', '4 hafta sonunda hem cumartesi hem pazar görev tamamla.', 3, 'cal', 4, 'weekends');
  const CT = { saglik: ['Bir Yudum', 'Pınar', 'Bengisu', 'drop'], hareket: ['Kıpırtı', 'Rüzgâra Karşı', 'Maratoncu', 'run'], zihin: ['Durgun Su', 'Berrak Kafa', 'Derviş Sabrı', 'wind'], ogrenme: ['Meraklı', 'Kitap Kurdu', 'Ayaklı Kütüphane', 'book'], bakim: ['Ayna Ayna', 'Pırıl Pırıl', 'Kendinin Sultanı', 'heart'], ev: ['Derli Toplu', 'Evin Direği', 'Saray Kâhyası', 'home'], is: ['İşbaşı', 'Masa Hâkimi', 'İşin Piri', 'case'], sosyal: ['Bir Selam', 'Gönül Köprüsü', 'Mahallenin Neşesi', 'people'] };
  for (const k in CT) [10, 50, 200].forEach((n, i) => a(k + n, 'alan', CT[k][i], `${CATS[k].n} alanında ${n} görev tamamla.`, [1, 2, 4][i], CT[k][3], n, 'cat:' + k));
  a('dort_kose', 'alan', 'Dört Köşe', 'Bir günde 4 farklı alandan görev tamamla.', 2, 'target', 4, 'catsDay');
  a('alti_kose', 'alan', 'Altıgen', 'Bir günde 6 farklı alandan görev tamamla.', 3, 'gem', 6, 'catsDay');
  a('hepsinden', 'alan', 'Her Telden', '8 alanın hepsinde en az 5 görev tamamla.', 3, 'star', 8, 'cats5');
  [[7, 'Aynı Yere Yedi Çivi', 1], [21, 'Yirmi Bir', 2], [66, 'Artık Huyun', 3], [100, 'Yüzde Yüz Sen', 4], [365, 'Taşa Kazındı', 5]].forEach(([n, t, r]) => a('ayni' + n, 'istikrar', t, `Aynı görevi ${n} ayrı günde tamamla.`, r, 'loop', n, 'same'));
  [[60, 'Bir Saat Sessizlik', 1], [300, 'Beş Saat Derinde', 2], [1200, 'Yirmi Saat', 3], [6000, 'Yüz Saat', 5]].forEach(([n, t, r]) => a('odak' + n, 'odak', t, `Toplam ${n / 60} saat odaklan.`, r, 'glass', n, 'focus'));
  a('odak45', 'odak', 'Uzun Soluk', 'Tek seferde 45 dakika odaklan.', 2, 'target', 45, 'focusMax');
  a('odakgun', 'odak', 'Dört Perde', 'Bir günde 100 dakika odaklan.', 3, 'target', 100, 'focusDay');
  [[10, 'Hafif Esinti', 1], [50, 'Nefesi Geniş', 3], [200, 'Rüzgârın Sahibi', 4]].forEach(([n, t, r]) => a('nefes' + n, 'odak', t, `${n} nefes egzersizi tamamla.`, r, 'wind', n, 'breath'));
  [[7, 'Yedi Sayfa', 1], [30, 'Bir Defter', 2], [100, 'Yüz Sayfa', 3], [365, 'Hayatın Romanı', 5]].forEach(([n, t, r]) => a('gunluk' + n, 'ic', t, `${n} ayrı gün günlük yaz.`, r, 'book', n, 'journal'));
  a('ruh7', 'ic', 'Kendini Yoklayan', '7 gün üst üste ruh halini kaydet.', 2, 'heart', 7, 'moodRun');
  a('ruh30', 'ic', 'Gönül Haritası', '30 gün üst üste ruh halini kaydet.', 3, 'heart', 30, 'moodRun');
  a('mektup5', 'ic', 'Postacı', 'Gelecekteki kendine 5 mektup yaz.', 2, 'mail', 5, 'letters');
  a('mektupac', 'ic', 'Geçmişten Selam', 'Vakti gelen bir mektubu aç.', 2, 'mail', 1, 'opened');
  [[5, 'Çırak', 1], [10, 'Kalfa', 2], [20, 'Usta', 3], [35, 'Nakkaş', 4], [50, 'Başnakkaş', 5]].forEach(([n, t, r]) => a('sev' + n, 'ek', t, `${n}. seviyeye ulaş.`, r, 'crown', n, 'level'));
  [[10, 'Meraklı Gözler', 1], [60, 'Sürpriz Avcısı', 3], [200, 'Hiçbirini Kaçırmaz', 4]].forEach(([n, t, r]) => a('surp' + n, 'ek', t, `${n} günlük sürpriz tamamla.`, r, 'gift', n, 'quests'));
  a('surphep7', 'ek', 'Üçte Üç', '7 gün günün üç sürprizini de tamamla.', 2, 'gift', 7, 'questFull');
  [[1, 'Sözünün Eri', 2], [5, 'Kendi Kanunun', 3], [15, 'Çıta Hep Yukarı', 4]].forEach(([n, t, r]) => a('ozel' + n, 'ek', t, n === 1 ? 'Kendi tasarladığın bir başarımı kazan.' : `Kendi tasarladığın ${n} başarımı kazan.`, r, 'gem', n, 'customDone'));
  a('odul10', 'ek', 'Hak Ettin', 'Kendine 10 ödül al.', 3, 'coin', 10, 'bought');
  [[10, 'İlk Sıra', 1], [30, 'Duvar Yükseliyor', 2], [60, 'Çinili Oda', 3], [90, 'Çinili Konak', 4], [120, 'Mucize Sarayı', 5]].forEach(([n, t, r]) => a('duvar' + n, 'ek', t, `Duvarına ${n} çini ekle.`, r, 'home', n, 'unlocked'));
  a('boru0', 'boru', 'Borazancıbaşı', 'Trompeti kur.', 1, 'horn', 1, 'trOn');
  [[1, 'İlk Çağrı', 1], [10, 'Hazır Ol', 2], [30, 'Boru Sesi', 2], [100, 'Mehter Adımı', 3], [300, 'Sancaktar', 4], [750, 'Başkomutan', 5]].forEach(([n, t, r]) => a('boru' + n, 'boru', t, n === 1 ? 'Trompet çaldıktan sonra 45 dakika içinde bir görev bitir.' : `Trompetten sonraki 45 dakika içinde toplam ${n} görev bitir.`, r, 'horn', n, 'tr'));
  a('boru3', 'boru', 'Üç Çağrıya Üç Cevap', 'Bir günde trompetten sonra 3 görev bitir.', 3, 'horn', 3, 'trDay');
  [[3, 'Sefere Çıkan', 1], [15, 'Sefer Yorgunu', 2], [50, 'Akıncı', 3], [150, 'Fatih', 5]].forEach(([n, t, r]) => a('sefer' + n, 'ek', t, `${n} haftalık sefer tamamla.`, r, 'shield', n, 'weekly'));
  a('seferhep', 'ek', 'Üç Kale', 'Bir haftanın üç seferini de tamamla.', 2, 'shield', 1, 'weeklyFull');
  a('seferhep10', 'ek', 'Yenilmez', '10 haftanın üç seferini de tamamla.', 4, 'shield', 10, 'weeklyFull');
  [[1, 'İlk Temiz Gün', 1], [7, 'Bir Hafta Uzak', 2], [30, 'Zinciri Kıran', 3], [100, 'Özgür', 4], [365, 'Bambaşka Biri', 5]].forEach(([n, t, r]) => a('birak' + n, 'istikrar', t, `Bıraktığın bir şeyden ${n} gün uzak kal.`, r, 'leaf', n, 'quitBest'));
  a('sayim', 'ilk', 'Gün Sayan', 'Bir geri sayım ekle.', 1, 'cal', 1, 'counts');
  a('rutin5', 'ek', 'Kalıp Ustası', '5 farklı hazır rutinden görev ekle.', 2, 'brush', 5, 'packKinds');
  a('rutin12', 'ek', 'Desen Koleksiyoncusu', '12 farklı hazır rutinden görev ekle.', 3, 'brush', 12, 'packKinds');
  [[7, 'Yedi Gün Yetmez', 1], [30, 'Otuz Ayrı Gün', 2], [100, 'Yüz Ayrı Gün', 3], [365, 'Üç Yüz Altmış Beş Gün', 4], [730, 'İki Yıllık Emek', 5]].forEach(([n, t, r]) => a('gunsay' + n, 'toplam', t, `Toplam ${n} ayrı günde görev tamamla, arada boşluk olabilir.`, r, 'cal', n, 'days'));
  [[10, 'Kendi Kalemin', 1], [100, 'Kendi Destanın', 3], [500, 'Kendi Efsanen', 4]].forEach(([n, t, r]) => a('kendi' + n, 'toplam', t, `Kendi yazdığın görevlerden ${n} tane tamamla.`, r, 'pen', n, 'own'));
  [[25, 'Küçük Adımlar', 2], [100, 'Adım Adım Zirve', 3]].forEach(([n, t, r]) => a('adim' + n, 'istikrar', t, `En az 3 adımlı ${n} görev bitir.`, r, 'peak', n, 'stepped'));
  [[1, 'İlk Basamak', 1], [10, 'On Basamak', 1], [30, 'Merdivenin Yarısı', 2], [75, 'Son Kat', 3], [150, 'Kule', 4]].forEach(([n, t, r]) => a('basamak' + n, 'prog', t, `Programlarda ${n} günü tamamla.`, r, 'peak', n, 'progN'));
  [[1, 'Başladığını Bitiren', 2], [3, 'Üç Diploma', 3], [6, 'Okulun Birincisi', 4], [8, 'Bütün Yollar', 5]].forEach(([n, t, r]) => a('prog' + n, 'prog', t, n === 1 ? 'Bir programı sonuna kadar götür.' : `${n} farklı programı bitir.`, r, 'crown', n, 'progDone'));
  [[1, 'Atölye Açıldı', 1], [5, 'Desen Ustası', 2], [20, 'Kendi Müzen', 3]].forEach(([n, t, r]) => a('atolye' + n, 'ek', t, `Atölyede ${n} çini tasarla.`, r, 'brush', n, 'mine'));
  [[1, 'Sandık Gıcırtısı', 1], [30, 'Hazine Bekçisi', 2], [100, 'Hazinedar', 3], [365, 'Hazine-i Hassa', 5]].forEach(([n, t, r]) => a('sandik' + n, 'ek', t, `${n} günlük sandık aç.`, r, 'gift', n, 'chests'));
  [[10, 'Listeci', 1], [100, 'Üstünü Çizen', 2], [500, 'Liste Canavarı', 3]].forEach(([n, t, r]) => a('liste' + n, 'ek', t, `Listelerinde ${n} maddeyi bitir.`, r, 'check', n, 'listN'));
  a('tema1', 'ek', 'Yeni Bir Sır', 'Altınla bir renk teması al.', 2, 'gem', 1, 'themes');
  a('tema3', 'ek', 'Renk Koleksiyonu', 'Altınla satılan bütün renk temalarını al.', 3, 'gem', 3, 'themes');
  a('g_kul', 'gizli', 'Küllerinden', 'En az 7 gün ara verdikten sonra geri dön.', 2, 'flame', 1, 'comeback');
  a('g_nazar', 'gizli', 'Nazar Değmesin', 'Nazar boncuğun serini kurtarsın.', 2, 'eye', 1, 'frozen');
  a('g_1111', 'gizli', 'Dilek Tut', 'Saat tam 11.11’de bir görev tamamla.', 3, 'clock', 1, 'h1111');
  a('g_gece', 'gizli', 'Balkabağı', 'Gece yarısını en fazla 10 dakika geçe bir görev tamamla.', 2, 'moon', 1, 'midnight');
  a('g_son', 'gizli', 'Son Dakika', 'Günün son 10 dakikasında bir görev tamamla.', 2, 'glass', 1, 'lastmin');
  a('g_hiz', 'gizli', 'Rüzgâr Gibi', '10 dakika içinde 5 görev tamamla.', 3, 'bolt', 5, 'burst');
  a('g_yil', 'gizli', 'Yeni Sayfa', 'Yılın ilk günü bir görev tamamla.', 2, 'rocket', 1, 'newyear');
  a('g_hid', 'gizli', 'Hıdrellez Dileği', '6 Mayıs’ta bir görev tamamla.', 2, 'sprout', 1, 'hidrellez');
  a('g_cuma', 'gizli', 'Şansa İnat', 'Ayın 13’üne denk gelen bir cuma günü görev tamamla.', 2, 'question', 1, 'fri13');
  a('g_subat', 'gizli', 'Dört Yılda Bir', '29 Şubat’ta bir görev tamamla.', 5, 'gem', 1, 'feb29');
  a('g_gec', 'gizli', 'Geç Olsun Güç Olmasın', 'En az 7 gün gecikmiş bir görevi bitir.', 2, 'shield', 1, 'overdue');
  a('g_ay', 'gizli', 'Dolunay', 'Bir ayın her günü en az bir görev tamamla.', 4, 'moon', 1, 'fullmonth');
  a('g_pay', 'gizli', 'Duvarını Göster', 'Bir çinini paylaş.', 1, 'people', 1, 'shared');

  // Günün üç sürprizi. f(t): t = günün özeti
  const QUESTS = [
    { id: 'bir', n: 'Günün ilk görevini tamamla', f: t => t.done >= 1, w: t => t.due >= 1 },
    { id: 'uc', n: '3 görev tamamla', f: t => t.done >= 3, w: t => t.due >= 3 },
    { id: 'yari', n: 'Bugünkü görevlerin yarısını bitir', f: t => t.due > 0 && t.done * 2 >= t.due, w: t => t.due >= 4 },
    { id: 'hep', n: 'Bugünün çinisini tamamla', f: t => t.due > 0 && t.done >= t.due, w: t => t.due >= 2 },
    { id: 'ogleden', n: 'Öğleden önce bir görev bitir', f: t => t.am >= 1, w: t => t.due >= 1 && t.hour < 11 },
    { id: 'aksamki', n: 'Akşam 6’dan sonra bir görev bitir', f: t => t.pm >= 1, w: t => t.due >= 2 },
    { id: 'iki', n: 'İki farklı alandan görev bitir', f: t => t.cats >= 2, w: t => t.dueCats >= 2 },
    { id: 'nefes', n: 'Bir nefes egzersizi yap', f: t => t.breath >= 1, go: 'breath' },
    { id: 'odak', n: '10 dakika odaklan', f: t => t.focus >= 10, go: 'focus' },
    { id: 'ruh', n: 'Ruh halini kaydet', f: t => t.mood, go: 'journal' },
    { id: 'yaz', n: 'Günlüğüne bir şey yaz', f: t => t.wrote, go: 'journal' },
    { id: 'yeni', n: 'Yeni bir görev ekle', f: t => t.added >= 1, go: 'add' }
  ];
  // Haftanın seferleri. v(w): haftanın özeti, g(d): planlanan görev sayısına göre hedef
  const WEEKLY = [
    { id: 'top', n: g => `Bu hafta ${g} görev bitir`, v: w => w.total, g: d => Math.max(5, Math.round(d * .6)) },
    { id: 'gun', n: g => `${g} ayrı gün görev bitir`, v: w => w.days, g: () => 5 },
    { id: 'tam', n: g => `${g} günün çinisini tamamla`, v: w => w.perfect, g: () => 3 },
    { id: 'odak', n: g => `${g} dakika odaklan`, v: w => w.focus, g: () => 60 },
    { id: 'alan', n: g => `${g} farklı alandan görev bitir`, v: w => w.cats, g: () => 4 },
    { id: 'yaz', n: g => `${g} gün günlüğünü doldur`, v: w => w.journal, g: () => 4 },
    { id: 'nefes', n: g => `${g} nefes egzersizi yap`, v: w => w.breath, g: () => 4 },
    { id: 'cok', n: g => `${g} gün en az 3 görev bitir`, v: w => w.three, g: () => 4 }
  ];
  // Programlar: her adım bir gün. Gün atlanırsa program bekler, sıfırlanmaz.
  const PROGS = [
    { id: 'sakin', n: 'Yedi günde sakinlik', g: 'wind', c: 2, d: ['Üç dakika hiçbir şey yapmadan otur.', 'Bir öğünü telefonsuz ye.', 'Nefes egzersizini bir kez yap.', 'On dakika müziksiz yürü.', 'Kafanı kurcalayan üç şeyi yaz.', 'Yatmadan yarım saat önce ekranı bırak.', 'Bugün bir şeye “hayır” de, bir şeye yer aç.'] },
    { id: 'ev', n: 'Yedi günde derli toplu ev', g: 'home', c: 1, d: ['Tek bir çekmeceyi boşalt ve düzenle.', 'Giymediğin beş parçayı ayır.', 'Mutfak tezgâhını tamamen temizle.', 'Buzdolabında tarihi geçenleri at.', 'Banyodaki bitmiş şişeleri topla.', 'Masanın üstünde sadece kullandıklarını bırak.', 'Ayırdıklarını ver, bağışla ya da geri dönüştür.'] },
    { id: 'ekran', n: 'On günde az ekran', g: 'eye', c: 3, d: ['Bugünkü ekran sürene bak, bir yere yaz.', 'Üç uygulamanın bildirimini kapat.', 'Telefonu yatak odasının dışında şarj et.', 'İlk yarım saati telefonsuz geçir.', 'En çok vakit yiyen uygulamayı ana ekrandan kaldır.', 'Yemeklerde telefonu başka odaya koy.', 'Telefonu eline her alışında “neden” diye sor.', 'Bir saatini kitap, sohbet ya da yürüyüşe ver.', 'Bugün o uygulamaya hiç girme.', 'Ekran sürene yeniden bak ve ilk günle karşılaştır.'] },
    { id: 'kitap', n: 'On dört günde okuma alışkanlığı', g: 'book', c: 3, d: ['Okumak istediğin kitabı seç ve görünür bir yere koy.', 'İki sayfa oku.', 'Üç sayfa oku.', 'Beş sayfa oku.', 'Aynı saatte beş sayfa oku.', 'Yedi sayfa oku.', 'Sevdiğin bir cümleyi not et.', 'Sekiz sayfa oku.', 'On sayfa oku.', 'Dışarıda bir yerde on sayfa oku.', 'On iki sayfa oku.', 'Okuduğunu birine anlat.', 'On beş sayfa oku.', 'Yirmi sayfa oku ve sıradaki kitabı seç.'] },
    { id: 'hareket', n: 'On dört günde harekete geç', g: 'run', c: 4, d: ['Beş dakika yürü.', 'Beş dakika esne.', 'On dakika yürü.', 'Merdiveni kullan.', 'On beş dakika yürü.', 'On dakika esne, dinlen.', 'Sevdiğin üç şarkıda dans et.', 'On beş dakika tempolu yürü.', 'Beş çömelme, beş duvar şınavı.', 'Yirmi dakika yürü.', 'On dakika esne, dinlen.', 'On çömelme, on duvar şınavı.', 'Yirmi beş dakika yürü.', 'Otuz dakika yürü. Başardın.'] },
    { id: 'erteleme', n: 'On günde ertelemeye son', g: 'bolt', c: 5, d: ['Ertelediğin on şeyi yaz.', 'Listeden iki dakikalık bir işi hemen bitir.', 'En büyük işi üç parçaya böl.', 'İlk parçaya sadece beş dakika ver.', 'Bir odak süresi tamamla.', 'Günün en zor işini ilk sıraya koy.', 'Ertelediğin bir telefonu ya da mesajı hallet.', 'İki odak süresi tamamla.', 'Listeden artık gerekmeyenleri sil.', 'Büyük işin son parçasını bitir.'] },
    { id: 'iyilik', n: 'Yedi günde yedi iyilik', g: 'heart', c: 4, d: ['Birine içten bir teşekkür et.', 'Uzun süredir konuşmadığın birine yaz.', 'Evde bir işi kimse istemeden yap.', 'Bir hayvana su ya da mama ver.', 'Birini sözünü kesmeden dinle.', 'Kendine de nazik ol: bugün kendini eleştirme.', 'Birine küçük bir sürpriz yap.'] },
    { id: 'yirmibir', n: 'Yirmi bir günde kendini tanı', g: 'tulip', c: 5, d: ['Seni mutlu eden beş şeyi yaz.', 'Bugün enerjini en çok ne aldı?', 'Çocukken neyi severdin?', 'En son ne zaman gurur duydun?', 'Üç güçlü yanını yaz.', 'Geliştirmek istediğin bir şeyi seç.', 'Hayalindeki sıradan bir günü anlat.', 'Sana iyi gelen üç kişiyi yaz.', 'Neye gereğinden fazla “evet” diyorsun?', 'Seni dinlendiren bir şey yap.', 'En iyi dersini hangi hatadan aldın?', 'Bugün ilk kez bir şey dene.', 'Bir korkunu kâğıda dök.', 'O korkuya doğru küçücük bir adım at.', 'Bir alışkanlığını neden sürdürdüğünü düşün.', 'Hayran olduğun birinin bir özelliğini yaz.', 'Bugün o özelliği dene.', 'Beş yıl sonraki halinden ne isterdin?', 'Kendine bir söz ver ve yaz.', 'Bu günlerde ne değişti?', 'Gelecekteki kendine bir mektup yaz.'] }
  ];
  const SOUNDS = [['hucum', 'Hücum'], ['kisa', 'Kısa'], ['kraliyet', 'Kraliyet'], ['zafer', 'Zafer']];
  const TITLES = [[1, 'Meraklı'], [3, 'Hevesli'], [5, 'Çırak'], [8, 'Eli yatkın'], [10, 'Kalfa'], [15, 'Kıdemli kalfa'], [20, 'Usta'], [27, 'Ustabaşı'], [35, 'Nakkaş'], [50, 'Başnakkaş'], [75, 'Mucize ustası']];
  const LINES = ['Büyük duvar da tek çiniyle başlar.', 'Bugün az olsun, ama olsun.', 'Başlamak için iyi hissetmen gerekmiyor.', 'Dün geçti. Fırça bugün senin elinde.', 'Kusursuz değil, devamlı.', 'Beş dakika da sayılır.', 'En zor yaprak ilk yapraktır.', 'Yavaş gitmek durmak değildir.', 'Kendine verdiğin söz de sözdür.', 'Bugünkü sen, yarınki sana hediye bırakıyor.', 'Küçük işler birikir.', 'Bir işi bitir, bir nefes al.', 'Zor geldiyse ikiye böl.', 'Mola da planın parçası.', 'Kimseyle yarışmıyorsun.', 'Bir tanesini şimdi yap, gerisine sonra bakarız.', 'Ara verdiysen dönmek yeter, telafi gerekmez.', 'Motivasyon gelmezse alışkanlık gelir.', 'Yapılmış, mükemmelden iyidir.', 'Bugün hangi yaprağı boyuyoruz?'];
  const ASK = ['Bugün seni ne gülümsetti?', 'Bugün neyi başardın, küçük de olsa?', 'Şu an aklını en çok ne meşgul ediyor?', 'Bugün kime teşekkür etmek isterdin?', 'Yarının bir şeyi güzel olacaksa ne olsun?', 'Bugün kendine nasıl davrandın?', 'Bugün ne öğrendin?', 'Neyi bırakmak seni hafifletirdi?', 'Son zamanlarda seni ne şaşırttı?', 'Bugünü bir renkle anlatsan hangi renk olurdu?', 'Enerjini ne artırdı, ne azalttı?', 'Bir yıl önceki sen bugünü görse ne derdi?'];
  const MOODS = [['😞', 'Kötü'], ['😕', 'Keyifsiz'], ['😐', 'İdare eder'], ['🙂', 'İyi'], ['😄', 'Harika']];
  const SHOP = [['🍫', 'Sevdiğin tatlı', 80], ['📺', 'Bir bölüm dizi', 60], ['☕', 'Dışarıda bir kahve', 120], ['🎮', 'Bir saat oyun', 100], ['🛋️', 'Hiçbir şey yapmadan yarım gün', 300]];
  const THEMES = [['kobalt', 'Kobalt', 1], ['firuze', 'Firuze', 3], ['mercan', 'Mercan', 6], ['zumrut', 'Zümrüt', 10], ['patlican', 'Patlıcan', 15], ['gul', 'Gül kurusu', 0, 300], ['orman', 'Çam', 0, 500], ['fume', 'Füme', 0, 800]];
  G.D = { PROGS, WEEKLY, SOUNDS, CATS, SLOTS, GUESS, EMOJI, PACKS, RAR, AG, A, QUESTS, TITLES, LINES, ASK, MOODS, SHOP, THEMES };
})(typeof window !== 'undefined' ? window : globalThis);
