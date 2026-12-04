package com.eray.hafiza;

import android.content.Context;

/** Yerel yapay zekâ çekirdeğini bir kez başlatır (işlemciye uygun hızlandırmalar burada seçilir). */
final class Ai {
    private static boolean ready;

    static synchronized void init(Context c) {
        if (ready) return;
        Native.init(c.getApplicationInfo().nativeLibraryDir);
        ready = true;
    }
}
