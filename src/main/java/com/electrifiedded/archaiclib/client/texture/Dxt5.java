package com.electrifiedded.archaiclib.client.texture;

import java.nio.ByteBuffer;

/**
 * Packs pictures into DXT5 (BC3): one byte for a pixel instead of four, with a smooth alpha of its own. Meant for
 * loading: about 20 ms for a 1024 picture with all its mipmaps, safe on any thread.
 */
public final class Dxt5 {
    private Dxt5() {}

    /** Bytes of one level. */
    public static int size(int w, int h) { return (w + 3) / 4 * ((h + 3) / 4) * 16; }

    /** Bytes of a square picture with all levels down to one pixel. */
    public static int sizeWithMips(int side) {
        int sum = 0;
        for (int s = side; s > 0; s >>= 1) sum += size(s, s);
        return sum;
    }

    /** The next smaller level of a square ARGB picture. */
    public static int[] half(int[] px, int side) {
        int s = side >> 1;
        int[] out = new int[s * s];
        for (int y = 0; y < s; y++) for (int x = 0, a = y * 2 * side; x < s; x++, a += 2) {
            int p = px[a], q = px[a + 1], r = px[a + side], t = px[a + side + 1];
            long even = (p & 0xFF00FFL) + (q & 0xFF00FFL) + (r & 0xFF00FFL) + (t & 0xFF00FFL) + 0x20002L;
            long odd = (p >>> 8 & 0xFF00FFL) + (q >>> 8 & 0xFF00FFL) + (r >>> 8 & 0xFF00FFL) + (t >>> 8 & 0xFF00FFL) + 0x20002L;
            out[y * s + x] = (int) (even >> 2 & 0xFF00FFL | (odd >> 2 & 0xFF00FFL) << 8);
        }
        return out;
    }

    /** Appends a square ARGB picture and all its smaller levels. */
    public static void encodeWithMips(int[] px, int side, ByteBuffer out) {
        encode(px, side, out);
        while (side > 1) {
            px = half(px, side);
            side >>= 1;
            encode(px, side, out);
        }
    }

    /** Appends one level, little endian whatever the order of the buffer is. */
    public static void encode(int[] px, int side, ByteBuffer out) {
        int[] c = new int[16];
        for (int by = 0; by < side; by += 4) for (int bx = 0; bx < side; bx += 4) {
            for (int i = 0; i < 16; i++) c[i] = px[Math.min(by + (i >> 2), side - 1) * side + Math.min(bx + (i & 3), side - 1)];
            put(out, alpha(c));
            put(out, color(c));
        }
    }

    private static void put(ByteBuffer out, long v) {
        for (int i = 0; i < 8; i++, v >>>= 8) out.put((byte) v);
    }

    private static long alpha(int[] c) {
        int lo = 255, hi = 0;
        for (int p : c) {
            lo = Math.min(lo, p >>> 24);
            hi = Math.max(hi, p >>> 24);
        }
        long v = hi | lo << 8;
        if (hi == lo) return v;
        for (int i = 0; i < 16; i++) {
            int step = (((c[i] >>> 24) - lo) * 14 + (hi - lo)) / (2 * (hi - lo));     // 7 = hi, 0 = lo
            v |= (long) (step == 7 ? 0 : step == 0 ? 1 : 8 - step) << 16 + i * 3;
        }
        return v;
    }

    private static long color(int[] c) {
        float mr = 0, mg = 0, mb = 0;
        for (int p : c) {
            mr += p >> 16 & 255;
            mg += p >> 8 & 255;
            mb += p & 255;
        }
        mr /= 16; mg /= 16; mb /= 16;
        float rr = 0, rg = 0, rb = 0, gg = 0, gb = 0, bb = 0;
        for (int p : c) {
            float r = (p >> 16 & 255) - mr, g = (p >> 8 & 255) - mg, b = (p & 255) - mb;
            rr += r * r; rg += r * g; rb += r * b; gg += g * g; gb += g * b; bb += b * b;
        }
        float x = .5f, y = .7f, z = .5f;                                // the line the colours lie along
        for (int i = 0; i < 4; i++) {
            float a = rr * x + rg * y + rb * z, b = rg * x + gg * y + gb * z, d = rb * x + gb * y + bb * z;
            float len = Math.max(Math.abs(a), Math.max(Math.abs(b), Math.abs(d)));
            if (len < 1e-4f) break;
            x = a / len; y = b / len; z = d / len;
        }
        float norm = (float) Math.sqrt(x * x + y * y + z * z);
        x /= norm; y /= norm; z /= norm;
        float lo = 0, hi = 0;
        for (int p : c) {
            float t = ((p >> 16 & 255) - mr) * x + ((p >> 8 & 255) - mg) * y + ((p & 255) - mb) * z;
            lo = Math.min(lo, t);
            hi = Math.max(hi, t);
        }
        float in = (hi - lo) / 32;
        lo += in; hi -= in;
        int a = pack(mr + x * hi, mg + y * hi, mb + z * hi), b = pack(mr + x * lo, mg + y * lo, mb + z * lo);
        if (a == b) return a | (long) b << 16;
        if (a < b) {
            int t = a;
            a = b;
            b = t;
        }
        int ar = (a >> 11) * 255 / 31, ag = (a >> 5 & 63) * 255 / 63, ab = (a & 31) * 255 / 31;
        int dr = (b >> 11) * 255 / 31 - ar, dg = (b >> 5 & 63) * 255 / 63 - ag, db = (b & 31) * 255 / 31 - ab, len = dr * dr + dg * dg + db * db;
        long v = a | (long) b << 16;
        for (int i = 0; i < 16; i++) {
            int t = ((c[i] >> 16 & 255) - ar) * dr + ((c[i] >> 8 & 255) - ag) * dg + ((c[i] & 255) - ab) * db;
            int step = Math.max(0, Math.min(3, (t * 6 + len) / (2 * len)));           // 0 = a, 3 = b
            v |= (long) (step == 0 ? 0 : step == 3 ? 1 : step + 1) << 32 + i * 2;
        }
        return v;
    }

    private static int pack(float r, float g, float b) { return level(r, 31) << 11 | level(g, 63) << 5 | level(b, 31); }

    private static int level(float v, int top) { return Math.max(0, Math.min(top, (int) (v * top / 255 + .5f))); }
}
