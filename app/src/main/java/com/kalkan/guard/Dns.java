package com.kalkan.guard;

import java.util.Arrays;

/** Basit DNS mesajı yardımcıları. */
final class Dns {

    private Dns() {}

    /** İlk sorunun bittiği konum (QTYPE ve QCLASS dahil), hatalıysa -1. */
    static int questionEnd(byte[] dns) {
        if (dns.length < 12) return -1;
        if ((((dns[4] & 0xFF) << 8) | (dns[5] & 0xFF)) < 1) return -1;
        int pos = 12;
        while (true) {
            if (pos >= dns.length) return -1;
            int len = dns[pos] & 0xFF;
            if (len == 0) {
                pos++;
                break;
            }
            if ((len & 0xC0) != 0) return -1;
            pos += 1 + len;
        }
        pos += 4;
        return pos <= dns.length ? pos : -1;
    }

    /** Sorgulanan alan adını küçük harfle döndürür; hatalı pakette null. */
    static String queryName(byte[] dns) {
        if ((dns.length < 12) || (dns[2] & 0x80) != 0) return null; // yanıt değil, sorgu olmalı
        if (questionEnd(dns) < 0) return null;
        StringBuilder sb = new StringBuilder();
        int pos = 12;
        while (true) {
            int len = dns[pos] & 0xFF;
            if (len == 0) break;
            pos++;
            if (sb.length() > 0) sb.append('.');
            for (int i = 0; i < len; i++) {
                char c = (char) (dns[pos + i] & 0xFF);
                sb.append(Character.toLowerCase(c));
            }
            pos += len;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** Sorguya "alan adı yok" (NXDOMAIN) yanıtı üretir. */
    static byte[] nxdomain(byte[] query) {
        int end = questionEnd(query);
        byte[] r = Arrays.copyOf(query, end);
        r[2] = (byte) (0x80 | (query[2] & 0x79)); // QR=1, opcode ve RD korunur
        r[3] = (byte) 0x83;                         // RA=1, RCODE=3
        r[4] = 0;
        r[5] = 1;                                   // QDCOUNT=1
        for (int i = 6; i < 12; i++) r[i] = 0;      // AN/NS/AR = 0
        return r;
    }
}
