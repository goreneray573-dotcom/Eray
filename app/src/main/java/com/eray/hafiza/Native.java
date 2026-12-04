package com.eray.hafiza;

/** C++ yapay zekâ çekirdeğine (llama.cpp + whisper.cpp) köprü. */
final class Native {
    static {
        System.loadLibrary("hafiza");
    }

    interface Sink {
        /** utf8: tam karakterlerden oluşan parça. false dönerse üretim durur. */
        boolean onPiece(byte[] utf8, boolean thinking);
    }

    static native void init(String nativeLibDir);
    static native void cancelLlm(boolean on);
    static native void cancelWhisper(boolean on);

    static native long llmLoad(String path);
    static native void llmFree(long handle);
    static native int llmCount(long handle, String text);
    /** 0 tamam, 1 iptal, -1 bağlam açılamadı, -2 istem çok uzun, -3 hata */
    static native int llmGenerate(long handle, String prompt, int nCtx, int nThreads,
                                  int thinkBudget, int maxAnswer, Sink sink);

    static native long whisperLoad(String path);
    static native void whisperFree(long handle);
    static native byte[] whisperRun(long handle, float[] pcm, int nThreads, String lang);
}
