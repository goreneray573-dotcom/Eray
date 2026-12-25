"""Test için ikinci kişi: uygulamayla aynı protokolü bağımsız olarak konuşur."""
import base64, hashlib, json, os, threading, time, zlib, requests
import paho.mqtt.client as mqtt
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

b64 = lambda b: base64.urlsafe_b64encode(b).decode().rstrip('=')
unb = lambda s: base64.urlsafe_b64decode(s + '=' * (-len(s) % 4))
sha = lambda s: hashlib.sha256(s if isinstance(s, bytes) else s.encode()).digest()
uid_of = lambda pub: sha(pub).hex()[:16]

class Peer:
    def __init__(self, name, avatar='🦊', color=1):
        self.key = ec.generate_private_key(ec.SECP256R1())
        self.pub = self.key.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
        self.uid = uid_of(self.pub); self.name, self.avatar, self.color = name, avatar, color
        self.rooms, self.got, self.lock = {}, [], threading.Lock()
        self.m = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id='brz' + self.uid)
        self.m.tls_set(); self.m.on_message = lambda c, u, m: self.relay(m) if m.topic.endswith('/a') else self.recv(m.topic.split('/')[2], m.payload.decode(), 'mqtt')
        self.m.on_connect = lambda *a: [self.m.subscribe([('borazan/v1/%s/m' % t, 1), ('borazan/v1/%s/e' % t, 0)]) for t in self.rooms]
        self.m.connect('broker.emqx.io', 8883, 60); self.m.loop_start()
    def join(self, secret):
        t = 'brz' + sha('borazan|topic|' + secret).hex()[:32]
        self.rooms[t] = sha('borazan|key|' + secret); self.m.subscribe([('borazan/v1/%s/m' % t, 1), ('borazan/v1/%s/e' % t, 0)]); time.sleep(2); return t
    def recv(self, topic, data, how):
        for line in data.split('\n'):
            if len(line) < 40 or topic not in self.rooms: continue
            raw = unb(line); plain = AESGCM(self.rooms[topic]).decrypt(raw[:12], raw[12:], None).decode()
            sig, body = plain.split('.', 1); j = json.loads(body); pk = unb(j['k'])
            if uid_of(pk) == self.uid: continue
            serialization.load_der_public_key(pk).verify(unb(sig), ('%s\n%s' % (topic, body)).encode(), ec.ECDSA(hashes.SHA256()))
            j.update(uid=uid_of(pk), topic=topic, how=how)
            if 'z' in j['p']: j['p']['sdp'] = zlib.decompress(unb(j['p']['z'])).decode()
            with self.lock: self.got.append(j)
            print('   <-', how, j['t'], j['n'], json.dumps(j['p'], ensure_ascii=False)[:110], flush=True)
    def seal(self, topic, typ, p, mid=None):
        mid = mid or os.urandom(8).hex()
        body = json.dumps(dict(i=mid, t=typ, n=self.name, a=self.avatar, c=self.color, s=int(time.time() * 1000), k=b64(self.pub), p=p), ensure_ascii=False)
        sig = b64(self.key.sign(('%s\n%s' % (topic, body)).encode(), ec.ECDSA(hashes.SHA256()))); iv = os.urandom(12)
        return mid, b64(iv + AESGCM(self.rooms[topic]).encrypt(iv, (sig + '.' + body).encode(), None))
    def send(self, topic, typ, p, via='mqtt'):
        mid, d = self.seal(topic, typ, p)
        if via == 'mqtt': self.m.publish('borazan/v1/%s/m' % topic, d, qos=1).wait_for_publish(15)
        elif via == 'live': self.m.publish('borazan/v1/%s/e' % topic, d, qos=0)
        else:
            r = requests.post('https://ntfy.sh/' + topic, d, headers={'Firebase': 'no'}, timeout=20); print('   -> ntfy', r.status_code, flush=True)
            if r.status_code != 200: return None
        return mid
    def text(self, topic, x, via='mqtt', **e): return self.send(topic, 'msg', dict(k='text', x=x, e=e), via)
    def file(self, topic, kind, data, meta, x=''):
        k = os.urandom(32); iv = os.urandom(12)
        r = requests.put('https://ntfy.sh/' + topic + 'f', iv + AESGCM(k).encrypt(iv, data, None), headers={'Filename': 'b.bin', 'Firebase': 'no'}, timeout=60)
        print('   -> dosya', r.status_code, flush=True)
        if r.status_code != 200: return None
        meta.update(u=r.json()['attachment']['url'], q=b64(k), z=len(data)); return self.send(topic, 'msg', dict(k=kind, x=x, e=dict(f=meta)))
    def dm_secret(self, other):
        s = self.key.exchange(ec.ECDH(), serialization.load_der_public_key(other)).hex()
        return sha('borazan|dm|' + s + '|' + '|'.join(sorted([self.uid, uid_of(other)]))).hex()
    # --- arama ---
    def call(self, topic, cid, a, via='mqtt', sdp=None, **k):
        if sdp: k['z'] = b64(zlib.compress(sdp.encode(), 9))
        return self.send(topic, 'call', dict(c=cid, a=a, **k), via)
    def nt(self, t):
        def run():
            while True:
                try:
                    for l in requests.get(f'https://ntfy.sh/{t}/json', stream=True, timeout=90).iter_lines(chunk_size=1):
                        j = json.loads(l)
                        if j['event'] == 'message': self.recv(t, j['message'], 'ntfy')
                except Exception as e: print('ntfy dinleme', type(e).__name__); time.sleep(2)
        threading.Thread(target=run, daemon=True).start()
    def relay_on(self, topic, cid, secret, caller):
        self.rk = (sha('borazan|call2|%s|%s' % (cid, secret)), caller); self.rn = 0; self.rb = set(); self.m.subscribe('borazan/v1/%s/a' % topic)
    def relay(self, m):
        """Uygulamanın ses paketini çözüp aynen geri yollar."""
        k, caller = self.rk; pl = AESGCM(k).decrypt(m.payload[:12], m.payload[12:], None)
        if pl[0] == int(caller): return
        self.rn += 1; self.rb.add(len(pl)); iv = os.urandom(12)
        self.m.publish(m.topic, iv + AESGCM(k).encrypt(iv, bytes([int(caller)]) + pl[1:], None))
    def wait(self, cond, sec=40):
        end = time.time() + sec
        while time.time() < end:
            with self.lock:
                for j in self.got:
                    if cond(j): return j
            time.sleep(.3)
        return None
