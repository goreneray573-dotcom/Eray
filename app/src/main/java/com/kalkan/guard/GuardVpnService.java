package com.kalkan.guard;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Yerel bir VPN arayüzü kurar ve yalnızca DNS trafiğini bu arayüze yönlendirir.
 * Zararlı listedeki alan adlarına "böyle bir alan adı yok" (NXDOMAIN) yanıtı verir,
 * diğer sorguları zararlı yazılım filtreli Cloudflare DNS'ine (1.1.1.2) iletir.
 * Hiçbir veri cihaz dışında bir sunucuya gönderilmez; normal trafik VPN'den geçmez.
 */
public class GuardVpnService extends VpnService {

    public static final String ACTION_START = "com.kalkan.guard.START";
    public static final String ACTION_STOP = "com.kalkan.guard.STOP";

    private static final String VPN_ADDRESS = "10.111.222.1";
    private static final String VPN_DNS = "10.111.222.2";
    private static final String[] UPSTREAMS = {"1.1.1.2", "1.0.0.2"};

    public static volatile boolean running = false;
    public static final AtomicInteger queries = new AtomicInteger();
    public static final AtomicInteger blocked = new AtomicInteger();
    private static final ArrayDeque<String> recent = new ArrayDeque<>();

    private ParcelFileDescriptor tun;
    private FileOutputStream tunOut;
    private ExecutorService pool;

    public static List<String> recentBlocked() {
        synchronized (recent) {
            return new ArrayList<>(recent);
        }
    }

    private static void addRecent(String d) {
        synchronized (recent) {
            recent.remove(d);
            recent.addFirst(d);
            while (recent.size() > 20) recent.removeLast();
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopVpn();
            stopSelf();
            return START_NOT_STICKY;
        }
        startVpn();
        return START_STICKY;
    }

    private synchronized void startVpn() {
        goForeground(); // startForegroundService sonrası 5 sn içinde zorunlu
        if (running) return;
        Blocklist.load(this);

        Builder b = new Builder()
                .setSession("Kalkan")
                .addAddress(VPN_ADDRESS, 32)
                .addDnsServer(VPN_DNS)
                .addRoute(VPN_DNS, 32)
                .setBlocking(true);
        try {
            // Uygulamanın kendi trafiği (liste indirme, DNS iletme) VPN'e girmesin.
            b.addDisallowedApplication(getPackageName());
        } catch (PackageManager.NameNotFoundException ignored) {
        }

        tun = b.establish();
        if (tun == null) { // Kullanıcı VPN iznini vermedi.
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }

        tunOut = new FileOutputStream(tun.getFileDescriptor());
        pool = Executors.newFixedThreadPool(8);
        running = true;
        new Thread(this::readLoop, "kalkan-tun").start();

        // Liste eski ya da yoksa arka planda güncelle.
        new Thread(() -> {
            if (Blocklist.isStale(this)) Blocklist.update(this);
        }, "kalkan-update").start();
    }

    private void goForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                "kalkan", "Koruma durumu", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "kalkan")
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle("Kalkan koruma açık")
                .setContentText("Zararlı siteler engelleniyor")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private synchronized void stopVpn() {
        running = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (pool != null) pool.shutdownNow();
        pool = null;
        if (tun != null) {
            try {
                tun.close();
            } catch (IOException ignored) {
            }
        }
        tun = null;
    }

    @Override
    public void onRevoke() {
        stopVpn();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        stopVpn();
        super.onDestroy();
    }

    private void readLoop() {
        ParcelFileDescriptor fd = tun;
        ExecutorService p = pool;
        if (fd == null || p == null) return;
        byte[] buf = new byte[32767];
        try (FileInputStream in = new FileInputStream(fd.getFileDescriptor())) {
            while (running) {
                int n = in.read(buf);
                if (n <= 0) continue;
                byte[] packet = Arrays.copyOf(buf, n);
                try {
                    p.execute(() -> handle(packet));
                } catch (RuntimeException e) {
                    break; // havuz kapatıldı
                }
            }
        } catch (IOException ignored) {
            // Arayüz kapatıldığında okuma hata verir; döngü biter.
        }
    }

    private void handle(byte[] pkt) {
        if (pkt.length < 28 || ((pkt[0] >> 4) & 0xF) != 4 || pkt[9] != 17) return; // yalnızca IPv4/UDP
        int ihl = (pkt[0] & 0xF) * 4;
        if (pkt.length < ihl + 8 + 12) return;
        if (u16(pkt, ihl + 2) != 53) return;

        int udpLen = Math.min(u16(pkt, ihl + 4), pkt.length - ihl);
        if (udpLen < 8 + 12) return;
        byte[] dns = Arrays.copyOfRange(pkt, ihl + 8, ihl + udpLen);

        String name = Dns.queryName(dns);
        if (name == null) return;
        queries.incrementAndGet();

        byte[] reply;
        if (Blocklist.isBlocked(name)) {
            blocked.incrementAndGet();
            addRecent(name);
            reply = Dns.nxdomain(dns);
        } else {
            reply = forward(dns);
        }
        if (reply == null) return;

        byte[] out = buildReply(pkt, ihl, reply);
        synchronized (this) {
            if (!running || tunOut == null) return;
            try {
                tunOut.write(out);
            } catch (IOException ignored) {
            }
        }
    }

    private byte[] forward(byte[] query) {
        for (String upstream : UPSTREAMS) {
            try (DatagramSocket s = new DatagramSocket()) {
                protect(s);
                s.setSoTimeout(4000);
                s.send(new DatagramPacket(query, query.length, InetAddress.getByName(upstream), 53));
                byte[] r = new byte[4096];
                DatagramPacket p = new DatagramPacket(r, r.length);
                s.receive(p);
                return Arrays.copyOf(r, p.getLength());
            } catch (IOException ignored) {
                // sıradaki sunucuyu dene
            }
        }
        return null;
    }

    /** Gelen IPv4/UDP paketinin adreslerini ve portlarını ters çevirip yanıt paketi üretir. */
    private static byte[] buildReply(byte[] q, int ihl, byte[] payload) {
        int total = 20 + 8 + payload.length;
        byte[] p = new byte[total];
        p[0] = 0x45;
        p[2] = (byte) (total >> 8);
        p[3] = (byte) total;
        p[6] = 0x40; // Bölme
        p[8] = 64;   // TTL
        p[9] = 17;   // UDP
        System.arraycopy(q, 16, p, 12, 4); // kaynak = sorgunun hedefi
        System.arraycopy(q, 12, p, 16, 4); // hedef = sorgunun kaynağı
        int sum = 0;
        for (int i = 0; i < 20; i += 2) sum += ((p[i] & 0xFF) << 8) | (p[i + 1] & 0xFF);
        while ((sum >> 16) != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        sum = ~sum & 0xFFFF;
        p[10] = (byte) (sum >> 8);
        p[11] = (byte) sum;

        p[20] = q[ihl + 2];
        p[21] = q[ihl + 3];
        p[22] = q[ihl];
        p[23] = q[ihl + 1];
        int udpLen = 8 + payload.length;
        p[24] = (byte) (udpLen >> 8);
        p[25] = (byte) udpLen;
        // UDP sağlama toplamı 0: IPv4'te "hesaplanmadı" anlamına gelir, geçerlidir.
        System.arraycopy(payload, 0, p, 28, payload.length);
        return p;
    }

    private static int u16(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }
}
