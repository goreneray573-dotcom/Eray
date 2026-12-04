package com.eray.hafiza;

import android.os.Handler;
import android.os.Looper;

/** Arka plan işlerinden ekrana "durum değişti" haberi. */
final class UiBus {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static volatile Runnable listener;

    static void ping() {
        Runnable l = listener;
        if (l != null) MAIN.post(l);
    }
}
