package com.eray.hafiza;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.Arrays;

/** Ses dosyasını çözer ve sessiz kısımları atar: Whisper sadece konuşmayı işler. */
final class Audio {
    static final int RATE = 16000;
    private static final int FRAME = 320;          // 20 ms
    private static final int PAD_FRAMES = 15;      // konuşmanın önüne/arkasına 300 ms pay

    /** AAC → 16 kHz mono PCM (short). */
    static short[] decode(Context c, Uri uri) throws IOException {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(c, uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new IOException("Ses izi bulunamadı");
            ex.selectTrack(track);
            int srcRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);

            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();

            short[] out = new short[RATE * 60];
            int len = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            while (!outDone) {
                if (!inDone) {
                    int ib = codec.dequeueInputBuffer(10_000);
                    if (ib >= 0) {
                        ByteBuffer buf = codec.getInputBuffer(ib);
                        int n = buf == null ? -1 : ex.readSampleData(buf, 0);
                        if (n < 0) {
                            codec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            codec.queueInputBuffer(ib, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int ob = codec.dequeueOutputBuffer(info, 10_000);
                if (ob >= 0) {
                    ByteBuffer buf = codec.getOutputBuffer(ob);
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset).limit(info.offset + info.size);
                        ShortBuffer sb = buf.order(ByteOrder.nativeOrder()).asShortBuffer();
                        int frames = sb.remaining() / channels;
                        if (len + frames > out.length) out = Arrays.copyOf(out, Math.max(out.length * 2, len + frames));
                        for (int i = 0; i < frames; i++) {
                            int s = 0;
                            for (int ch = 0; ch < channels; ch++) s += sb.get(i * channels + ch);
                            out[len++] = (short) (s / channels);
                        }
                    }
                    codec.releaseOutputBuffer(ob, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                } else if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                }
            }
            short[] pcm = Arrays.copyOf(out, len);
            return srcRate == RATE ? pcm : resample(pcm, srcRate);
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) { }
                codec.release();
            }
            ex.release();
        }
    }

    private static short[] resample(short[] in, int from) {
        int n = (int) ((long) in.length * RATE / from);
        short[] out = new short[n];
        double step = (double) from / RATE;
        for (int i = 0; i < n; i++) {
            double p = i * step;
            int a = (int) p;
            int b = Math.min(a + 1, in.length - 1);
            double f = p - a;
            out[i] = (short) (in[a] * (1 - f) + in[b] * f);
        }
        return out;
    }

    /**
     * Sessizliği atıp yalnızca konuşma bölümlerini float olarak döndürür.
     * Hiç konuşma yoksa null döner (Whisper hiç çalıştırılmaz).
     */
    static float[] speechOnly(short[] pcm) {
        int frames = pcm.length / FRAME;
        if (frames == 0) return null;
        float[] rms = new float[frames];
        for (int f = 0; f < frames; f++) {
            long sum = 0;
            for (int i = f * FRAME, e = i + FRAME; i < e; i++) sum += (long) pcm[i] * pcm[i];
            rms[f] = (float) Math.sqrt(sum / (double) FRAME) / 32768f;
        }
        // Gürültü tabanı: en sessiz %20'lik dilim
        float[] sorted = rms.clone();
        Arrays.sort(sorted);
        float noise = sorted[frames / 5];
        float thr = Math.max(noise * 3f, 0.006f);   // ≈ -44 dBFS altını sessiz say

        boolean[] keep = new boolean[frames];
        int voiced = 0;
        for (int f = 0; f < frames; f++) {
            if (rms[f] > thr) {
                voiced++;
                for (int k = Math.max(0, f - PAD_FRAMES); k <= Math.min(frames - 1, f + PAD_FRAMES); k++) keep[k] = true;
            }
        }
        if (voiced < 25) return null;               // toplam yarım saniyeden az ses: konuşma yok

        int kept = 0;
        for (boolean k : keep) if (k) kept++;
        float[] out = new float[kept * FRAME];
        int o = 0;
        for (int f = 0; f < frames; f++) {
            if (!keep[f]) continue;
            for (int i = f * FRAME, e = i + FRAME; i < e; i++) out[o++] = pcm[i] / 32768f;
        }
        return out;
    }
}
