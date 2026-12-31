# Sanal telefonda gerçek APK'yı dener
import subprocess, time, json, os, re, sys
import uiautomator2 as u2
P='com.eray.mucize'; os.makedirs('ekran',exist_ok=True)
def sh(*a,ok=True):
    r=subprocess.run(['adb',*a],capture_output=True,text=True)
    if ok and r.returncode: print('adb',a,r.stdout,r.stderr)
    return r.stdout
n=0
def shot(name):
    global n; n+=1; time.sleep(1); open(f'ekran/{n:02d}-{name}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout); print('ekran',name,flush=True)
def dump(): open('ekran/log.txt','w').write(sh('logcat','-d','-t','4000')); open('ekran/ui.xml','w').write(d.dump_hierarchy())
def tap(t,timeout=12,contains=False,**k):
    if d(text='Wait').exists: d(text='Wait').click(); time.sleep(1)
    e=d(textContains=t,**k) if contains else d(text=t,**k)
    if not e.wait(timeout=timeout):
        e=d(descriptionContains=t)
        if not e.exists: shot('BULUNAMADI'); dump(); raise SystemExit(f'bulunamadı: {t}')
    e.click(); time.sleep(.8)
def state(f='durum.json'): return json.loads(sh('shell',f'cat /data/data/{P}/files/{f}') or 'null')
def check(c,m): print(('✓ ' if c else '✗ ')+m,flush=True); (c or (shot('HATA'),dump(),sys.exit(1)))
def hidekb():
    time.sleep(1)
    if 'mInputShown=true' in sh('shell','dumpsys input_method'): d.press('back'); time.sleep(1)
def closefull():
    for _ in range(12):
        e=d(textMatches='Duvarıma ekle|Devam|Ne güzel|Teşekkürler')
        if not e.wait(timeout=4): return
        e.click(); time.sleep(1)
sh('root'); time.sleep(3); sh('wait-for-device'); sh('shell','cmd alarm set-timezone Europe/Istanbul'); sh('shell','settings put global auto_time 0'); sh('shell','settings put system time_12_24 24')
print(sh('install','-r','Mucize.apk')); d=u2.connect(); d.implicitly_wait(8)
print(sh('shell','dumpsys package com.google.android.webview | grep versionName'))
sh('shell','settings put global hide_error_dialogs 1'); time.sleep(20)
if d(text='Wait').exists: d(text='Wait').click()
sh('shell','date 123115002026.00'); sh('logcat','-c')
sh('shell',f'am start -W -n {P}/.MainActivity'); time.sleep(4); shot('acilis')
tap('Başla'); shot('ad'); d(className='android.widget.EditText').click(); time.sleep(1); shot('klavye'); d.send_keys('Eray'); hidekb(); tap('Devam')
tap('Güne iyi başla',contains=True); tap('Bunlarla başla'); time.sleep(2)
if d(textMatches='(?i)allow|izin ver').wait(timeout=6): shot('izin'); d(textMatches='(?i)allow|izin ver').click()
time.sleep(1); shot('bugun'); check(len(state()['tasks'])==5,'rutin eklendi, durum dosyaya yazıldı')
al=state('alarm.json'); check(any(a['id']=='e' for a in al),f'{len(al)} hatırlatma kuruldu'); check('com.eray.mucize.CAL' in sh('shell','dumpsys alarm'),'sistem alarmı kurulu')
tap('Yatağımı topla: tamamla',contains=True); time.sleep(3); shot('ilk-mucize'); s=state(); check('ilk_mucize' in s['un'],'İlk Mucize kazanıldı'); 
tap('Paylaş'); time.sleep(3); shot('paylas'); d.press('back'); time.sleep(1); closefull(); shot('bugun-1')
tap('Başarımlar'); check(d(text='Başarım duvarın').wait(timeout=8),'Başarımlar sekmesi açıldı'); shot('basarimlar'); tap('Ben'); shot('ben'); tap('Keşfet'); shot('kesfet'); tap('Bugün',contains=False)
# yeni görev
tap('Yeni görev'); time.sleep(1); d(className='android.widget.EditText').click(); d.send_keys('Kitap oku'); time.sleep(1); shot('yeni-gorev'); hidekb(); tap('Görevi ekle'); time.sleep(1)
s=state(); k=[t for t in s['tasks'] if t['title']=='Kitap oku']; check(len(k)==1 and k[0]['emoji']=='📖','görev yazıldı, simgesi kendiliğinden geldi')
# saatli hatırlatma: durumu dosyadan kurup yeniden aç
sh('shell',f'am force-stop {P}'); s['tasks'][-1].update(time='15:30',remind=True); open('d.json','w').write(json.dumps(s)); sh('push','d.json',f'/data/data/{P}/files/durum.json'); own=sh('shell',f'stat -c %U /data/data/{P}/files').strip(); sh('shell',f'chown {own}:{own} /data/data/{P}/files/durum.json; restorecon /data/data/{P}/files/durum.json')
sh('shell',f'am start -W -n {P}/.MainActivity'); time.sleep(4); check(any(a['k']=='task' for a in state('alarm.json')),'veri yeniden açılınca duruyor, görev hatırlatması kuruldu')
d.press('home'); sh('shell','date 123115292026.50'); 
for _ in range(20):
    time.sleep(3)
    if 'Kitap oku' in sh('shell','dumpsys notification --noredact'): break
check('Kitap oku' in sh('shell','dumpsys notification --noredact'),'hatırlatma saatinde bildirim geldi')
d.open_notification(); time.sleep(2); shot('bildirim')
b=d(textMatches='(?i)yaptım')
if not b.exists: d(textContains='Kitap oku').drag_to(540,1500,duration=.4); time.sleep(1); shot('bildirim-acik')
b.click(); time.sleep(2); d.press('back'); d.press('home'); check(len(state('bekleyen.json') or [])==1,'bildirimden "Yaptım" kaydedildi')
sh('shell',f'am start -W -n {P}/.MainActivity'); time.sleep(4); s=state(); check(s['log']['2026-12-31'].get(s['tasks'][-1]['id'],{}).get('done')==1,'uygulama açılınca işlendi'); closefull(); shot('bildirimden-sonra')
# trompet: iki izin verilince kendiliğinden kurulur
check(state()['set']['tr']['on'] is None,'izinler tamam değilken trompet kapalı'); tap('Trompeti kur',contains=True); time.sleep(1); shot('trompet-ayar'); d(textContains='Pil tasarruf').click(); time.sleep(3); shot('pil-izni'); d(textMatches='(?i)allow|izin ver').click(); time.sleep(3); shot('trompet-kuruldu')
check(state()['set']['tr']['on'] is True,'pil izni verilince trompet kendiliğinden kuruldu'); closefull(); d.press('back'); time.sleep(1)
d.press('home'); sh('shell','date 123119592026.50')
for _ in range(20):
    time.sleep(3); x=sh('shell','dumpsys notification --noredact')
    if 'Eray, iş vakti!' in x: break
check('Eray, iş vakti!' in x and 'trompet_hucum' in x,'20.00 trompeti çaldı'); time.sleep(8); print('ses:',sh('shell','logcat -d -s MucizeSes')); d.open_notification(); time.sleep(2); shot('trompet-bildirim'); d.press('back'); d.press('home')
sh('shell',f'am start -W -n {P}/.MainActivity'); time.sleep(4); closefull()
# widget
tap('Ben'); tap('Ayarlar'); d.swipe_ext('up',scale=.8); d.swipe_ext('up',scale=.8); time.sleep(1); shot('ayarlar'); tap('Ana ekrana widget ekle'); time.sleep(2); shot('widget-ekle')
w=d(textMatches='(?i)add to home screen|add automatically|add')
if w.exists: w.click()
time.sleep(2); d.press('home'); time.sleep(2); shot('widget')
if d(textContains='Bir bardak su').exists:
    d(textContains='Bir bardak su').click(); time.sleep(2); check(len(state('bekleyen.json') or [])==1,'widget üzerinden işaretlendi'); shot('widget-isaret')
else: print('! widget metni bulunamadı'); dump()
# gece yarısı devri + yeniden başlatma sonrası alarm
sh('shell','date 010109002027.00'); sh('shell',f'am start -W -n {P}/.MainActivity'); time.sleep(4); closefull(); shot('yeni-gun'); tap('Bir bardak su iç: tamamla',contains=True); time.sleep(3); s=state(); check('g_yil' in s['un'],'yılbaşı gizli başarımı'); shot('yilbasi'); closefull()
sh('shell','cmd uimode night yes'); time.sleep(3); shot('koyu'); px=d.screenshot().convert('RGB').getpixel((540,1500)); check(sum(px)<300,f'koyu görünüm {px}'); sh('shell','cmd uimode night no')
d.press('back'); time.sleep(1); check(P not in d.app_current()['package'],'geri tuşu uygulamadan çıkarıyor')
sh('shell',f'am force-stop {P}'); sh('shell',f'am broadcast -a android.intent.action.BOOT_COMPLETED -p {P} --include-stopped-packages'); time.sleep(2); check('com.eray.mucize.CAL' in sh('shell','dumpsys alarm'),'telefon yeniden başlayınca alarmlar geri geliyor')
log=sh('logcat','-d'); bad=[l for l in log.splitlines() if ('E Mucize' in l or 'FATAL EXCEPTION' in l or 'AndroidRuntime: Process: '+P in l)]; dump(); print('\n'.join(bad[:20])); check(not [b for b in bad if 'Mucize' in b or P in b],'hata kaydı yok')
