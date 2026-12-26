/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid;

import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.SoundCategory;
import net.minecraft.block.material.Material;
import net.minecraft.util.SoundEvent;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import javax.annotation.Nullable;
import java.util.*;

/**
 * A lake or a pit below a hose: {@link Drain} takes it away block by block from the top, {@link Fill} fills it from the
 * bottom. Both look at a part of it each tick. A lake above {@link #endlessFrom} blocks never ends.
 */
public abstract class FluidArea {
    public static int range = 128, endlessFrom = 10000;
    /** a full endless lake still gets source blocks */
    public static boolean fillsEndless, placesSources = true;
    /** fluids of lakes that may be endless */
    public static final Set<String> ENDLESS = new HashSet<>(Arrays.asList("water", "lava"));
    private static final int PER_TICK = 1024, RECHECK = 160;
    /** changes that no neighbour hears of until the work is done */
    private static final int QUIET = 2 | 16;

    protected record Spot(BlockPos at, int distance) {}

    protected final TileEntity tile;
    private final Runnable changed;
    protected BlockPos root;
    protected boolean endless, otherActed;
    protected int recheck = RECHECK;
    protected final Deque<Spot> frontier = new ArrayDeque<>();
    protected final Set<BlockPos> visited = new HashSet<>();
    private BlockPos low, high;
    /** the last search came to a chunk that is not there */
    private boolean lost;

    protected FluidArea(TileEntity t, Runnable changed) { tile = t; this.changed = changed; }

    public boolean isEndless() { return endless; }
    /** the other of the two has changed the lake */
    public void otherActed() { otherActed = true; }
    protected World world() { return tile.getWorld(); }
    protected void tell() { changed.run(); }
    private static boolean mayBeEndless(@Nullable Fluid f) { return f != null && endlessFrom >= 0 && ENDLESS.contains(f.getName()); }

    protected void touch(BlockPos p) {
        low = low == null ? p : new BlockPos(Math.min(low.getX(), p.getX()), Math.min(low.getY(), p.getY()), Math.min(low.getZ(), p.getZ()));
        high = high == null ? p : new BlockPos(Math.max(high.getX(), p.getX()), Math.max(high.getY(), p.getY()), Math.max(high.getZ(), p.getZ()));
    }

    public void reset() {
        if (low != null && world() != null) for (BlockPos.MutableBlockPos p : BlockPos.getAllInBoxMutable(low.add(-1, -1, -1), high.add(1, 1, 1))) {
            if (!world().isBlockLoaded(p)) continue;
            IBlockState s = world().getBlockState(p);
            // now it may flow
            if (WorldFluids.of(s) != null) { BlockPos o = p.toImmutable(); s.neighborChanged(world(), o, s.getBlock(), o); }
        }
        low = high = null;
        recheck = RECHECK;
        frontier.clear();
        visited.clear();
        endless = false;
    }

    /** highest, then farthest first */
    protected int compare(Spot a, Spot b) {
        if (a.at.getY() != b.at.getY()) return Integer.compare(b.at.getY(), a.at.getY());
        if (a.distance != b.distance) return Integer.compare(b.distance, a.distance);
        return root == null ? 0 : Double.compare(b.at.distanceSq(root), a.at.distanceSq(root));
    }

    protected interface Found { void add(BlockPos p, int distance); }

    protected Fluid search(@Nullable Fluid fluid, Deque<Spot> todo, Set<BlockPos> seen, Found found, boolean down) {
        World w = world();
        lost = false;
        for (int i = 0; i < PER_TICK && !todo.isEmpty() && (seen.size() <= endlessFrom || !mayBeEndless(fluid)); i++) {
            Spot c = todo.poll();
            if (!seen.add(c.at)) continue;
            if (!w.isBlockLoaded(c.at)) { lost = true; return fluid; }
            Fluid f = WorldFluids.of(w.getBlockState(c.at));
            if (f == null) continue;
            if (fluid == null) fluid = f;
            if (f != fluid) continue;
            found.add(c.at, c.distance);
            for (EnumFacing d : EnumFacing.VALUES) {
                if (!down && d == EnumFacing.DOWN) continue;
                BlockPos n = c.at.offset(d);
                if (!w.isBlockLoaded(n)) { lost = true; return fluid; }
                if (seen.contains(n) || n.distanceSq(root) > (double) range * range) continue;
                IBlockState s = w.getBlockState(n);
                if (WorldFluids.of(s) == null) continue;
                // not up a waterfall, except the one the hose hangs in
                if (d == EnumFacing.UP && !WorldFluids.isSource(w, n, s) && (n.getX() != root.getX() || n.getZ() != root.getZ())) continue;
                todo.add(new Spot(n, c.distance + 1));
            }
        }
        return fluid;
    }

    protected void sound(BlockPos p, @Nullable Fluid f, boolean fill) {
        if (f == null) return;
        SoundEvent e = fill ? f.getFillSound(world(), p) : f.getEmptySound(world(), p);
        world().playSound(null, p, e, SoundCategory.BLOCKS, .3f, 1);
    }

    public NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        t.setBoolean("Infinite", endless);
        if (root != null) t.setLong("LastPos", root.toLong());
        if (low != null) { t.setLong("AffectedAreaFrom", low.toLong()); t.setLong("AffectedAreaTo", high.toLong()); }
        return t;
    }

    public void read(NBTTagCompound t) {
        endless = t.getBoolean("Infinite");
        if (t.hasKey("LastPos")) root = BlockPos.fromLong(t.getLong("LastPos"));
        if (t.hasKey("AffectedAreaFrom")) { low = BlockPos.fromLong(t.getLong("AffectedAreaFrom")); high = BlockPos.fromLong(t.getLong("AffectedAreaTo")); }
    }

    // ---- away with it ----

    public static final class Drain extends FluidArea {
        private Fluid fluid;
        private boolean valid;
        private Set<BlockPos> lake = new HashSet<>(), newLake = new HashSet<>();
        private final PriorityQueue<Spot> queue = new PriorityQueue<>(this::compare);
        private final Deque<Spot> checking = new ArrayDeque<>();
        private final Set<BlockPos> checked = new HashSet<>();

        public Drain(TileEntity t, Runnable changed) { super(t, changed); }

        /** the next bucket; null while it is still looking or if there is none */
        @Nullable public FluidStack offers(BlockPos at) { return fluid == null || !frontier.isEmpty() || !pull(at, false) ? null : new FluidStack(fluid, 1000); }

        /** @return whether a bucket came out */
        public boolean pull(BlockPos at, boolean really) {
            if (!frontier.isEmpty()) return false;
            if (!at.equals(root)) { begin(at); return false; }
            if (otherActed) { otherActed = false; again(at); return false; }
            if (!queue.isEmpty() && !valid) { begin(at); return false; }
            World w = world();
            if (checking.isEmpty() && !queue.isEmpty() && really && recheck == 0) {
                checked.clear();
                newLake.clear();
                checking.add(new Spot(at, 0));
                recheck = RECHECK;
            }
            if (endless) { if (really) sound(at, fluid, true); return true; }
            while (!queue.isEmpty()) {
                BlockPos p = queue.peek().at();
                IBlockState s = w.getBlockState(p);
                Fluid f = WorldFluids.of(s);
                boolean source = f != null && WorldFluids.isSource(w, p, s);
                if (f != null && !source) { touch(p); w.setBlockState(p, Blocks.AIR.getDefaultState(), QUIET); }
                if (fluid == null) fluid = f;
                if (!source || f != fluid) { queue.poll(); if (queue.isEmpty()) finish(); continue; }
                if (!really) return true;
                sound(p, f, true);
                w.setBlockState(p, Blocks.AIR.getDefaultState(), QUIET);
                IBlockState above = w.getBlockState(p.up());
                if (above.getBlock() == Blocks.WATERLILY) w.destroyBlock(p.up(), true);
                touch(p);
                queue.poll();
                if (queue.isEmpty()) finish();
                else if (!lake.contains(p)) reset();
                return true;
            }
            if (root != null && valid) begin(at);
            return false;
        }

        private void finish() { valid = isValid(root); reset(); }

        private void again(BlockPos at) {
            clear();
            visited.clear();
            endless = false;
            recheck = RECHECK;
            frontier.add(new Spot(at, 0));
            tell();
        }

        private void begin(BlockPos at) {
            valid = isValid(at);
            reset();
            root = at;
            touch(at);
            if (valid) frontier.add(new Spot(at, 0));
        }

        private boolean isValid(@Nullable BlockPos at) {
            if (at == null || at.equals(tile.getPos())) return false;
            World w = world();
            for (BlockPos p = at; p.getY() < 256; p = p.up()) {
                IBlockState s = w.getBlockState(p);
                if (WorldFluids.of(s) == null) return false;
                if (WorldFluids.isSource(w, p, s)) return true;
                for (EnumFacing d : EnumFacing.VALUES) { BlockPos n = p.offset(d); if (WorldFluids.isSource(w, n, w.getBlockState(n))) return true; }
            }
            return false;
        }

        public void tick() {
            if (root != null) valid = isValid(root);
            if (!frontier.isEmpty()) {
                fluid = search(fluid, frontier, visited, (p, d) -> { queue.add(new Spot(p, d)); lake.add(p); }, false);
                if (super.lost) { frontier.clear(); visited.clear(); tell(); }
                if (visited.size() >= endlessFrom && mayBeEndless(fluid) && !queue.isEmpty()) {
                    endless = true;
                    Spot first = queue.peek();
                    frontier.clear();
                    visited.clear();
                    queue.clear();
                    queue.add(new Spot(first.at(), 0));
                    tell();
                } else if (frontier.isEmpty()) { visited.clear(); tell(); }
                return;
            }
            if (checking.isEmpty()) { if (recheck > 0) recheck--; return; }
            search(fluid, checking, checked, (p, d) -> newLake.add(p), false);
            if (super.lost) { checking.clear(); checked.clear(); recheck = RECHECK * 2; return; }
            if (checked.size() >= endlessFrom && mayBeEndless(fluid)) {
                if (!endless) reset();
                checking.clear();
                recheck = RECHECK * 2;
            } else if (checking.isEmpty()) {
                if (endless) { reset(); return; }
                lake = newLake;
                newLake = new HashSet<>();
                checked.clear();
            }
        }

        private void clear() { queue.clear(); lake.clear(); newLake.clear(); checking.clear(); checked.clear(); }

        @Override
        public void reset() {
            super.reset();
            fluid = null;
            root = null;
            clear();
            tell();
        }

        @Override public void read(NBTTagCompound t) { super.read(t); if (root != null && frontier.isEmpty() && queue.isEmpty()) frontier.add(new Spot(root, 0)); }
    }

    // ---- in with it ----

    public static final class Fill extends FluidArea {
        private final PriorityQueue<Spot> queue = new PriorityQueue<>((a, b) -> compare(b, a));
        private final Deque<Spot> checking = new ArrayDeque<>();
        private final Set<BlockPos> checked = new HashSet<>();

        public Fill(TileEntity t, Runnable changed) { super(t, changed); recheck = 1; }

        public void tick() {
            if (recheck > 0) recheck--;
            if (checking.isEmpty() || root == null) return;
            Fluid f = WorldFluids.of(world().getBlockState(root));
            if (f == null) return;
            search(f, checking, checked, (p, d) -> {}, true);
            if (super.lost) { checking.clear(); checked.clear(); recheck = RECHECK * 2; return; }
            if (checked.size() >= endlessFrom && endlessFrom >= 0 && !fillsEndless) {
                if (!endless) { BlockPos r = root; reset(); root = r; endless = true; tell(); }
                checking.clear();
                recheck = RECHECK * 2;
            } else if (checking.isEmpty()) { if (endless) reset(); checked.clear(); }
        }

        /** a bucket goes to the lowest free place. @return whether there is one */
        public boolean put(Fluid f, BlockPos at, boolean really) {
            if (!at.equals(root)) {
                reset();
                root = at;
                queue.add(new Spot(at, 0));
                touch(at);
                return false;
            }
            if (otherActed) { otherActed = false; again(at); return false; }
            if (recheck == 0) {
                checking.clear();
                checked.clear();
                checking.add(new Spot(at, 0));
                again(at);
            }
            World w = world();
            boolean steam = w.provider.doesWaterVaporize() && f.doesVaporize(new FluidStack(f, 1000));
            if (!fillsEndless && endless || steam || !placesSources) {
                if (!steam && placesSources && WorldFluids.of(w.getBlockState(at)) != f) return false;
                if (!really) return true;
                sound(at, f, false);
                if (steam) w.playSound(null, at, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, .5f, 2.6f + (w.rand.nextFloat() - w.rand.nextFloat()) * .8f);
                return true;
            }
            for (int i = 0; !queue.isEmpty() && i < PER_TICK; i++) {
                Spot c = queue.peek();
                BlockPos p = c.at();
                if (visited.contains(p)) { queue.poll(); continue; }
                if (visited.size() >= endlessFrom && endlessFrom >= 0) {
                    endless = true;
                    if (!fillsEndless) { visited.clear(); queue.clear(); return false; }
                }
                int k = kind(w, p, f);
                if (k == FREE && !really) return true;
                visited.add(p);
                queue.poll();
                if (k == WALL) continue;
                if (k == FREE) {
                    sound(p, f, false);
                    IBlockState s = w.getBlockState(p);
                    if (WorldFluids.of(s) == null && s.getMaterial() != Material.AIR) s.getBlock().dropBlockAsItem(w, p, s, 0);
                    w.setBlockState(p, WorldFluids.block(f, false), QUIET);
                    touch(p);
                }
                for (EnumFacing d : EnumFacing.VALUES) {
                    BlockPos n = p.offset(d);
                    if (d == EnumFacing.UP || visited.contains(n) || n.distanceSq(root) > (double) range * range || !w.isBlockLoaded(n)) continue;
                    if (kind(w, n, f) != WALL) queue.add(new Spot(n, c.distance() + 1));
                }
                if (k == FREE) return true;
            }
            return false;
        }

        private void again(BlockPos at) {
            visited.clear();
            queue.clear();
            queue.add(new Spot(at, 0));
            endless = false;
            recheck = RECHECK;
            tell();
        }

        private static final int FREE = 0, FULL = 1, WALL = 2;

        private static int kind(World w, BlockPos p, Fluid f) {
            IBlockState s = w.getBlockState(p);
            Fluid there = WorldFluids.of(s);
            if (there != null) return !WorldFluids.isSource(w, p, s) ? FREE : there == f ? FULL : WALL;
            Block b = s.getBlock();
            Material m = s.getMaterial();
            if (b instanceof BlockDoor || m == Material.PORTAL || m == Material.STRUCTURE_VOID || b == Blocks.LADDER || b == Blocks.REEDS || b == Blocks.STANDING_SIGN || b == Blocks.WALL_SIGN) return WALL;
            return m.blocksMovement() || p.getY() < 0 ? WALL : FREE;
        }

        @Override public void reset() { super.reset(); queue.clear(); checking.clear(); checked.clear(); }
    }
}
