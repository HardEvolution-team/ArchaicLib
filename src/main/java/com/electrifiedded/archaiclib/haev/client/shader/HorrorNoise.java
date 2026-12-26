package com.electrifiedded.archaiclib.haev.client.shader;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL12;

import java.nio.ByteBuffer;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import static org.lwjgl.opengl.GL11.*;

/** Seamless 64x64x64 noise for clouds, mist, water and stains: r = billows (Perlin-Worley), g = cells, b = fine cells. */
final class HorrorNoise {
    private static final int N = 64;

    private HorrorNoise() {}

    static int create() {
        float[][] out = new float[3][N * N * N];
        float[][] lattice = new float[4][], points = new float[4][];
        SplittableRandom rnd = new SplittableRandom(666);
        for (int i = 0; i < 4; i++) {
            int n = 4 << i;
            lattice[i] = new float[n * n * n];
            for (int j = 0; j < lattice[i].length; j++) lattice[i][j] = (float) rnd.nextDouble();
            points[i] = new float[n * n * n * 3];
            for (int j = 0; j < points[i].length; j++) points[i][j] = (float) rnd.nextDouble();
        }
        IntStream.range(0, N).parallel().forEach(z -> {
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                float fx = (x + .5f) / N, fy = (y + .5f) / N, fz = (z + .5f) / N, v = 0, a = .5f;
                float[] w = new float[4];
                for (int i = 0; i < 4; i++) {
                    int n = 4 << i;
                    v += a * value(lattice[i], n, fx * n, fy * n, fz * n);
                    a *= .5f;
                    w[i] = 1 - cells(points[i], n, fx * n, fy * n, fz * n);
                }
                int at = (z * N + y) * N + x;
                float worley = w[0] * .6f + w[1] * .28f + w[2] * .12f;
                out[0][at] = v * .62f + worley * .38f;
                out[1][at] = w[1] * .6f + w[2] * .28f + w[3] * .12f;
                out[2][at] = w[2] * .65f + w[3] * .35f;
            }
        });
        for (float[] c : out) {
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (float f : c) { lo = Math.min(lo, f); hi = Math.max(hi, f); }
            for (int i = 0; i < c.length; i++) c[i] = (c[i] - lo) / (hi - lo);
        }
        ByteBuffer b = BufferUtils.createByteBuffer(N * N * N * 4);
        for (int i = 0; i < N * N * N; i++) {
            for (float[] c : out) b.put((byte) (c[i] * 255));
            b.put((byte) 255);
        }
        b.flip();
        int id = glGenTextures();
        glBindTexture(GL12.GL_TEXTURE_3D, id);
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL_RGBA8, N, N, N, 0, GL_RGBA, GL_UNSIGNED_BYTE, b);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        return id;
    }

    private static float value(float[] l, int n, float x, float y, float z) {
        int xi = (int) x, yi = (int) y, zi = (int) z;
        float fx = smooth(x - xi), fy = smooth(y - yi), fz = smooth(z - zi), sum = 0;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2;
            sum += l[((zi + dz) % n * n + (yi + dy) % n) * n + (xi + dx) % n]
                    * (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
        }
        return sum;
    }

    private static float smooth(float f) { return f * f * f * (f * (f * 6 - 15) + 10); }

    private static float cells(float[] p, int n, float x, float y, float z) {
        int xi = (int) x, yi = (int) y, zi = (int) z;
        float best = 9;
        for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int at = (((zi + dz + n) % n * n + (yi + dy + n) % n) * n + (xi + dx + n) % n) * 3;
            float ax = xi + dx + p[at] - x, ay = yi + dy + p[at + 1] - y, az = zi + dz + p[at + 2] - z;
            best = Math.min(best, ax * ax + ay * ay + az * az);
        }
        return Math.min(1, (float) Math.sqrt(best));
    }
}
