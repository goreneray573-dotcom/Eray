package com.eray.tarayici;

import android.Manifest;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ServiceInfo;
import android.content.pm.ActivityInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Bir paketin izinlerine ve bileşenlerine bakarak risk puanı hesaplar. */
public class Risk {
    public int score = 0;
    public final List<String> reasons = new ArrayList<>();
    public final List<String> accessibilityServices = new ArrayList<>();
    public final List<String> adminReceivers = new ArrayList<>();

    public void add(int points, String reason) {
        score += points;
        reasons.add(reason);
    }

    public static Risk ofPackage(PackageInfo pi) {
        Risk r = new Risk();
        Set<String> perms = new HashSet<>();
        if (pi.requestedPermissions != null) perms.addAll(Arrays.asList(pi.requestedPermissions));

        if (pi.services != null) {
            for (ServiceInfo s : pi.services) {
                if ("android.permission.BIND_ACCESSIBILITY_SERVICE".equals(s.permission)) {
                    r.accessibilityServices.add(s.name);
                }
                if ("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE".equals(s.permission)) {
                    perms.add("#notif");
                }
            }
        }
        if (pi.receivers != null) {
            for (ActivityInfo a : pi.receivers) {
                if ("android.permission.BIND_DEVICE_ADMIN".equals(a.permission)) {
                    r.adminReceivers.add(a.name);
                }
            }
        }

        if (!r.accessibilityServices.isEmpty())
            r.add(2, "Erişilebilirlik hizmeti içeriyor (ekranı okuyup sizin yerinize dokunabilir)");
        if (!r.adminReceivers.isEmpty())
            r.add(2, "Cihaz yöneticisi olmak istiyor (kaldırılmayı zorlaştırabilir)");

        boolean sms = perms.contains(Manifest.permission.READ_SMS)
                || perms.contains(Manifest.permission.RECEIVE_SMS)
                || perms.contains(Manifest.permission.SEND_SMS);
        if (sms) r.add(2, "SMS okuma/gönderme izni (doğrulama kodları çalınabilir)");
        if (perms.contains(Manifest.permission.SYSTEM_ALERT_WINDOW))
            r.add(1, "Diğer uygulamaların üstünde gösterme izni");
        if (perms.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES))
            r.add(1, "Başka uygulama yükleyebilir");
        if (perms.contains(Manifest.permission.READ_CALL_LOG)
                || perms.contains("android.permission.PROCESS_OUTGOING_CALLS"))
            r.add(1, "Arama kayıtlarına erişim");
        if (perms.contains("#notif"))
            r.add(1, "Tüm bildirimleri okuyabilir");
        if (perms.contains(Manifest.permission.READ_CONTACTS) && sms)
            r.add(1, "Rehber + SMS birlikte (yayılma amaçlı kullanılabilir)");
        if (perms.contains(Manifest.permission.RECORD_AUDIO) && perms.contains(Manifest.permission.CAMERA)
                && perms.contains(Manifest.permission.ACCESS_FINE_LOCATION) && sms)
            r.add(2, "Mikrofon + kamera + konum + SMS birlikte (casus yazılım deseni)");
        return r;
    }

    static String shortName(ComponentInfo c) {
        int i = c.name.lastIndexOf('.');
        return i >= 0 ? c.name.substring(i + 1) : c.name;
    }
}
