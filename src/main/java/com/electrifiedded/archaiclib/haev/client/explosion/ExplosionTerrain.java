package com.electrifiedded.archaiclib.haev.client.explosion;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/** Two fixed heightfields: metre-resolution near the source, broad coverage outside it.
 * A bounded, direct-mapped metre grid supplies detail requested by moving particles.
 * Only refresh() touches the world, on the client tick. Unknown cells use the broad surface estimate.
 * This is a surface-flow approximation, not a voxel solver (overhangs use their upper surface).
 */
final class ExplosionTerrain {
    private static final int SIZE = 65, HALF = SIZE / 2, COUNT = SIZE * SIZE;
    private final float[] near = new float[COUNT], far = new float[COUNT];
    private final boolean[] nearValid = new boolean[COUNT], farValid = new boolean[COUNT];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private static final int DETAIL = 4096, QUEUE = 512;
    private final long[] keys = new long[DETAIL], requests = new long[QUEUE];
    private final float[] detail = new float[DETAIL];
    private final int[] sampled = new int[DETAIL];
    private final boolean[] detailValid = new boolean[DETAIL], pending = new boolean[DETAIL];
    private int read, write, epoch;
    private double x, z;
    private float fallback, spacing;
    private int cursor;

    void reset(double x, double y, double z, float radius) {
        this.x = Math.floor(x); this.z = Math.floor(z); fallback = (float) y;
        spacing = Math.max(1, radius * 4.2f / HALF); cursor = 0;
        read = write = epoch = 0;
        for (int i = 0; i < DETAIL; i++) { detailValid[i] = false; pending[i] = false; sampled[i] = -100; }
        for (int i = 0; i < COUNT; i++) {
            near[i] = far[i] = fallback;
            nearValid[i] = farValid[i] = false;
        }
    }

    /** Centre-out initialization gives the initial fireball/debris useful terrain first.
     * Repeated passes pick up arriving/destructed chunks; never request a chunk load.
     */
    void refresh(World world, int budget) {
        epoch++;
        int consumed = 0;
        // Reserve half the column budget for metre-resolution collision probes along particle paths.
        for (int n = 0, limit = budget / 2; n < limit && read != write; n++) {
            long key = requests[read++ & (QUEUE - 1)];
            int slot = hash(key);
            pending[slot] = false;
            keys[slot] = key;
            sample(world, detail, detailValid, slot, (int) (key >> 32), (int) key);
            sampled[slot] = epoch; consumed++;
        }
        budget = (budget - consumed) / 2;
        for (int n = 0; n < budget; n++) {
            int index = cursor++ % COUNT;
            // Permute row-major cells into expanding square rings, with no sort/scratch storage.
            int ring = (int) Math.ceil((Math.sqrt(index + 1) - 1) * .5);
            int ix = 0, iz = 0;
            if (ring > 0) {
                int side = ring * 2, offset = index - (side - 1) * (side - 1);
                int edge = offset / side, along = offset % side;
                switch (edge) {
                    case 0 -> { ix = -ring + along; iz = -ring; }
                    case 1 -> { ix = ring; iz = -ring + along; }
                    case 2 -> { ix = ring - along; iz = ring; }
                    default -> { ix = -ring; iz = ring - along; }
                }
            }
            int cell = (iz + HALF) * SIZE + ix + HALF;
            sample(world, near, nearValid, cell, (int) x + ix, (int) z + iz);
            sample(world, far, farValid, cell, (int) Math.floor(x + ix * spacing), (int) Math.floor(z + iz * spacing));
        }
        if (cursor >= COUNT) cursor %= COUNT;
    }

    private void sample(World world, float[] heights, boolean[] valid, int cell, int wx, int wz) {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(wx >> 4, wz >> 4);
        if (chunk == null) { valid[cell] = false; return; }
        int top = Math.min(255, chunk.getHeightValue(wx & 15, wz & 15));
        // Collision tops ignore grass/fire/non-solid foliage and preserve slabs, snow and walls.
        for (int y = top; y >= Math.max(0, top - 24); y--) {
            pos.setPos(wx, y, wz);
            IBlockState state = chunk.getBlockState(pos);
            AxisAlignedBB box = state.getCollisionBoundingBox(world, pos);
            if (box != null && box.maxY > box.minY) {
                heights[cell] = (float) (y + box.maxY); valid[cell] = true; return;
            }
        }
        valid[cell] = false;
    }

    float cellSize(double wx, double wz) {
        int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
        return slot(bx, bz) >= 0 || (Math.abs(wx - x) < HALF - 2 && Math.abs(wz - z) < HALF - 2) ? 1 : spacing;
    }

    float height(double wx, double wz) {
        int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
        request(bx, bz);
        request(bx + 1, bz); request(bx, bz + 1); request(bx + 1, bz + 1);
        int a = slot(bx, bz), b = slot(bx + 1, bz), c = slot(bx, bz + 1), d = slot(bx + 1, bz + 1);
        if (a >= 0 && b >= 0 && c >= 0 && d >= 0) {
            float fx = (float) (wx - bx), fz = (float) (wz - bz);
            return (detail[a] * (1 - fx) + detail[b] * fx) * (1 - fz)
                    + (detail[c] * (1 - fx) + detail[d] * fx) * fz;
        }
        boolean close = Math.abs(wx - x) < HALF - 2 && Math.abs(wz - z) < HALF - 2;
        float step = close ? 1 : spacing;
        double gx = (wx - x) / step + HALF, gz = (wz - z) / step + HALF;
        int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
        if (ix < 0 || iz < 0 || ix >= SIZE - 1 || iz >= SIZE - 1) return fallback;
        float[] h = close ? near : far;
        boolean[] valid = close ? nearValid : farValid;
        int i = iz * SIZE + ix;
        // Do not invent ramps between known terrain and missing chunks.
        if (!valid[i] || !valid[i + 1] || !valid[i + SIZE] || !valid[i + SIZE + 1]) return fallback;
        float fx = (float) (gx - ix), fz = (float) (gz - iz);
        return (h[i] * (1 - fx) + h[i + 1] * fx) * (1 - fz)
                + (h[i + SIZE] * (1 - fx) + h[i + SIZE + 1] * fx) * fz;
    }

    /** Nearest cached collision top keeps single-block walls sharp instead of smoothing them away. */
    float obstacle(double wx, double wz) {
        int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
        request(bx, bz);
        int cached = slot(bx, bz);
        if (cached >= 0) return detail[cached];
        boolean close = Math.abs(wx - x) < HALF - 2 && Math.abs(wz - z) < HALF - 2;
        float step = close ? 1 : spacing;
        int ix = (int) Math.round((wx - x) / step) + HALF;
        int iz = (int) Math.round((wz - z) / step) + HALF;
        if (ix < 0 || iz < 0 || ix >= SIZE || iz >= SIZE) return fallback;
        int i = iz * SIZE + ix;
        return (close ? nearValid : farValid)[i] ? (close ? near : far)[i] : fallback;
    }

    void prefetch(double wx, double wz) {
        int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) request(bx + dx, bz + dz);
    }

    private static long key(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }
    private static int hash(long key) {
        long mixed = key ^ (key >>> 33);
        mixed *= 0xff51afd7ed558ccdL;
        return (int) (mixed ^ (mixed >>> 33)) & (DETAIL - 1);
    }
    private int slot(int x, int z) {
        long key = key(x, z);
        int i = hash(key);
        return detailValid[i] && keys[i] == key ? i : -1;
    }
    private void request(int x, int z) {
        long key = key(x, z);
        int i = hash(key);
        // Revalidate at one-second intervals; avoid starving new requests with already cached columns.
        if (pending[i] || (keys[i] == key && epoch - sampled[i] < 20) || write - read >= QUEUE) return;
        pending[i] = true; requests[write++ & (QUEUE - 1)] = key;
    }
}
