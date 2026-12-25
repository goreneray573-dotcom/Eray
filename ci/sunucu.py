import os, socket, ssl, struct, threading, time, requests
import paho.mqtt.client as mqtt
print('ölçüm yeri:', {k: v for k, v in requests.get('https://ipinfo.io/json', timeout=15).json().items() if k in ('city', 'country')}, flush=True)
C = [('broker.emqx.io', 8883, 1), ('broker.hivemq.com', 8883, 1), ('test.mosquitto.org', 8886, 1), ('test.mosquitto.org', 8081, 2), ('mqtt.eclipseprojects.io', 8883, 1), ('mqtt.eclipseprojects.io', 443, 2), ('broker.mqttdashboard.com', 8883, 1), ('public.cloud.shiftr.io', 8883, 1), ('mqtt.fluux.io', 8883, 1), ('public.mqtthq.com', 1883, 0), ('broker-cn.emqx.io', 8883, 1)]
def olc(h, p, m):
    ad = f'{h}:{p}'
    try:
        ip = socket.gethostbyname(h); r = []
        for _ in range(5): t = time.time(); socket.create_connection((ip, p), 6).close(); r.append(time.time() - t)
        rtt = min(r) * 1000
        try: g = requests.get(f'https://ipinfo.io/{ip}/json', timeout=10).json(); yer = f"{g.get('city')}/{g.get('country')} {g.get('org','')[:22]}"
        except Exception: yer = '?'
    except Exception as e: print(f'{ad}: ulaşılamadı {type(e).__name__}', flush=True); return
    T = 'borazan/v1/olcum' + os.urandom(8).hex() + '/a'; got = {}; sent = {}; up = threading.Event(); rc_ = []
    c = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id='brzt' + os.urandom(6).hex(), transport='websockets' if m == 2 else 'tcp')
    if m: c.tls_set()
    if m == 2: c.ws_set_options(path='/mqtt')
    if 'shiftr' in h: c.username_pw_set('public', 'public')
    c.on_connect = lambda c, u, f, rc, pr: (rc_.append(str(rc)), c.subscribe(T)); c.on_subscribe = lambda *a: up.set()
    c.on_message = lambda c, u, x: got.setdefault(struct.unpack('>I', x.payload[:4])[0], time.time())
    try:
        c.connect(h, p, 60); c.loop_start()
        if not up.wait(12): print(f'{ad}: [{yer}] RTT {rtt:.0f} ms, oturum açılmadı {rc_}', flush=True); return
        for i in range(500): sent[i] = time.time(); c.publish(T, struct.pack('>I', i) + os.urandom(980)); time.sleep(.12)
        time.sleep(4); g = sorted(got[i] - sent[i] for i in got); n = len(g)
        print(f'{ad}: [{yer}] RTT {rtt:.0f} ms | {n}/500 ulaştı | orta {g[n//2]*1000:.0f} ms, %99 {g[int(n*.99)]*1000:.0f} ms | sunucunun kendi payı {g[n//2]*1000-rtt:.0f} ms' if n else f'{ad}: paket yok', flush=True)
    except Exception as e: print(f'{ad}: [{yer}] RTT {rtt:.0f} ms, HATA {type(e).__name__} {e}', flush=True)
T = [threading.Thread(target=olc, args=x) for x in C]; [t.start() for t in T]; [t.join() for t in T]
