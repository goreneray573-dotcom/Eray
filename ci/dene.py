import io, os, random, re, subprocess, sys, time, traceback
sys.path.insert(0, os.path.dirname(__file__))
import uiautomator2 as u2
from PIL import Image, ImageDraw
from es import Peer, unb
from hat import Hat
PKG = 'com.eray.borazan'; os.makedirs('ekran', exist_ok=True); bad = []; n = [0]
def adb(*a, t=60):
    r = subprocess.run(['adb', *a], capture_output=True, text=True, timeout=t); return r.stdout + r.stderr
sh = lambda c, t=60: adb('shell', c, t=t)
def ok(name, v):
    print(('GEÇTİ ' if v else 'KALDI ') + name, flush=True)
    if not v: bad.append(name); shot('HATA_' + re.sub(r'\W+', '_', name)[:40])
    return v
def shot(name):
    n[0] += 1
    with open('ekran/%02d_%s.png' % (n[0], name), 'wb') as f: f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
def horns(): return sh("logcat -d -s Borazan:I | grep -c 'TROMPET'").strip().split('\n')[-1]
def wait_horn(before, sec=60):
    end = time.time() + sec
    while time.time() < end:
        if int(horns() or 0) > int(before or 0): return True
        time.sleep(1)
    return False
def has(d, sec=25, **k): return d(**k).wait(timeout=sec)
def see(d, t, sec=30): return has(d, sec, textContains=t)

def aramalar(d, p, D, S):
    sig = lambda cid, a, sec=30: p.wait(lambda j: j['t'] == 'call' and j['p']['a'] == a and (cid is None or j['p']['c'] == cid), sec)
    if 'mInputShown=true' in sh('dumpsys input_method'): d.press('back')
    time.sleep(1); shot('ozel_sohbet')
    def log(*t):
        l = [x for x in sh('logcat -d -s Borazan').split('\n') if any(k in x for k in t)]; return l[-1] if l else ''
    # 1) Giden arama, doğrudan bağlantı
    d(description='Sesli ara').click(); r = sig(None, 'ring'); ok('giden arama karşıya ulaştı', r); cid = r['p']['c']
    p.call(D, cid, 'ringing'); ok('çalıyor yazısı', see(d, 'Çalıyor', 15)); shot('arama_giden'); p.call(D, cid, 'acc'); o = sig(cid, 'offer', 25); ok('bağlantı teklifi', o); sd = o['p']['sdp']; print('TEKLİF ADRESLERİ', re.findall(r'a=candidate.*', sd)); ok('teklifte telefonun adresi var', 'typ host' in sd); ok('teklifte dış adres var', 'typ srflx' in sd)
    hat = Hat(); p.call(D, cid, 'answer', sdp=hat.reply(o['p']['sdp'])); ok('görüşme bağlandı', see(d, '0:0', 20)); time.sleep(5)
    print('karşıya gelen ses karesi:', hat.n); ok('ses karşıya gidiyor', hat.n > 100); x = log('alınan paket'); print(x); ok('ses telefona geliyor', int((re.findall(r'paket: (\d+)', x) or [0])[-1]) > 50)
    print('SÜRE2', '\n'.join(x for x in sh('logcat -d -s Borazan').split('\n') if any(k in x for k in ('← acc','→ offer','← answer','adres', 'doğrudan','bağlandı, yedek'))))
    ok('görüşme servisi', 'CallService' in sh(f'dumpsys activity services {PKG}')); d(description='Sessiz').click(); time.sleep(.5); d(description='Hoparlör').click(); time.sleep(1); shot('gorusme')
    d(description='Küçült').click(); ok('küçültme şeridi', see(d, 'Aramaya dön', 10)); time.sleep(1); shot('serit'); d(text='Aramaya dön').click(); time.sleep(1.5)
    d(description='Kapat').click(); ok('kapatma karşıya gitti', sig(cid, 'end')); ok('arama kaydı', see(d, 'Sesli arama · 0:', 15)); hat.close(); time.sleep(3)
    ok('ses kipi normale döndü', 'MODE_IN_COMMUNICATION' not in ''.join(re.findall(r'mode \(internal\).*|Mode : .*|- mode.*', sh('dumpsys audio'))[:3]))
    # 2) Gelen arama: ekran kapalı, uygulama arkada
    d.press('home'); d.screen_off(); time.sleep(4); h = horns(); cid = os.urandom(8).hex(); p.call(D, cid, 'ring'); ok('ekran kapalıyken arama çalıyor', wait_horn(h, 30)); ok('çalıyor bilgisi', sig(cid, 'ringing'))
    ok('arama ekranı kendiliğinden açıldı', see(d, 'Seni arıyor', 15)); ok('ekran yandı', 'mWakefulness=Awake' in sh('dumpsys power')); time.sleep(6); ok('trompet cevaplanana dek çalıyor', 'geri verildi' not in log('TROMPET', 'geri verildi')); shot('arama_gelen')
    d(description='Cevapla').click(); ok('cevap karşıya gitti', sig(cid, 'acc')); hat = Hat(); p.call(D, cid, 'offer', sdp=hat.offer()); w = sig(cid, 'answer', 25); ok('bağlantı cevabı', w); ok('cevapta telefonun adresi var', 'typ host' in w['p']['sdp']); hat.answer(w['p']['sdp'])
    ok('gelen görüşme bağlandı', see(d, '0:0', 20)); time.sleep(4); ok('gelen görüşmede ses', hat.n > 80 and 'paket' in log('alınan paket')); print('kare:', hat.n); p.call(D, cid, 'end'); ok('karşı kapatınca bitti', see(d, 'Görüşme bitti', 10)); hat.close(); time.sleep(3)
    # 3) Doğrudan bağlantı kurulamıyor: yedek hat
    d.screen_on(); d.unlock(); d.app_start(PKG); time.sleep(2); d(description='Sesli ara').click(); time.sleep(3); r = [j for j in p.got if j['t'] == 'call' and j['p']['a'] == 'ring'][-1]; cid = r['p']['c']
    p.relay_on(D, cid, S, False); p.call(D, cid, 'acc'); ok('yedek hatta geçiş', sig(cid, 'relay', 30)); ok('yedek hatta görüşme', see(d, 'Yedek hat', 20)); n0 = p.rn; time.sleep(8); print('yedek paket/sn: %.1f, kare boyu %s' % ((p.rn - n0) / 8, p.rb)); ok('yedek hatta ses akıyor', p.rn - n0 > 50); print(log('yedek paket')); ok('yedek ses telefona dönüyor', log('yedek paket')); shot('yedek')
    d(description='Kapat').click(); time.sleep(3)
    # 3b) Telefonun canlı hattı tümüyle kesik (kullanıcının yaşadığı durum): sinyaller ntfy'den gider, görüşme yine bağlanır
    p.nt(D); time.sleep(3); adb('root'); time.sleep(6); adb('wait-for-device'); see(d, 'Mehmet', 20)
    kes = lambda x: sh('; '.join(f'{b} -{x} OUTPUT -p tcp --dport {q} -j DROP' for b in ('iptables', 'ip6tables') for q in (8883, 8084)))
    print('kesme:', kes('I'), sh('iptables -L OUTPUT -n | grep -c DROP')); k0 = len(p.got); d(description='Sesli ara').click(); time.sleep(6)
    y = [j for j in p.got[k0:] if j['t'] == 'call' and j['p']['a'] == 'ring']; ok('hat kesikken arama ulaştı', y); cid = y[-1]['p']['c']; print('geldiği yol:', y[-1]['how']); p.call(D, cid, 'acc', 'ntfy'); o = sig(cid, 'offer', 25); ok('hat kesikken teklif geldi', o); print('yol:', o and o['how'])
    hat = Hat(); p.call(D, cid, 'answer', 'ntfy', sdp=hat.reply(o['p']['sdp'])); ok('hat kesikken görüşme bağlandı', see(d, '0:0', 20)); time.sleep(4); print('kare', hat.n); ok('hat kesikken ses gidiyor', hat.n > 80)
    shot('kesik_hat'); d(description='Kapat').click(); kes('D'); time.sleep(20); hat.close(); print('\n'.join(x[33:] for x in sh('logcat -d -s Borazan').split('\n') if 'mqtt b' in x or 'canlı hat' in x))
    # 4) Cevapsız ve reddetme
    d.press('home'); cid = os.urandom(8).hex(); p.call(D, cid, 'ring'); sig(cid, 'ringing'); time.sleep(3); shot('arama_bildirim'); p.call(D, cid, 'end'); time.sleep(3); ok('cevapsız arama bildirimi', 'Cevapsız sesli arama' in sh('dumpsys notification --noredact'))
    cid = os.urandom(8).hex(); p.call(D, cid, 'ring'); sig(cid, 'ringing'); time.sleep(1); d.open_notification(); time.sleep(1.5)
    b = d(textMatches='(?i)decline|reddet'); b.click() if b.exists else sh(f'am start -n {PKG}/.CallActivity'); ok('reddetme karşıya gitti', sig(cid, 'dec', 15)); d.press('home'); time.sleep(3)
    d.app_start(PKG); time.sleep(2); shot('arama_kayitlari')

def main():
    print(adb('install', '-r', 'Borazan.apk', t=180)); sh('logcat -G 4M; settings put global hide_error_dialogs 1; am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS'); time.sleep(20); d = u2.connect(); d.implicitly_wait(15)
    d.app_start(PKG); ok('ad ekranı', see(d, 'Adını yaz')); time.sleep(1); shot('ad')
    d(className='android.widget.EditText').click(); d.send_keys('Ayşe Yılmaz'); time.sleep(1)
    if not d(textContains='Ayşe Yılmaz').exists: d(className='android.widget.EditText').click(); time.sleep(2); d.send_keys('Ayşe Yılmaz'); time.sleep(1)
    d.press('back') if d(textContains='Devam et').exists is False else None
    if not d(text='Devam et').exists: d.swipe_ext('up')
    d(text='Devam et').click(); ok('izin ekranı', see(d, 'Trompet hiç susmasın')); time.sleep(1); shot('izin')
    sh(f'pm grant {PKG} android.permission.POST_NOTIFICATIONS'); sh(f'pm grant {PKG} android.permission.RECORD_AUDIO'); sh(f'dumpsys deviceidle whitelist +{PKG}')
    h = horns(); d(textContains='Trompeti dene').click(); ok('trompet denemesi', wait_horn(h, 10)); time.sleep(3)
    if not d(text='Sohbete başla').exists: d.swipe_ext('up')
    d(text='Sohbete başla').click(); ok('ana ekran', see(d, 'Meydan')); time.sleep(2); shot('ana_bos')
    ok('servis ayakta', 'isForeground=true' in sh(f'dumpsys activity services {PKG}'))

    abc = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'; code = '-'.join(''.join(random.choice(abc) for _ in range(4)) for _ in range(4))
    p = Peer('Mehmet', '🦁', 2); z = Peer('Zeynep', '🦋', 5); T = p.join(code); z.join(code)
    d(description='Yeni oda').click(); d(text='Koda katıl').click(); d(className='android.widget.EditText').click()
    d.send_keys(f'Borazan\'da “Hafta Sonu” odama katıl! Kod: {code}'); time.sleep(1); shot('koda_katil')
    if not d(text='Odaya gir').exists: d.press('back')
    d(text='Odaya gir').click()
    for _ in range(4):
        time.sleep(3)
        if not d(text='Odaya gir').exists: break
        d(text='Odaya gir').click()
    ok('odaya girildi', see(d, 'Hafta Sonu'))
    ok('katıldı haberi karşıya gitti', p.wait(lambda j: j['t'] == 'hi', 60))

    m1 = p.text(T, 'Selam Ayşe! Cumartesi maça geliyor musun? ⚽', r=None) ; ok('gelen mesaj görünür (MQTT)', see(d, 'Cumartesi maça'))
    ok('gönderenin adı üstte', d(text='Mehmet').exists)
    via = z.text(T, 'Ben de varım! Biletlere *buradan* bakın: https://example.com/mac', 'ntfy')
    if via: ok('gelen mesaj görünür (ntfy)', see(d, 'Ben de varım', 60))
    else: z.text(T, 'Ben de varım! Biletlere *buradan* bakın: https://example.com/mac')
    box = d(className='android.widget.EditText'); box.click(); d.send_keys('Harika, geliyorum! Şöyle ıslak çimde güzel bir maç özledim 😄'); time.sleep(.5); d(description='Gönder').click()
    j = p.wait(lambda j: j['t'] == 'msg' and 'ıslak' in j['p']['x'], 60); ok('giden mesaj karşıya ulaştı, ad doğru', j and j['n'] == 'Ayşe Yılmaz')
    if j: p.send(T, 'react', dict(r=j['i'], e='🔥')); z.send(T, 'react', dict(r=j['i'], e='❤️')); p.send(T, 'rcpt', dict(rd=j['s']))
    ok('okundu işareti', has(d, 30, description='Okundu')); ok('tepki', see(d, 'Mehmet', 20))
    nt = p.wait(lambda j: j['t'] == 'rcpt', 20); ok('okundu bilgisi karşıya gidiyor', nt)
    p.send(T, 'msg', dict(k='poll', x='Saat kaçta buluşalım?', e=dict(o=['14:00', '15:30', '17:00']))); ok('anket', see(d, 'Saat kaçta')); time.sleep(1); d(text='15:30').click()
    ok('oy karşıya gitti', p.wait(lambda j: j['t'] == 'vote' and j['p']['o'] == 1, 30))
    pic = Image.new('RGB', (1200, 800)); g = ImageDraw.Draw(pic)
    for y in range(800): g.line([(0, y), (1200, y)], (255 - y // 6, 170 - y // 8, 90 + y // 7))
    g.ellipse((760, 180, 940, 360), (255, 240, 190)); g.polygon([(0, 800), (350, 380), (700, 800)], (70, 45, 110)); g.polygon([(400, 800), (850, 460), (1200, 800)], (45, 28, 80))
    b = io.BytesIO(); pic.save(b, 'JPEG', quality=85); up = z.file(T, 'img', b.getvalue(), dict(n='dag.jpg', m='image/jpeg', w=1200, h=800), 'Geçen haftadan 🌄')
    if up: ok('fotoğraf indi', has(d, 40, description='Fotoğraf'))
    p.send(T, 'typ', {}, 'live'); ok('yazıyor bilgisi', see(d, 'yazıyor', 6)); d.press('back') if 'mInputShown=true' in sh('dumpsys input_method') else None; time.sleep(1); shot('sohbet_acik')
    if up: d(description='Fotoğraf').click(); time.sleep(1.5); shot('foto'); d.press('back'); time.sleep(1)
    d(textContains='Ben de varım').long_click(); ok('mesaj menüsü', see(d, 'Yanıtla')); time.sleep(1); shot('menu'); d(text='Yanıtla').click(); time.sleep(1); d.send_keys('Süper'); d(description='Gönder').click()
    ok('yanıt', p.wait(lambda j: j['t'] == 'msg' and j['p']['e'].get('r', {}).get('id'), 30))
    d(description='Ses kaydet').click(); time.sleep(3); shot('kayit'); d(description='Gönder').click(); v = p.wait(lambda j: j['t'] == 'msg' and j['p']['k'] == 'voice', 60)
    print('sesli mesaj:', bool(v)); time.sleep(1); d(description='Emoji').click(); time.sleep(1.5); shot('emoji'); d.press('back'); time.sleep(.5)

    # Özel mesaj
    me = p.wait(lambda j: j['t'] == 'msg'); S = p.dm_secret(unb(me['k'])); D = p.join(S); p.send(T, 'dm', dict(to=me['uid'])); time.sleep(4)
    h = horns(); p.text(D, 'Bu aramızda kalsın, Zeynep\'e sürpriz var 🤫'); ok('başka sohbetteyken trompet', wait_horn(h, 30))
    d(description='Geri').click(); ok('özel sohbet açıldı', see(d, 'aramızda kalsın')); time.sleep(4); shot('ana_dolu')
    d(textContains='aramızda kalsın').click(); time.sleep(1); d(className='android.widget.EditText').click(); d.send_keys('Tamamdır'); d(description='Gönder').click()
    ok('özel yanıt ulaştı', p.wait(lambda j: j['topic'] == D and j['p'].get('x') == 'Tamamdır', 40))
    aramalar(d, p, D, S)
    if d(description='Geri').exists: d(description='Geri').click()

    # İnternetsiz gönderme
    d(textContains='Hafta Sonu').click(); sh('svc wifi disable; svc data disable'); time.sleep(4); d(className='android.widget.EditText').click(); d.send_keys('internetsiz yazdim'); d(description='Gönder').click()
    ok('bekliyor işareti', has(d, 10, description='Bekliyor')); sh('svc wifi enable; svc data enable'); ok('internet gelince gitti', p.wait(lambda j: j['p'].get('x') == 'internetsiz yazdim', 120))

    # Ekran kapalı + derin uyku
    d.press('home'); time.sleep(1); v0 = re.findall(r'volume is (\d+)', sh('cmd media_session volume --stream 4 --get'))[-1]; d.screen_off(); sh('dumpsys battery unplug; dumpsys deviceidle enable; dumpsys deviceidle force-idle'); time.sleep(20)
    print('uyku:', sh('dumpsys deviceidle get deep').strip(), '| ekran:', re.findall(r'mWakefulness=\w+', sh('dumpsys power'))[:1])
    print(sh('logcat -d -s Borazan | tail -25'))
    h = horns(); t0 = time.time(); p.text(T, 'Uyuyor musun? Maç başlıyor!'); v = wait_horn(h, 60); print('gecikme ~%.1f sn' % (time.time() - t0)); ok('ekran kapalı ve uykudayken trompet', v); ok('gecikme 10 sn altında', time.time() - t0 < 10)
    print(sh("logcat -d -s Borazan:I | grep TROMPET | tail -1")); ok('en yüksek ses', re.search(r'ses (\d+)/\1\b', sh("logcat -d -s Borazan:I | grep TROMPET | tail -1")))
    ok('bildirim var', 'Mehmet' in sh('dumpsys notification --noredact')); time.sleep(9); vol = sh('cmd media_session volume --stream 4 --get'); print(vol, sh("logcat -d -s Borazan:I | grep 'geri verildi' | tail -1")); ok('ses eski düzeyine döndü', f'volume is {v0} ' in vol and v0 != '7')
    sh('dumpsys deviceidle unforce; dumpsys battery reset'); d.screen_on(); time.sleep(2); shot('kilit'); d.unlock(); d.open_notification(); time.sleep(2); shot('bildirim'); d.press('back')

    # Son uygulamalardan silme
    sh(f'am stack list'); d.press('recent'); time.sleep(2); d.swipe(.5, .5, .5, .05, .15); time.sleep(6); h = horns(); p.text(T, 'Uygulama kapalıyken deneme'); ok('listeden silinince trompet', wait_horn(h, 40))

    # Ayarlar + koyu tema
    d.app_start(PKG); see(d, 'Meydan'); 
    if d(description='Geri').exists: d(description='Geri').click()
    time.sleep(1); d.click(.93, .085); ok('ayarlar', see(d, 'Yeni mesajda trompet')); shot('ayarlar'); d.swipe_ext('up'); time.sleep(1); d(text='Koyu').click(); time.sleep(1); shot('ayarlar_koyu')
    d.press('back'); time.sleep(1); shot('ana_koyu'); d(textContains='Hafta Sonu').click(); time.sleep(2); shot('sohbet_koyu'); d(textContains='Hafta Sonu').click(); ok('oda bilgisi', see(d, 'Davet kodu')); shot('oda')

    # Yeniden başlatma: telefon kapalıyken atılan mesaj açılınca gelir
    adb('reboot'); time.sleep(8); p.text(T, 'Telefonun kapalıyken yazdım'); p.text(T, 'Telefonun kapalıyken yazdım (2)', 'ntfy')
    adb('wait-for-device', t=240)
    for _ in range(120):
        if sh('getprop sys.boot_completed').strip() == '1': break
        time.sleep(2)
    sh('svc power stayon true; input keyevent 82'); ok('yeniden açılınca kendiliğinden trompet', wait_horn('0', 150)); print(sh('logcat -d -s Borazan | tail -15'))
def dump():
    import base64, glob
    for f in sorted(glob.glob('ekran/*.png')):
        try:
            im = Image.open(f).convert('RGB'); im = im.resize((432, im.height * 432 // im.width)); b = io.BytesIO(); im.save(b, 'JPEG', quality=72)
            print('RESIM', os.path.basename(f)[:-4], base64.b64encode(b.getvalue()).decode(), flush=True)
        except Exception as e: print('resim yok', f, e)
try: main()
except Exception: traceback.print_exc(); bad.append('betik durdu'); shot('durdu')
c = sh('logcat -d -b crash'); 
if PKG in c: print(c[-6000:]); bad.append('çökme')
print(sh('logcat -d -s Borazan | tail -40'))
dump(); print('SONUÇ:', 'HEPSİ GEÇTİ' if not bad else bad); sys.exit(1 if bad else 0)
