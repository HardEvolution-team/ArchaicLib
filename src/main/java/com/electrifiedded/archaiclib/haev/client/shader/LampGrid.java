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
 * Lamps around the camera for the shaders: a list of up to {@link #MAX} and, for every 8x8x8 blocks, the 64 that light
 * it most. Sorted on a thread of its own, the render thread only uploads finished lists.
 */
final class LampGrid {
    /** Floats per lamp: position, size, colour times brightness, range. */
    static final int STRIDE = 8;
    private static final int SIZE = 4096, CX = 32, CY = 16, CZ = 32, PER = 64;
    /** Lamps that move, such as dropped torches: their places are the last of the list and belong to no cell. */
    static final int MOVERS = 16;
    private static final int MAX = SIZE - MOVERS;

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
        if (all.size() > CROWD) all = thinned(all);
        FloatBuffer data = BufferUtils.createFloatBuffer(SIZE * 8);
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
        data.position(0).limit(SIZE * 8);
        // A cell is 8x8 texels, its lamps come first, the strongest ones ahead, and empty places last.
        ShortBuffer out = BufferUtils.createShortBuffer(ids.length);
        for (int c = 0; c < CX * CY * CZ; c++) {
            int x = c % CX, y = c / CX % CY, z = c / CX / CY, from = c * PER;
            for (int i = from + 1; i < from + PER; i++) {
                float w = weights[i];
                int id = ids[i], j = i - 1;
                if (id == 0) continue;
                for (; j >= from && weights[j] < w; j--) {
                    weights[j + 1] = weights[j];
                    ids[j + 1] = ids[j];
                }
                weights[j + 1] = w;
                ids[j + 1] = id;
            }
            for (int k = 0; k < PER && ids[from + k] != 0; k++)
                out.put((z * CY * 8 + y * 8 + (k >> 3)) * CX * 8 + x * 8 + (k & 7), (short) ids[from + k]);
        }
        return new Built(gen, n, data, out);
    }

    private static final int CROWD = 56;

    /**
     * Where lamps are so dense that a cell could not hold all in reach, each one reaches less far. Its light then fades
     * to nothing before the cell has to leave it out, else there would be dark squares.
     */
    private static List<float[]> thinned(List<float[]> all) {
        List<float[]> out = new ArrayList<>(all.size());
        int[] near = new int[64];
        for (float[] l : all) {
            Arrays.fill(near, 0);
            double most = l[7] + 5;
            for (float[] o : all) {
                double d = sq(l[0] - o[0]) + sq(l[1] - o[1]) + sq(l[2] - o[2]);
                if (d < most * most) near[Math.min(63, (int) (Math.sqrt(d) * 2))]++;
            }
            int sum = 0, r = 0;
            while (r < 64 && sum + near[r] <= CROWD) sum += near[r++];
            if (r < 64) (l = l.clone())[7] = Math.max(5, Math.min(l[7], r * .5f - 5));
            out.add(l);
        }
        return out;
    }

    private final FloatBuffer moving = BufferUtils.createFloatBuffer(MOVERS * 8);

    /** Places the moving lamps; {@link #bind} was called before. */
    void movers(int dataUnit, float[] list, int n) {
        if (n == 0) return;
        moving.clear();
        for (int i = 0; i < n * STRIDE; i += STRIDE) {
            moving.put((float) (list[i] - Math.floor(list[i] / 256) * 256)).put(list[i + 1]).put((float) (list[i + 2] - Math.floor(list[i + 2] / 256) * 256));
            moving.put(list, i + 3, 5);
        }
        moving.flip();
        org.lwjgl.opengl.GL13.glActiveTexture(dataUnit);
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, (MAX & 63) * 2, MAX >> 6, 0, n * 2, 1, 1, GL_RGBA, GL_FLOAT, moving);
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
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_RGBA32F, 128, SIZE / 64, 1, 0, GL_RGBA, GL_FLOAT, BufferUtils.createFloatBuffer(SIZE * 8));
        }
        glBindTexture(GL12.GL_TEXTURE_3D, lamps);
        boolean fits = now != null && now.generation == generation;
        if (fits) GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, 0, 128, SIZE / 64, 1, GL_RGBA, GL_FLOAT, now.lamps);
        org.lwjgl.opengl.GL13.glActiveTexture(cellUnit);
        if (cells == 0) {
            cells = texture();
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_R16UI, CX * 8, CY * 8, CZ, 0, GL30.GL_RED_INTEGER, GL_UNSIGNED_SHORT,
                    BufferUtils.createShortBuffer(CX * CY * CZ * PER));
        }
        glBindTexture(GL12.GL_TEXTURE_3D, cells);
        if (fits) {
            GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, 0, CX * 8, CY * 8, CZ, GL30.GL_RED_INTEGER, GL_UNSIGNED_SHORT, now.cells);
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
