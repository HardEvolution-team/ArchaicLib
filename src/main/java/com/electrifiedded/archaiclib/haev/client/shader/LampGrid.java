package com.electrifiedded.archaiclib.haev.client.shader;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.lwjgl.opengl.GL11.*;

/**
 * Lamps around the camera for the shaders: a list of up to {@link #MAX} and, for every 8x8x8 blocks, the 16 that light
 * it most. Sorted on a thread of its own, the render thread only uploads finished lists.
 */
final class LampGrid {
    /** Floats per lamp: position, size, colour times brightness, range. */
    static final int STRIDE = 8;
    private static final int MAX = 4096, CX = 32, CY = 16, CZ = 32, PER = 16;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ArchaicLib lamps");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    private record Built(int generation, int count, FloatBuffer lamps, ShortBuffer cells) {}

    private volatile Built ready;
    private volatile boolean busy;
    private volatile int generation;
    private int lamps, cells, count;

    boolean busy() { return busy; }

    int count() { return count; }

    /** {@code sections}: lamps of every section of the volume; the arrays are never changed after they are made. */
    void build(float[][] sections, int cx, int cy, int cz) {
        busy = true;
        int gen = generation;
        WORKER.execute(() -> {
            try {
                ready = sort(gen, sections, cx * 16, cy * 16, cz * 16);
            } catch (Throwable t) {
                com.electrifiedded.archaiclib.haev.HaevModule.LOGGER.error("[Shaders] lamps", t);
            } finally {
                busy = false;
            }
        });
    }

    private static Built sort(int gen, float[][] sections, int x0, int y0, int z0) {
        List<float[]> all = new ArrayList<>();
        for (float[] s : sections) if (s != null) for (int i = 0; i < s.length; i += STRIDE) all.add(Arrays.copyOfRange(s, i, i + STRIDE));
        if (all.size() > MAX) {
            all.sort(Comparator.comparingDouble(l -> sq(l[0] - x0) + sq(l[1] - y0) + sq(l[2] - z0)));
            all = all.subList(0, MAX);
        }
        FloatBuffer data = BufferUtils.createFloatBuffer(MAX * 8);
        int[] ids = new int[CX * CY * CZ * PER];
        float[] weights = new float[ids.length];
        int minX = (x0 >> 3) - CX / 2, minY = (y0 >> 3) - CY / 2, minZ = (z0 >> 3) - CZ / 2, n = 0;
        for (float[] l : all) {
            n++;
            data.put((float) (l[0] - Math.floor(l[0] / 256) * 256)).put(l[1]).put((float) (l[2] - Math.floor(l[2] / 256) * 256));
            data.put(l, 3, 5);
            float range = l[7], power = l[4] * .21f + l[5] * .72f + l[6] * .07f;
            for (int y = Math.max(floor8(l[1] - range), minY); y <= Math.min(floor8(l[1] + range), minY + CY - 1); y++)
                for (int z = Math.max(floor8(l[2] - range), minZ); z <= Math.min(floor8(l[2] + range), minZ + CZ - 1); z++)
                    for (int x = Math.max(floor8(l[0] - range), minX); x <= Math.min(floor8(l[0] + range), minX + CX - 1); x++) {
                        double d = sq(gap(l[0], x)) + sq(gap(l[1], y)) + sq(gap(l[2], z));
                        if (d >= range * range) continue;
                        float w = (float) (power / (d + 4));
                        int at = (((z & CZ - 1) * CY + (y & CY - 1)) * CX + (x & CX - 1)) * PER, worst = at;
                        for (int i = at + 1; i < at + PER; i++) if (weights[i] < weights[worst]) worst = i;
                        if (weights[worst] < w) {
                            weights[worst] = w;
                            ids[worst] = n;
                        }
                    }
        }
        data.position(0).limit(MAX * 8);
        // A cell is 4x4 texels, its lamps come first and empty places last.
        ShortBuffer out = BufferUtils.createShortBuffer(ids.length);
        for (int c = 0; c < CX * CY * CZ; c++) {
            int x = c % CX, y = c / CX % CY, z = c / CX / CY, k = 0;
            for (int i = 0; i < PER; i++) {
                int id = ids[c * PER + i];
                if (id == 0) continue;
                out.put((z * CY * 4 + y * 4 + (k >> 2)) * CX * 4 + x * 4 + (k & 3), (short) id);
                k++;
            }
        }
        return new Built(gen, n, data, out);
    }

    private static double sq(double a) { return a * a; }
    private static int floor8(double a) { return (int) Math.floor(a) >> 3; }
    private static double gap(double a, int cell) { return Math.max(0, Math.max(cell * 8 - a, a - cell * 8 - 8)); }

    /** The unpack buffer is unbound. Leaves the textures bound to the two units. */
    void bind(int dataUnit, int cellUnit) {
        Built now = ready;
        ready = null;
        org.lwjgl.opengl.GL13.glActiveTexture(dataUnit);
        if (lamps == 0) {
            lamps = texture();
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_RGBA32F, 128, MAX / 64, 1, 0, GL_RGBA, GL_FLOAT, BufferUtils.createFloatBuffer(MAX * 8));
        }
        glBindTexture(GL12.GL_TEXTURE_3D, lamps);
        boolean fits = now != null && now.generation == generation;
        if (fits) GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, 0, 128, MAX / 64, 1, GL_RGBA, GL_FLOAT, now.lamps);
        org.lwjgl.opengl.GL13.glActiveTexture(cellUnit);
        if (cells == 0) {
            cells = texture();
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_R16UI, CX * 4, CY * 4, CZ, 0, GL30.GL_RED_INTEGER, GL_UNSIGNED_SHORT,
                    BufferUtils.createShortBuffer(CX * CY * CZ * PER));
        }
        glBindTexture(GL12.GL_TEXTURE_3D, cells);
        if (fits) {
            GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, 0, CX * 4, CY * 4, CZ, GL30.GL_RED_INTEGER, GL_UNSIGNED_SHORT, now.cells);
            count = now.count;
        }
    }

    private static int texture() {
        int id = glGenTextures();
        glBindTexture(GL12.GL_TEXTURE_3D, id);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        return id;
    }

    void delete() {
        generation++;
        ready = null;
        if (lamps != 0) glDeleteTextures(lamps);
        if (cells != 0) glDeleteTextures(cells);
        lamps = cells = count = 0;
    }
}
