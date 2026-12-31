# Arayüzü masaüstü Chrome'da gezer, ekran görüntüsü alır. python3 ci/ui.py CIKTI
import sys,os,json,http.server,threading,functools
from playwright.sync_api import sync_playwright
out=sys.argv[1]; os.makedirs(out,exist_ok=True)
root=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../app/src/main/assets')
class H(http.server.SimpleHTTPRequestHandler):
    def log_message(s,*a): pass
srv=http.server.ThreadingHTTPServer(('127.0.0.1',0),functools.partial(H,directory=root)); threading.Thread(target=srv.serve_forever,daemon=True).start()
U=f'http://127.0.0.1:{srv.server_port}/index.html'
errs=[]
with sync_playwright() as p:
    exe='/usr/bin/google-chrome'
    b=p.chromium.launch(executable_path=exe if os.path.exists(exe) else None,args=['--no-sandbox'])
    def page(dark=False,w=393,h=852):
        c=b.new_context(viewport={'width':w,'height':h},device_scale_factor=2,has_touch=True,is_mobile=True,locale='tr-TR',timezone_id='Europe/Istanbul',color_scheme='dark' if dark else 'light')
        q=c.new_page(); q.on('pageerror',lambda e:errs.append(str(e))); q.on('console',lambda m:errs.append(m.text) if m.type=='error' and '404' not in m.text else None); return q
    n=[0]
    def shot(q,name): n[0]+=1; q.wait_for_timeout(450); q.screenshot(path=f'{out}/{n[0]:02d}-{name}.png')
    q=page(); q.goto(U); shot(q,'karsilama'); q.click('[data-a=obN]'); q.fill('#obn','Eray'); q.click('.btn.white'); q.click('[data-id=sabah]'); q.click('[data-id=su]'); shot(q,'sec'); q.click('[data-a=obEnd]')
    shot(q,'bugun')
    q.click('.tick >> nth=1'); q.wait_for_timeout(2900); shot(q,'ilk-mucize'); 
    while q.locator('.full').count(): q.click('.full [data-a=close]:not(.x)'); q.wait_for_timeout(300)
    shot(q,'bugun-1')
    q.click('.add'); q.fill('#et','Akşam 10 dakika kitap oku'); shot(q,'yeni-gorev')
    q.click('.sheet summary'); q.click('[data-a=subAdd]'); q.fill('[data-m="ed.sub.0.t"]','Kitabı seç'); q.click('[data-a=subAdd]'); q.fill('[data-m="ed.sub.1.t"]','<b>Oku</b>'); q.click('.sheet [data-k=slot][data-v=aksam]'); q.evaluate("document.querySelector('.sheet').scrollTop=9999"); shot(q,'yeni-gorev-alt'); q.fill('[data-m="ed.time"]','20:15'); assert q.evaluate("document.querySelector('.tm').textContent.trim()")=='20.15'; assert q.locator('[data-a=remind][aria-checked=true]').count()==1; shot(q,'yeni-gorev-saat'); q.click('[data-a=saveTask]'); q.wait_for_timeout(300)
    assert q.locator('.row',has_text='kitap oku').count()==1
    q.locator('.row',has_text='kitap oku').locator('.tx').click(); shot(q,'gorev'); q.click('[data-a=sub] >> nth=0'); q.click('[data-a=sub] >> nth=1'); q.wait_for_timeout(1200)
    assert q.locator('.row.ok',has_text='kitap oku').count()==1
    def clear():
        q.wait_for_timeout(900)
        for _ in range(20):
            if q.locator('.full').count(): q.click('.full [data-a=close]:not(.x)'); q.wait_for_timeout(350)
            elif q.locator('.layer').count(): q.evaluate('onBack()'); q.wait_for_timeout(100)
            else: break
    clear()
    # sayaçlı görev: 8 dokunuş
    for i in range(8): q.locator('.row',has_text='Su iç').last.locator('.tick').click(); q.wait_for_timeout(60)
    clear()
    while q.locator('.row:not(.ok) .tick').count():
        q.locator('.row:not(.ok) .tick').first.click(); q.wait_for_timeout(60)
    q.wait_for_timeout(1000); shot(q,'gun-tamam'); clear(); shot(q,'bugun-tam')
    # zengin geçmiş
    q.evaluate('''()=>{const S=App.S,D_=C.today();let r=Tile.rng('z');for(let i=1;i<75;i++){const d=C.add(D_,-i);if(i==40||i==41)continue;S.log[d]={};let n=0,u=0;S.tasks.forEach((t,j)=>{t.start=C.add(D_,-75);t.end=null;u++;if(r()<(i%6==0?1:.72)){n++;S.log[d][t.id]={done:1,at:C.dt(d,6+(j*2)%16,20).getTime(),c:t.cat}}});S.day[d]={u,n};if(i<14&&i!=5)S.journal[d]={m:1+Math.floor(r()*5),t:i%2?'Bugün yağmur yağdı, yürüyüşe yine de çıktım.':''}}S.beads=2;S.frozen[C.add(D_,-40)]=1;S.frozen[C.add(D_,-41)]=1;C.award();App.commit()}''')
    clear(); q.evaluate("document.querySelector('#view').scrollTop=0"); shot(q,'bugun-dolu')
    for t in ['kesfet','pano','ben']:
        q.click(f'#nav [data-t={t}]'); shot(q,t); q.evaluate("document.querySelector('#view').scrollTop=720"); shot(q,t+'-alt')
    q.evaluate("document.querySelector('#view').scrollTop=0"); q.click('[data-a=settings]'); shot(q,'ayarlar'); q.evaluate('onBack()')
    q.click('#nav [data-t=pano]'); q.locator('.ac.no').nth(3).click(); shot(q,'basarim-kilitli'); q.evaluate('onBack()'); q.locator('.wall button').first.click(); shot(q,'basarim'); q.evaluate('onBack()')
    q.click('[data-a=newCustom]'); q.fill('#cn','Demir hafta'); shot(q,'kendi'); q.click('[data-a=saveCustom]'); q.wait_for_timeout(300); assert q.locator('.ac',has_text='Demir hafta').count()==1; clear()
    q.click('#nav [data-t=kesfet]'); q.click('.pack >> nth=8'); shot(q,'rutin'); q.click('[data-a=packAdd]'); clear()
    q.click('#nav [data-t=kesfet]'); q.click('.tool[data-a=breath]'); shot(q,'nefes-sec'); q.click('[data-a=brGo]'); q.wait_for_timeout(5200); shot(q,'nefes'); q.click('.full .x')
    q.click('.tool[data-a=focus]'); q.click('[data-a=foGo]'); q.evaluate('App.S.run.end-=17*6e4'); shot(q,'odak'); q.evaluate('App.S.run.end=Date.now()+300'); q.wait_for_timeout(1000); clear(); assert q.evaluate('App.S.ev.focusN')==1
    q.click('.tool[data-a=journal]'); q.click('[data-a=mood] >> nth=3'); q.fill('#jt','Güzel bir gündü.'); shot(q,'gunluk'); q.click('[data-a=saveJ]'); clear()
    q.click('.tool[data-a=letters]'); q.fill('#lt','Sevgili ben, bu satırları yazarken…'); shot(q,'mektup'); q.click('[data-a=seal]'); clear(); assert q.evaluate('App.S.letters.length')==1
    q.click('#nav [data-t=bugun]'); q.click('[data-a=shop]'); shot(q,'odul'); q.click('[data-a=buy] >> nth=0'); q.wait_for_timeout(200); clear(); assert q.evaluate('App.S.buys.length')==1
    url=q.evaluate('''async()=>{const a=document.createElement.bind(document);let u;document.createElement=t=>{const e=a(t);if(t==='a')e.click=()=>{u=e.href};return e};document.body.insertAdjacentHTML('beforeend','<button id=zz data-a=share data-id=ilk_mucize></button>');document.querySelector('#zz').click();await new Promise(r=>setTimeout(r,1500));return u}''')
    import base64; open(f'{out}/paylasim.png','wb').write(base64.b64decode(url.split(',')[1])); clear()
    q.click('#nav [data-t=kesfet]'); shot(q,'yardimcilar'); q.click('[data-a=trumpet]'); q.click('[data-a=trSw][data-k=on]'); shot(q,'trompet'); assert q.evaluate('App.S.set.tr.on')==True; clear()
    q.click('[data-a=counts]'); q.fill('[data-m="cn.n"]','Sınav'); q.click('[data-a=cntAdd]'); q.wait_for_timeout(200); shot(q,'sayim'); clear()
    q.click('[data-a=quits]'); q.fill('[data-m="qt.n"]','Gazlı içecek'); q.fill('#qf',q.evaluate('C.add(C.today(),-12)')); q.click('[data-a=qtAdd]'); q.wait_for_timeout(200); shot(q,'birak'); clear()
    q.click('[data-a=report]'); shot(q,'ozet'); clear(); q.click('[data-a=allTasks]'); shot(q,'hepsi'); clear(); q.click('[data-a=pickOne]'); shot(q,'sec-bana'); q.click('[data-a=pickGo]'); q.click('#fon'); q.click('#fon'); assert 'dalga' in q.inner_text('#fon'); q.click('[data-a=foStop]'); q.click('[data-a=yes]'); clear()
    q.click('#nav [data-t=bugun]'); q.evaluate("document.querySelector('#view').scrollTop=9999"); shot(q,'sefer')
    q.evaluate("document.querySelector('#view').scrollTop=0"); q.click('[data-a=chest]'); q.wait_for_timeout(300); assert q.locator('[data-a=chest]').count()==0; q.wait_for_timeout(900); clear()
    q.click('#nav [data-t=kesfet]'); q.click('[data-a=progs]'); shot(q,'n-programlar'); q.click('[data-a=prOpen] >> nth=0'); q.click('[data-a=prStart]'); clear(); q.click('[data-a=prStep]'); q.wait_for_timeout(300); assert q.evaluate('App.S.prog.i')==1; clear()
    q.click('#nav [data-t=kesfet]'); q.click('[data-a=studio]'); q.click('[data-a=mkSave]'); clear(); q.click('[data-a=studio]'); q.click('[data-a=mk][data-k=t][data-v="2"]'); q.evaluate("document.querySelector('.sheet').scrollTop=0"); shot(q,'n-atolye'); q.click('[data-a=mkSave]'); q.click('[data-a=mkWall]'); q.wait_for_timeout(800); clear(); assert q.evaluate('App.S.mine.length')==2
    q.click('[data-a=lists]'); q.fill('#ln','Market'); q.click('[data-a=liAdd]'); q.fill('#lt1','Süt'); q.press('#lt1','Enter'); q.fill('#lt1','Ekmek'); q.press('#lt1','Enter'); q.click('[data-a=liTap] >> nth=0'); q.wait_for_timeout(200); shot(q,'n-liste'); clear()
    q.click('[data-a=year]'); shot(q,'n-yil'); clear(); q.evaluate("document.querySelector('#view').scrollTop=0"); q.click('#nav [data-t=ben]'); q.click('[data-a=settings]'); q.click('[data-a=buyTheme] >> nth=0'); q.click('[data-a=yes]'); q.wait_for_timeout(300); assert q.evaluate("document.documentElement.dataset.color")=='gul'; clear(); shot(q,'n-tema'); q.evaluate("App.S.set.color='kobalt'")
    # kalıcılık + yedek
    st=q.evaluate('localStorage.mucize'); q.reload(); q.wait_for_timeout(600); assert q.evaluate('App.S.tasks.length')==len(json.loads(st)['tasks']); clear()
    q.evaluate("onImport('bozuk')"); assert 'yedeği değil' in q.inner_text('#toast')
    q.evaluate('s=>onImport(s)',st); q.click('[data-a=yes]'); q.wait_for_timeout(300); assert 'yüklendi' in q.inner_text('#toast')
    # koyu + küçük ekran
    for (dk,w,h,nm) in [(True,393,852,'koyu'),(False,340,640,'kucuk')]:
        r=page(dk,w,h); r.goto(U); r.evaluate('s=>localStorage.mucize=s',st); r.reload(); r.wait_for_timeout(1500)
        for _ in range(12):
            if r.locator('.full').count(): r.click('.full [data-a=close]:not(.x)'); r.wait_for_timeout(350)
        shot(r,nm+'-bugun')
        for t in ['pano','ben']: r.click(f'#nav [data-t={t}]'); shot(r,f'{nm}-{t}'); assert r.evaluate("document.querySelector('#view').scrollWidth<=innerWidth")
        r.click('.add'); shot(r,nm+'-yeni')
print('hata:',errs); sys.exit(1 if errs else 0)
