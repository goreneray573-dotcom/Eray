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
    p.call(D, cid, 'ringing'); ok('çalıyor yazısı', see(d, 'Çalıyor', 15)); shot('arama_giden'); p.call(D, cid, 'acc'); o = sig(cid, 'offer', 25); ok('bağlantı teklifi', o)
    hat = Hat(); p.call(D, cid, 'answer', sdp=hat.reply(o['p']['sdp'])); ok('görüşme bağlandı', see(d, '0:0', 20)); time.sleep(5)
    print('karşıya gelen ses karesi:', hat.n); ok('ses karşıya gidiyor', hat.n > 100); x = log('alınan paket'); print(x); ok('ses telefona geliyor', int((re.findall(r'paket: (\d+)', x) or [0])[-1]) > 50)
    ok('görüşme servisi', 'CallService' in sh(f'dumpsys activity services {PKG}')); d(description='Sessiz').click(); time.sleep(.5); d(description='Hoparlör').click(); time.sleep(1); shot('gorusme')
    d(description='Küçült').click(); ok('küçültme şeridi', see(d, 'Aramaya dön', 10)); time.sleep(1); shot('serit'); d(text='Aramaya dön').click(); time.sleep(1.5)
    d(description='Kapat').click(); ok('kapatma karşıya gitti', sig(cid, 'end')); ok('arama kaydı', see(d, 'Sesli arama · 0:', 15)); hat.close(); time.sleep(3)
    ok('ses kipi normale döndü', 'MODE_IN_COMMUNICATION' not in ''.join(re.findall(r'mode \(internal\).*|Mode : .*|- mode.*', sh('dumpsys audio'))[:3]))
    # 2) Gelen arama: ekran kapalı, uygulama arkada
    d.press('home'); d.screen_off(); time.sleep(4); h = horns(); cid = os.urandom(8).hex(); p.call(D, cid, 'ring'); ok('ekran kapalıyken arama çalıyor', wait_horn(h, 30)); ok('çalıyor bilgisi', sig(cid, 'ringing'))
    ok('arama ekranı kendiliğinden açıldı', see(d, 'Seni arıyor', 15)); ok('ekran yandı', 'mWakefulness=Awake' in sh('dumpsys power')); time.sleep(6); ok('trompet cevaplanana dek çalıyor', 'geri verildi' not in log('TROMPET', 'geri verildi')); shot('arama_gelen')
    d(description='Cevapla').click(); ok('cevap karşıya gitti', sig(cid, 'acc')); hat = Hat(); p.call(D, cid, 'offer', sdp=hat.offer()); w = sig(cid, 'answer', 25); ok('bağlantı cevabı', w); hat.answer(w['p']['sdp'])
    ok('gelen görüşme bağlandı', see(d, '0:0', 20)); time.sleep(4); ok('gelen görüşmede ses', hat.n > 80 and 'paket' in log('alınan paket')); print('kare:', hat.n); p.call(D, cid, 'end'); ok('karşı kapatınca bitti', see(d, 'Görüşme bitti', 10)); hat.close(); time.sleep(3)
    # 3) Doğrudan bağlantı kurulamıyor: yedek hat
    d.screen_on(); d.unlock(); d.app_start(PKG); time.sleep(2); d(description='Sesli ara').click(); time.sleep(3); r = [j for j in p.got if j['t'] == 'call' and j['p']['a'] == 'ring'][-1]; cid = r['p']['c']
    p.relay_on(D, cid, S, False); p.call(D, cid, 'acc'); ok('yedek hatta geçiş', sig(cid, 'relay', 30)); ok('yedek hatta görüşme', see(d, 'Yedek hat', 20)); n0 = p.rn; time.sleep(8); print('yedek paket/sn: %.1f, kare boyu %s' % ((p.rn - n0) / 8, p.rb)); ok('yedek hatta ses akıyor', p.rn - n0 > 80); print(log('yedek paket')); ok('yedek ses telefona dönüyor', log('yedek paket')); shot('yedek')
    d(description='Kapat').click(); time.sleep(3)
    # 4) Cevapsız ve reddetme
    d.press('home'); cid = os.urandom(8).hex(); p.call(D, cid, 'ring'); sig(cid, 'ringing'); time.sleep(3); shot('arama_bildirim'); p.call(D, cid, 'end'); time.sleep(3); ok('cevapsız arama bildirimi', 'Cevapsız sesli arama' in sh('dumpsys notification --noredact'))
    cid = os.urandom(8).hex(); p.call(D, cid, 'ring'); sig(cid, 'ringing'); time.sleep(1); d.open_notification(); time.sleep(1.5)
    b = d(textMatches='(?i)decline|reddet'); b.click() if b.exists else sh(f'am start -n {PKG}/.CallActivity'); ok('reddetme karşıya gitti', sig(cid, 'dec', 15)); d.press('home'); time.sleep(3)
    d.app_start(PKG); time.sleep(2); shot('arama_kayitlari')

def main():
    print(adb('install', '-r', 'Borazan.apk', t=180)); sh('logcat -G 4M; settings put global hide_error_dialogs 1; am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS'); time.sleep(20); d = u2.connect(); d.implicitly_wait(15)
    d.app_start(PKG); ok('ad ekranı', see(d, 'Adını yaz')); time.sleep(1); shot('ad')
    d(className='android.widget.EditText').click(); d.send_keys('Ayşe Yılmaz'); time.sleep(1); d.press('back') if d(textContains='Devam et').exists is False else None
    if not d(text='Devam et').exists: d.swipe_ext('up')
    d(text='Devam et').click(); ok('izin ekranı', see(d, 'Trompet hiç susmasın')); time.sleep(1); shot('izin')
    sh(f'pm grant {PKG} android.permission.POST_NOTIFICATIONS'); sh(f'pm grant {PKG} android.permission.RECORD_AUDIO'); sh(f'dumpsys deviceidle whitelist +{PKG}')
    time.sleep(3)
    if not d(textContains='Trompeti dene').exists: shot('neden'); d.press('back') if d(resourceId='com.android.permissioncontroller:id/grant_dialog').exists else d.app_start(PKG); time.sleep(3)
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

    p.text(T, 'merhaba'); see(d, 'merhaba'); d(className='android.widget.EditText').click(); d.send_keys('selam'); d(description='Gönder').click(); time.sleep(3)
    # Özel mesaj
    me = p.wait(lambda j: j['t'] == 'msg'); S = p.dm_secret(unb(me['k'])); D = p.join(S, True); p.send(T, 'dm', dict(to=me['uid'])); time.sleep(4)
    h = horns(); p.text(D, 'Bu aramızda kalsın, Zeynep\'e sürpriz var 🤫'); ok('başka sohbetteyken trompet', wait_horn(h, 30))
    d(description='Geri').click(); ok('özel sohbet açıldı', see(d, 'aramızda kalsın')); time.sleep(4); shot('ana_dolu')
    d(textContains='aramızda kalsın').click(); time.sleep(1); d(className='android.widget.EditText').click(); d.send_keys('Tamamdır'); d(description='Gönder').click()
    ok('özel yanıt ulaştı', p.wait(lambda j: j['topic'] == D and j['p'].get('x') == 'Tamamdır', 40))
    adb('root', t=30); time.sleep(5); adb('wait-for-device'); d.press('back') if 'mInputShown=true' in sh('dumpsys input_method') else None
    print('iptables:', sh('iptables -I OUTPUT -p tcp --dport 8883 -j DROP; ip6tables -I OUTPUT -p tcp --dport 8883 -j DROP; iptables -L OUTPUT -n | head -4'))
    d(description='Sesli ara').click(); r = p.wait(lambda j: j['t'] == 'call' and j['p']['a'] == 'ring', 40); print('KESİK HAT: arama karşıya ulaştı mı:', bool(r), r and r['how'])
    cid = r['p']['c']; m, x = p.seal(D, 'call', dict(c=cid, a='acc')); import requests; print('acc ntfy', requests.post('https://ntfy.sh/' + D, x, headers={'Firebase': 'no'}).status_code)
    print('Bağlanıyor göründü:', see(d, 'Bağlanıyor', 20)); print('teklif geldi mi:', bool(p.wait(lambda j: j['t'] == 'call' and j['p']['a'] == 'offer', 15))); shot('baglaniyor')
    print('"Bağlantı koptu" göründü:', see(d, 'Bağlantı koptu', 40)); shot('koptu')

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
