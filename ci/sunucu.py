"""Sunucu sağlığı: bağlantı süresi, gecikme, kayıp; ses hızında 90 sn yük."""
import os, socket, struct, threading, time, requests, json
import paho.mqtt.client as mqtt
def olc(ad, host, port, ws=False, sn=60, hz=16.7, boy=520):
    topic = 'borazan/v1/olcum' + os.urandom(8).hex() + '/a'; got = {}; kop = []; up = [threading.Event(), threading.Event()]
    def mk(i):
        c = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id='brzt' + os.urandom(6).hex(), transport='websockets' if ws else 'tcp'); c.tls_set()
        if ws: c.ws_set_options(path='/mqtt')
        c.on_connect = lambda c, u, f, rc, p: (c.subscribe(topic) if i else None, up[i].set() if rc == 0 else print(ad, 'red', rc))
        c.on_disconnect = lambda *a: kop.append((i, str(a[3]) if len(a) > 3 else '')); return c
    a, b = mk(0), mk(1); b.on_message = lambda c, u, m: got.__setitem__(struct.unpack('>I', m.payload[:4])[0], time.time())
    t = time.time()
    try:
        for c in (a, b): c.connect(host, port, 60); c.loop_start()
        assert up[0].wait(15) and up[1].wait(15)
    except Exception as e: print(f'{ad}: BAĞLANAMADI {type(e).__name__} {e}', flush=True); return
    con = (time.time() - t) / 2; time.sleep(1.5); sent = {}; n = int(sn * hz)
    for i in range(n): sent[i] = time.time(); a.publish(topic, struct.pack('>I', i) + os.urandom(boy)); time.sleep(1/hz)
    time.sleep(3); g = sorted(got[i] - sent[i] for i in got)
    print(f'{ad}: bağlanma {con:.2f} sn, {len(got)}/{n} paket ulaştı, gecikme orta {g[len(g)//2]*1000:.0f} ms, %99 {g[int(len(g)*.99)]*1000:.0f} ms, kopma {len(kop)} {kop[:2]}' if g else f'{ad}: PAKET ULAŞMADI', flush=True)
    a.disconnect(); b.disconnect()
def stun(h, p):
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.settimeout(4); t = time.time()
    try: s.sendto(struct.pack('>HHI', 1, 0, 0x2112A442) + os.urandom(12), (h, p)); s.recv(500); print(f'STUN {h}: çalışıyor {1000*(time.time()-t):.0f} ms')
    except Exception as e: print(f'STUN {h}: HATA {e}')
def ntfy():
    t = 'brzolcum' + os.urandom(8).hex(); r = requests.get(f'https://ntfy.sh/{t}/json', stream=True, timeout=30); it = r.iter_lines(chunk_size=1); next(it)
    for i in range(3):
        a = time.time(); p = requests.post('https://ntfy.sh/' + t, 'x' * 3000, timeout=20); j = None
        if p.status_code != 200: print('ntfy gönderim', p.status_code, p.text[:120]); break
        for l in it:
            if json.loads(l)['event'] == 'message': break
        print(f'ntfy: gönderim {p.status_code}, ulaşma {1000*(time.time()-a):.0f} ms')
stun('stun.l.google.com', 19302); stun('stun.cloudflare.com', 3478)
try: ntfy()
except Exception as e: print('ntfy HATA', e)
for hz, boy in ((8.33, 1010), (16.7, 160), (5, 1650)):
    print(f'--- saniyede {hz} paket, {boy} bayt', flush=True)
    T = [threading.Thread(target=olc, args=x, kwargs=dict(sn=40, hz=hz, boy=boy)) for x in [('HiveMQ 8883', 'broker.hivemq.com', 8883), ('HiveMQ wss 8884', 'broker.hivemq.com', 8884, True), ('EMQX 8883', 'broker.emqx.io', 8883), ('EMQX wss 8084', 'broker.emqx.io', 8084, True), ('Mosquitto 8886', 'test.mosquitto.org', 8886)]]
    [t.start() for t in T]; [t.join() for t in T]
