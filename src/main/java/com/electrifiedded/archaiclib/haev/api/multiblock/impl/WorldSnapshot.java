package com.electrifiedded.archaiclib.haev.api.multiblock.impl;

import com.electrifiedded.archaiclib.haev.api.multiblock.IPredicate;
import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.oredict.OreDictionary;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * An immutable, world-detached copy of the blocks a validation job needs. This is the
 * <b>only</b> class that reads the {@link World}, and it does so entirely on the main
 * thread (requirement §3: the world/TEs are not thread-safe). Once captured, a snapshot is
 * safe to hand to a worker thread — it holds block states, precomputed capability presence,
 * and OreDictionary ids as plain arrays, never live references.
 *
 * <p>Capture is O(n) over the structure's bounding box. Only the capabilities and ores that
 * the patterns' predicates actually inspect are probed, so a purely structural pattern pays
 * nothing for the capability/ore machinery.
 */
public final class WorldSnapshot {

    private static final EnumFacing[] SIDES_AND_NULL;
    static {
        EnumFacing[] f = EnumFacing.values();
        SIDES_AND_NULL = new EnumFacing[f.length + 1];
        System.arraycopy(f, 0, SIDES_AND_NULL, 0, f.length);
        SIDES_AND_NULL[f.length] = null; // also probe the "any side" capability
    }

    // Dense box in world coordinates.
    private final int minX, minY, minZ;
    private final int dx, dy, dz; // extents (+1)
    private final IBlockState[] states;
    private final long[] capMask;      // bit i set => probedCaps[i] present at cell
    private final int[][] oreIds;      // block's ore ids per cell, or null when not probing ores
    private final Capability<?>[] probedCaps;

    // Sparse mode (captureSparse): open-addressing table packed world pos -> cell slot. Null in dense mode.
    private final long[] sparseKeys;
    private final int[] sparseSlots;

    private WorldSnapshot(int minX, int minY, int minZ, int dx, int dy, int dz,
                          IBlockState[] states, long[] capMask, int[][] oreIds,
                          Capability<?>[] probedCaps) {
        this(minX, minY, minZ, dx, dy, dz, states, capMask, oreIds, probedCaps, null, null);
    }

    private WorldSnapshot(int minX, int minY, int minZ, int dx, int dy, int dz,
                          IBlockState[] states, long[] capMask, int[][] oreIds,
                          Capability<?>[] probedCaps, long[] sparseKeys, int[] sparseSlots) {
        this.minX = minX; this.minY = minY; this.minZ = minZ;
        this.dx = dx; this.dy = dy; this.dz = dz;
        this.states = states;
        this.capMask = capMask;
        this.oreIds = oreIds;
        this.probedCaps = probedCaps;
        this.sparseKeys = sparseKeys;
        this.sparseSlots = sparseSlots;
    }

    /**
     * Capture ONLY the pattern cells (not their bounding box), for giant structures whose box is mostly
     * irrelevant space (a ring 160 blocks across has ~10^6 box cells but a few 10^4 pattern cells).
     * Never loads or generates a chunk: returns {@code null} when any cell lies in an unloaded chunk, so
     * the caller can skip the check instead of dragging a hundred chunks into memory. Server thread only.
     */
    @javax.annotation.Nullable
    public static WorldSnapshot captureSparse(World world, BlockPos controllerPos, EnumFacing[] facings,
                                              List<Pattern> patterns) {
        Set<Capability<?>> caps = new LinkedHashSet<>();
        boolean probeOres = false;
        int upper = 0;
        for (Pattern p : patterns) {
            for (int s = 0; s < p.symbolCount(); s++) {
                IPredicate pred = p.predicateAt(s);
                caps.addAll(pred.probedCapabilities());
                if (pred.probedOres().length > 0) probeOres = true;
            }
            upper += p.cellCount();
        }
        upper *= facings.length;
        Capability<?>[] probedCaps = caps.toArray(new Capability<?>[0]);

        int tableSize = Integer.highestOneBit(Math.max(16, upper * 2 - 1)) << 1;
        long[] keys = new long[tableSize];
        int[] slots = new int[tableSize];
        java.util.Arrays.fill(slots, -1);
        IBlockState[] states = new IBlockState[upper];
        long[] capMask = probedCaps.length > 0 ? new long[upper] : null;
        int[][] oreIds = probeOres ? new int[upper][] : null;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int[] rot = new int[2];
        int count = 0;
        long lastChunk = Long.MIN_VALUE;
        for (EnumFacing facing : facings) {
            for (Pattern p : patterns) {
                for (int i = 0; i < p.cellCount(); i++) {
                    Pattern.rotate(p.relX(i), p.relZ(i), facing, rot);
                    int wx = controllerPos.getX() + rot[0];
                    int wy = controllerPos.getY() + p.relY(i);
                    int wz = controllerPos.getZ() + rot[1];
                    long key = pack(wx, wy, wz);
                    int h = mix(key) & (tableSize - 1);
                    boolean seen = false;
                    while (slots[h] >= 0) {
                        if (keys[h] == key) { seen = true; break; }
                        h = (h + 1) & (tableSize - 1);
                    }
                    if (seen) continue;

                    long chunk = ((long) (wx >> 4) << 32) | ((wz >> 4) & 0xffffffffL);
                    cursor.setPos(wx, wy, wz);
                    if (chunk != lastChunk) {
                        if (!world.isBlockLoaded(cursor, false)) return null;
                        lastChunk = chunk;
                    }
                    IBlockState st = world.getBlockState(cursor);
                    states[count] = st;
                    if (capMask != null && st.getBlock().hasTileEntity(st)) {
                        TileEntity te = world.getTileEntity(cursor);
                        if (te != null) {
                            long mask = 0L;
                            for (int c = 0; c < probedCaps.length; c++) {
                                if (hasCapAnySide(te, probedCaps[c])) mask |= (1L << c);
                            }
                            capMask[count] = mask;
                        }
                    }
                    if (oreIds != null) oreIds[count] = oresOf(st);
                    keys[h] = key;
                    slots[h] = count++;
                }
            }
        }
        return new WorldSnapshot(0, 0, 0, 0, 0, 0, states, capMask, oreIds, probedCaps, keys, slots);
    }

    /** 26/12/26-bit pack (BlockPos.toLong layout without allocating a BlockPos). */
    private static long pack(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) y & 0xFFFL) << 26 | ((long) z & 0x3FFFFFFL);
    }

    private static int mix(long key) {
        key ^= key >>> 33;
        key *= 0xff51afd7ed558ccdL;
        key ^= key >>> 33;
        return (int) key;
    }

    /**
     * Capture the union bounding box of every alternative pattern (rotated onto {@code
     * facing}) around {@code controllerPos}. Must be called on the server thread.
     */
    public static WorldSnapshot capture(World world, BlockPos controllerPos, EnumFacing facing,
                                        List<Pattern> patterns) {
        return capture(world, controllerPos, new EnumFacing[]{ facing }, patterns);
    }

    /**
     * Capture the union bounding box of every alternative pattern across every candidate {@code
     * facing} around {@code controllerPos} (so one snapshot can be matched against several
     * orientations). Must be called on the server thread.
     */
    public static WorldSnapshot capture(World world, BlockPos controllerPos, EnumFacing[] facings,
                                        List<Pattern> patterns) {
        // 1. Gather what the predicates want probed, once.
        Set<Capability<?>> caps = new LinkedHashSet<>();
        boolean probeOres = false;
        for (Pattern p : patterns) {
            for (int s = 0; s < p.symbolCount(); s++) {
                IPredicate pred = p.predicateAt(s);
                caps.addAll(pred.probedCapabilities());
                if (pred.probedOres().length > 0) probeOres = true;
            }
        }
        Capability<?>[] probedCaps = caps.toArray(new Capability<?>[0]);

        // 2. Compute the world bounding box across all rotated cells, for every facing.
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int[] rot = new int[2];
        for (EnumFacing facing : facings) {
            for (Pattern p : patterns) {
                for (int i = 0; i < p.cellCount(); i++) {
                    Pattern.rotate(p.relX(i), p.relZ(i), facing, rot);
                    int wx = controllerPos.getX() + rot[0];
                    int wy = controllerPos.getY() + p.relY(i);
                    int wz = controllerPos.getZ() + rot[1];
                    if (wx < minX) minX = wx; if (wx > maxX) maxX = wx;
                    if (wy < minY) minY = wy; if (wy > maxY) maxY = wy;
                    if (wz < minZ) minZ = wz; if (wz > maxZ) maxZ = wz;
                }
            }
        }
        int dx = maxX - minX + 1, dy = maxY - minY + 1, dz = maxZ - minZ + 1;
        int count = dx * dy * dz;

        IBlockState[] states = new IBlockState[count];
        long[] capMask = probedCaps.length > 0 ? new long[count] : null;
        int[][] oreIds = probeOres ? new int[count][] : null;

        // 3. Read the box. Reuse one mutable BlockPos to avoid churn.
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int idx = 0;
        for (int z = 0; z < dz; z++) {
            for (int y = 0; y < dy; y++) {
                for (int x = 0; x < dx; x++) {
                    cursor.setPos(minX + x, minY + y, minZ + z);
                    IBlockState st = world.getBlockState(cursor);
                    states[idx] = st;

                    if (capMask != null || oreIds != null) {
                        if (capMask != null) {
                            TileEntity te = world.getTileEntity(cursor);
                            if (te != null) {
                                long mask = 0L;
                                for (int c = 0; c < probedCaps.length; c++) {
                                    if (hasCapAnySide(te, probedCaps[c])) mask |= (1L << c);
                                }
                                capMask[idx] = mask;
                            }
                        }
                        if (oreIds != null) {
                            oreIds[idx] = oresOf(st);
                        }
                    }
                    idx++;
                }
            }
        }
        return new WorldSnapshot(minX, minY, minZ, dx, dy, dz, states, capMask, oreIds, probedCaps);
    }

    private static boolean hasCapAnySide(TileEntity te, Capability<?> cap) {
        for (EnumFacing side : SIDES_AND_NULL) {
            if (te.hasCapability(cap, side)) return true;
        }
        return false;
    }

    private static int[] oresOf(IBlockState state) {
        net.minecraft.item.Item item = net.minecraft.item.Item.getItemFromBlock(state.getBlock());
        if (item == net.minecraft.init.Items.AIR) return IPredicate.EMPTY_INTS;
        return OreDictionary.getOreIDs(new net.minecraft.item.ItemStack(item, 1, OreDictionary.WILDCARD_VALUE));
    }

    // --- index-based access (no allocation in the validator loop) ---

    public Capability<?>[] probedCaps() {
        return probedCaps;
    }

    /** Flat index of a world position, or -1 if outside the captured box. */
    public int index(int wx, int wy, int wz) {
        if (sparseKeys != null) {
            long key = pack(wx, wy, wz);
            int mask = sparseKeys.length - 1;
            for (int h = mix(key) & mask; sparseSlots[h] >= 0; h = (h + 1) & mask) {
                if (sparseKeys[h] == key) return sparseSlots[h];
            }
            return -1;
        }
        int x = wx - minX, y = wy - minY, z = wz - minZ;
        if (x < 0 || y < 0 || z < 0 || x >= dx || y >= dy || z >= dz) return -1;
        return (z * dy + y) * dx + x;
    }

    public IBlockState stateAt(int index) {
        return states[index];
    }

    public long capMaskAt(int index) {
        return capMask == null ? 0L : capMask[index];
    }

    public int[] oresAt(int index) {
        return oreIds == null ? IPredicate.EMPTY_INTS : (oreIds[index] == null ? IPredicate.EMPTY_INTS : oreIds[index]);
    }

    /**
     * A capability probe bound to one cell. Allocates a small closure per call, so it is for
     * cold paths (the "test" preview) — the hot validator uses its own reused probe instead.
     */
    public com.electrifiedded.archaiclib.haev.api.multiblock.BlockWorldState.CapabilityProbe probeAt(int index) {
        long mask = capMaskAt(index);
        return cap -> {
            if (mask == 0L) return false;
            for (int i = 0; i < probedCaps.length; i++) {
                if (probedCaps[i] == cap && (mask & (1L << i)) != 0L) return true;
            }
            return false;
        };
    }
}
