package com.eray.tarayici;

/** Taramada bulunan tek bir sonuç. */
public class Finding {
    public static final int TEMIZ = 0;
    public static final int DIKKAT = 1;
    public static final int TEHLIKE = 2;

    public final int level;
    public final String title;
    public final String detail;
    /** Uygulama ise paket adı, değilse null. */
    public final String pkg;
    /** Dosya ise tam yolu, değilse null. */
    public final String path;

    public Finding(int level, String title, String detail, String pkg, String path) {
        this.level = level;
        this.title = title;
        this.detail = detail;
        this.pkg = pkg;
        this.path = path;
    }
}
