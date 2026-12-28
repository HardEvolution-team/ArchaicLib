package com.electrifiedded.archaiclib.haev.client.shader;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.IWorldEventListener;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Comparator;

import static org.lwjgl.opengl.GL11.*;

/**
 * The world around the camera as a 256x128x256 3D texture, one texel per block: r = solid, g = sky light,
 * b = block light, a = kind of block ({@link BlockPaint}); a second one of the same shape holds colours. Addressed modulo its size, so walking only refills the sections that
 * come into range. Shaders trace shadows and read light from it. At most {@link #BUDGET} ns are spent per
 * frame on new sections and {@link #UPKEEP} on changed ones.
 */
final class LightVolume implements IWorldEventListener {
    private static final int W = 16, H = 8, SLOTS = W * H * W;
    private static final long BUDGET = 2_000_000L, UPKEEP = 700_000L;
    private static final byte FULL_LIGHT = (byte) 255;
    /** Above this many lamps in a section, whole blocks (lava) and small lamps (torches) of a kind are merged into bigger ones. */
    private static final int MANY = 24, MANY_SMALL = 200;
    /** Sections nearer than this (index in {@link #order}) are kept up to date every frame, others every eighth. */
    private static final int CLOSE = 250;

    private final int[] sx = new int[SLOTS], sy = new int[SLOTS], sz = new int[SLOTS];
    /** 0 = needs filling, 1 = filled, 2 = its chunk was not loaded yet */
    private final byte[] status = new byte[SLOTS];
    private final boolean[] water = new boolean[SLOTS];
    private final int[][] order;
    private final BlockPaint paint = new BlockPaint();
    private final ByteBuffer cells = BufferUtils.createByteBuffer(4096 * 4), colors = BufferUtils.createByteBuffer(4096 * 4);
    private final float[][] lamps = new float[SLOTS][];
    private final BlockPaint.Paint[] found = new BlockPaint.Paint[4096];
    private final LampGrid grid = new LampGrid();
    private boolean lampsChanged;
    private int gridX, gridY, gridZ;
    private WorldClient world;
    private final ByteBuffer jumps = BufferUtils.createByteBuffer(4096);
    private final byte[] kinds = new byte[4096];
    /** Check sum of what the textures hold for every slot. */
    private final long[] sums = new long[SLOTS];
    private final java.util.zip.CRC32 crc = new java.util.zip.CRC32();
    private final ByteBuffer stuffs = BufferUtils.createByteBuffer(8192);
    private int texture, tints, skips, stuff, refresh, waterSections;

    LightVolume() {
        order = new int[SLOTS][];
        int n = 0;
        for (int y = -H / 2; y < H / 2; y++) for (int z = -W / 2; z < W / 2; z++) for (int x = -W / 2; x < W / 2; x++)
            order[n++] = new int[]{x, y, z};
        Arrays.sort(order, Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1] + o[2] * o[2]));
    }

    BlockPaint paint() { return paint; }

    int lampCount() { return grid.count(); }

    /** Binds everything but the light itself. */
    void bindColors(int tintUnit, int dataUnit, int cellUnit) {
        GL13.glActiveTexture(tintUnit);
        glBindTexture(GL12.GL_TEXTURE_3D, tints);
        grid.bind(dataUnit, cellUnit);
    }

    void movers(int dataUnit, float[] list, int n) { grid.movers(dataUnit, list, n); }

    void bindSkips(int unit) {
        GL13.glActiveTexture(unit);
        glBindTexture(GL12.GL_TEXTURE_3D, skips);
    }

    void bindStuff(int unit) {
        GL13.glActiveTexture(unit);
        glBindTexture(GL12.GL_TEXTURE_3D, stuff);
    }

    private static final int CASTER = 1, WET = 2, GLASS = 4;
    /** Nothing in the whole section. */
    private static final byte NOTHING = 4 | 3 << 3 | 3 << 5;

    /**
     * Turns {@link #kinds} into jumps, so that a ray crosses empty air in a few steps. Bits 0-2, casters of shadows:
     * 0 = here is one, 1 = go to the next block, 2, 3, 4 = the 4, 8, 16 blocks wide cube around is empty. Bits 3-4 water
     * and 5-6 glass: 0 = here, 1 = next block, 2 = 4 blocks, 3 = 16 blocks.
     */
    private void jumps() {
        int all = 0;
        int[] four = new int[64], eight = new int[8];
        for (int i = 0; i < 4096; i++) {
            int k = kinds[i];
            if (k == 0) continue;
            int x = i & 15, y = i >> 4 & 15, z = i >> 8;
            all |= k;
            four[(z >> 2) << 4 | (y >> 2) << 2 | x >> 2] |= k;
            eight[(z >> 3) << 2 | (y >> 3) << 1 | x >> 3] |= k;
        }
        jumps.clear();
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, y = i >> 4 & 15, z = i >> 8, k = kinds[i];
            int f = four[(z >> 2) << 4 | (y >> 2) << 2 | x >> 2], e = eight[(z >> 3) << 2 | (y >> 3) << 1 | x >> 3];
            int solid = (k & CASTER) != 0 ? 0 : (all & CASTER) == 0 ? 4 : (e & CASTER) == 0 ? 3 : (f & CASTER) == 0 ? 2 : 1;
            int wet = (k & WET) != 0 ? 0 : (all & WET) == 0 ? 3 : (f & WET) == 0 ? 2 : 1;
            int glass = (k & GLASS) != 0 ? 0 : (all & GLASS) == 0 ? 3 : (f & GLASS) == 0 ? 2 : 1;
            jumps.put((byte) (solid | wet << 3 | glass << 5));
        }
        jumps.flip();
    }

    boolean hasWater() { return waterSections > 0; }

    /** The caller has saved the texture bindings and unbound the unpack buffer. */
    void update(WorldClient now, double x, double y, double z) {
        if (now != world) {
            if (world != null) world.removeEventListener(this);
            world = now;
            world.addEventListener(this);
            Arrays.fill(status, (byte) 0);
            Arrays.fill(water, false);
            Arrays.fill(lamps, null);
            lampsChanged = true;
            waterSections = 0;
        }
        glBindTexture(GL12.GL_TEXTURE_3D, texture);
        if (texture == 0) create();
        int cx = MathHelper.floor(x + 8) >> 4, cy = MathHelper.floor(y + 8) >> 4, cz = MathHelper.floor(z + 8) >> 4;
        refresh = (refresh + 1) % SLOTS;
        boolean retry = refresh % 20 == 0;
        long start = System.nanoTime();
        for (int i = 0; i < SLOTS; i++) {
            int[] o = order[i];
            int ax = cx + o[0], ay = cy + o[1], az = cz + o[2], slot = slot(ax, ay, az);
            boolean same = sx[slot] == ax && sy[slot] == ay && sz[slot] == az;
            if (same && status[slot] == 1 && i != refresh) continue;
            if (same && status[slot] == 2 && !retry) continue;
            if (same && status[slot] == 0 && i > CLOSE && (slot + refresh & 7) != 0) continue;
            sx[slot] = ax;
            sy[slot] = ay;
            sz[slot] = az;
            fill(slot, ax, ay, az);
            if (System.nanoTime() - start > (same ? UPKEEP : BUDGET)) break;
        }
        if ((lampsChanged || cx != gridX || cy != gridY || cz != gridZ) && !grid.busy()) {
            lampsChanged = false;
            grid.build(lamps.clone(), gridX = cx, gridY = cy, gridZ = cz);
        }
    }

    private static int slot(int x, int y, int z) { return (y & H - 1) * W * W + (z & W - 1) * W + (x & W - 1); }

    private void create() {
        texture = glGenTextures();
        glBindTexture(GL12.GL_TEXTURE_3D, texture);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        ByteBuffer empty = BufferUtils.createByteBuffer(256 * 128 * 256 * 4);
        while (empty.hasRemaining()) empty.put((byte) 0).put(FULL_LIGHT).put((byte) 0).put((byte) 0);
        empty.flip();
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL_RGBA8, 256, 128, 256, 0, GL_RGBA, GL_UNSIGNED_BYTE, empty);
        tints = exact();
        while (empty.hasRemaining()) empty.putInt(0);
        empty.flip();
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL_RGBA8, 256, 128, 256, 0, GL_RGBA, GL_UNSIGNED_BYTE, empty);
        stuff = exact();
        empty.clear().limit(256 * 128 * 256 * 2);
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_R16UI, 256, 128, 256, 0, GL30.GL_RED_INTEGER, GL_UNSIGNED_SHORT, empty);
        skips = exact();
        empty.clear();
        while (empty.position() < 256 * 128 * 256) empty.put(NOTHING);
        empty.flip();
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_R8UI, 256, 128, 256, 0, GL30.GL_RED_INTEGER, GL_UNSIGNED_BYTE, empty);
        glBindTexture(GL12.GL_TEXTURE_3D, texture);
        Arrays.fill(status, (byte) 0);
        Arrays.fill(sums, 0);
    }

    /** A new texture of whole numbers, bound. */
    private static int exact() {
        int id = glGenTextures();
        glBindTexture(GL12.GL_TEXTURE_3D, id);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        return id;
    }

    private static byte root(float c) { return (byte) (int) (Math.sqrt(Math.max(0, Math.min(1, c))) * 255 + .5); }

    private void fill(int slot, int ax, int ay, int az) {
        cells.clear();
        colors.clear();
        stuffs.clear();
        while (stuffs.hasRemaining()) stuffs.putLong(0);
        stuffs.flip();
        int shining = 0;
        Arrays.fill(kinds, (byte) 0);
        boolean sky = world.provider.hasSkyLight(), wet = false, glass = false;
        Chunk chunk = world.getChunkProvider().getLoadedChunk(ax, az);
        status[slot] = (byte) (chunk == null ? 2 : 1);
        if (chunk == null || ay < 0 || ay > 15) {
            byte s = sky && (ay >= 0 || chunk == null) ? FULL_LIGHT : 0;
            for (int i = 0; i < 4096; i++) {
                cells.put((byte) 0).put(s).put((byte) 0).put((byte) 0);
                colors.putInt(0);
            }
        } else {
            ExtendedBlockStorage storage = chunk.getBlockStorageArray()[ay];
            boolean none = storage == Chunk.NULL_BLOCK_STORAGE;
            IBlockState last = null;
            BlockPaint.Paint p = null;
            byte r = 0, g = 0, b = 0, a = 0;
            for (int z = 0; z < 16; z++) for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                if (none) {
                    boolean open = sky && (ay << 4 | y) >= chunk.getHeightValue(x, z);
                    cells.put((byte) 0).put(open ? FULL_LIGHT : 0).put((byte) 0).put((byte) 0);
                    colors.putInt(0);
                    continue;
                }
                IBlockState state = storage.get(x, y, z);
                if (state != last) {
                    last = state;
                    p = paint.of(state);
                    r = root(p.r);
                    g = root(p.g);
                    b = root(p.b);
                    a = (byte) (p.level * 17);
                }
                int kind = p.kind;
                short stuff = p.asks ? ReliefTextures.placed(state, world, new BlockPos(ax << 4 | x, ay << 4 | y, az << 4 | z)) : p.stuff;
                if (stuff != 0) stuffs.putShort((z << 8 | y << 4 | x) * 2, stuff);
                wet |= kind == BlockPaint.WATER;
                glass |= kind == BlockPaint.GLASS;
                kinds[z << 8 | y << 4 | x] = (byte) (kind == 0 ? 0 : kind == BlockPaint.WATER ? WET : kind == BlockPaint.GLASS ? CASTER | GLASS : CASTER);
                if (p.level > 1) {
                    found[z << 8 | y << 4 | x] = p;
                    shining++;
                }
                cells.put(kind >= BlockPaint.METAL ? (byte) 255 : 0)
                        .put((byte) (sky ? 17 * storage.getSkyLight(x, y, z) : 0))
                        .put((byte) (17 * storage.getBlockLight(x, y, z))).put((byte) kind);
                colors.put(r).put(g).put(b).put(a);
            }
        }
        float[] shine = shining == 0 ? null : lamps(shining, ax << 4, ay << 4, az << 4);
        if (!Arrays.equals(shine, lamps[slot])) {
            lamps[slot] = shine;
            lampsChanged = true;
        }
        if (water[slot] != (wet || glass)) waterSections += wet || glass ? 1 : -1;
        water[slot] = wet || glass;
        cells.flip();
        colors.flip();
        long sum = (sum(cells) << 32 | sum(colors)) + sum(stuffs) * 0x9E3779B97F4A7C15L;
        if (sum == sums[slot]) return;
        sums[slot] = sum;
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, (ax & W - 1) << 4, (ay & H - 1) << 4, (az & W - 1) << 4,
                16, 16, 16, GL_RGBA, GL_UNSIGNED_BYTE, cells);
        glBindTexture(GL12.GL_TEXTURE_3D, tints);
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, (ax & W - 1) << 4, (ay & H - 1) << 4, (az & W - 1) << 4,
                16, 16, 16, GL_RGBA, GL_UNSIGNED_BYTE, colors);
        jumps();
        glBindTexture(GL12.GL_TEXTURE_3D, skips);
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, (ax & W - 1) << 4, (ay & H - 1) << 4, (az & W - 1) << 4,
                16, 16, 16, GL30.GL_RED_INTEGER, GL_UNSIGNED_BYTE, jumps);
        glBindTexture(GL12.GL_TEXTURE_3D, stuff);
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, (ax & W - 1) << 4, (ay & H - 1) << 4, (az & W - 1) << 4,
                16, 16, 16, GL30.GL_RED_INTEGER, GL_UNSIGNED_SHORT, stuffs);
        glBindTexture(GL12.GL_TEXTURE_3D, texture);
    }

    private long sum(ByteBuffer b) {
        crc.reset();
        crc.update(b);
        b.rewind();
        return crc.getValue();
    }

    /** Lamps of the section in {@link #found}, which is emptied. Lamps walled in on all sides are left out. */
    private float[] lamps(int shining, int x0, int y0, int z0) {
        int n = 0, big = 0;
        for (BlockPaint.Paint p : found) if (p != null && p.size > .5f) big++;
        boolean manyBig = big > MANY, manySmall = shining - big > MANY_SMALL;
        float[] out = new float[shining * LampGrid.STRIDE];
        for (int at = 0; at < 4096; at++) {
            BlockPaint.Paint p = found[at];
            if (p == null) continue;
            boolean merge = p.size > .5f ? manyBig : manySmall;
            if (merge && at != first(at, p)) continue;
            int count = 1;
            float x = at & 15, y = at >> 4 & 15, z = at >> 8;
            if (merge) { // the 4x4x4 group: its open lamps become one
                int gx = at & 12, gy = at >> 4 & 12, gz = at >> 8 & 12;
                x = y = z = count = 0;
                for (int i = 0; i < 64; i++) {
                    int c = gz + (i >> 4) << 8 | gy + (i >> 2 & 3) << 4 | gx + (i & 3);
                    if (found[c] != p || walled(c)) continue;
                    x += c & 15;
                    y += c >> 4 & 15;
                    z += c >> 8;
                    count++;
                }
                if (count == 0) continue;
                x /= count;
                y /= count;
                z /= count;
            } else if (walled(at)) continue;
            float level = p.level / 15f, power = 7.5f * level * level * (float) Math.min(Math.sqrt(count), 3.2);
            out[n++] = x0 + x + .5f;
            out[n++] = y0 + y + (p.size < .5f ? .62f : .5f);
            out[n++] = z0 + z + .5f;
            out[n++] = count == 1 ? p.size : 1 + (float) Math.cbrt(count) * .5f;
            // Deep red and blue look darker to the eye at the same strength.
            float even = 1 / (float) Math.sqrt(.25f + .75f * (.30f * p.r + .59f * p.g + .11f * p.b));
            out[n++] = p.r * power * even;
            out[n++] = p.g * power * even;
            out[n++] = p.b * power * even;
            out[n++] = p.level + 2 + (count > 1 ? 2 : 0);
        }
        Arrays.fill(found, null);
        return n == 0 ? null : Arrays.copyOf(out, n);
    }

    private int first(int at, BlockPaint.Paint p) {
        int base = at & 0xCCC;
        for (int i = 0; i < 64; i++) {
            int c = base | i >> 4 << 8 | (i >> 2 & 3) << 4 | i & 3;
            if (found[c] == p) return c;
        }
        return at;
    }

    /** Solid blocks or lamps of the same section on all six sides; {@link #cells} is still being read by index. */
    private boolean walled(int at) {
        int x = at & 15, y = at >> 4 & 15, z = at >> 8;
        return x > 0 && x < 15 && y > 0 && y < 15 && z > 0 && z < 15
                && shut(at - 1) && shut(at + 1) && shut(at - 16) && shut(at + 16) && shut(at - 256) && shut(at + 256);
    }

    private boolean shut(int at) { return found[at] != null && found[at].size > .5f || cells.get(at * 4) != 0; }

    void delete() {
        if (world != null) world.removeEventListener(this);
        world = null;
        if (texture != 0) glDeleteTextures(texture);
        if (tints != 0) glDeleteTextures(tints);
        if (skips != 0) glDeleteTextures(skips);
        if (stuff != 0) glDeleteTextures(stuff);
        texture = tints = skips = stuff = 0;
        grid.delete();
        paint.clear();
        Arrays.fill(lamps, null);
    }

    private void dirty(int x, int y, int z) {
        int s = slot(x >> 4, y >> 4, z >> 4);
        if (sx[s] == x >> 4 && sy[s] == y >> 4 && sz[s] == z >> 4) status[s] = 0;
    }

    @Override public void notifyBlockUpdate(World w, BlockPos p, IBlockState a, IBlockState b, int flags) { dirty(p.getX(), p.getY(), p.getZ()); }
    @Override public void notifyLightSet(BlockPos p) { dirty(p.getX(), p.getY(), p.getZ()); }
    @Override public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int y = y1 >> 4; y <= y2 >> 4; y++) for (int z = z1 >> 4; z <= z2 >> 4; z++) for (int x = x1 >> 4; x <= x2 >> 4; x++)
            dirty(x << 4, y << 4, z << 4);
    }
    @Override public void playSoundToAllNearExcept(EntityPlayer p, SoundEvent s, SoundCategory c, double x, double y, double z, float v, float f) {}
    @Override public void playRecord(SoundEvent s, BlockPos p) {}
    @Override public void spawnParticle(int id, boolean r, double x, double y, double z, double a, double b, double c, int... d) {}
    @Override public void spawnParticle(int id, boolean r, boolean m, double x, double y, double z, double a, double b, double c, int... d) {}
    @Override public void onEntityAdded(Entity e) {}
    @Override public void onEntityRemoved(Entity e) {}
    @Override public void broadcastSound(int id, BlockPos p, int data) {}
    @Override public void playEvent(EntityPlayer p, int type, BlockPos pos, int data) {}
    @Override public void sendBlockBreakProgress(int id, BlockPos p, int progress) {}
}
