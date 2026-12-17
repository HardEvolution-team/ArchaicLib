package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.feature.WorldGenAbstractTree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 1.20 {@code minecraft:tree} configured feature (the shape MCreator exports for custom trees and sapling growers) as a 1.12 generator.
 * Trunk placers: straight, cherry. Foliage placers: blob, cherry. Decorator: attached_to_leaves.
 * <pre>
 * WorldGenerator t = ModernTrees.tree(() -&gt; LOG, () -&gt; LEAVES).straight(7, 1, 0).blob(2, 0, 3)
 *         .attachedToLeaves(() -&gt; LEAVES, 0.14f, 1, 2).build();
 * </pre>
 * Block suppliers are read at generation time, so trees can be built before blocks are registered.
 */
public final class ModernTrees {
    private ModernTrees() {}

    public static Builder tree(Supplier<IBlockState> log, Supplier<IBlockState> leaves) { return new Builder(r -> log.get(), leaves); }
    /** weighted trunk provider: pick the state per log block */
    public static Builder tree(Function<Random, IBlockState> log, Supplier<IBlockState> leaves) { return new Builder(log, leaves); }

    /** foliage attachment: position + radius offset (1.20 FoliageAttachment) */
    private static final class Attach {
        final BlockPos pos; final int radiusOffset;
        Attach(BlockPos p, int o) { pos = p; radiusOffset = o; }
    }

    public static final class Builder {
        final Function<Random, IBlockState> log;
        final Supplier<IBlockState> leaves;
        // trunk
        boolean cherry;
        int base = 5, randA = 2, randB = 0;
        int branchMin = 1, branchMax = 1, branchLenMin = 2, branchLenMax = 2, startOffMin = -4, startOffMax = -3, endOffMin = -1, endOffMax = 0;
        // foliage
        boolean cherryLeaves;
        int radius = 2, offset = 0, fHeight = 3;
        float cornerHole, hanging, hangingExt, wideHole;
        // decorator
        Supplier<IBlockState> attached; float attachedP; int exclXZ, exclY, required = 2;
        boolean requireGrass = true;

        Builder(Function<Random, IBlockState> log, Supplier<IBlockState> leaves) { this.log = log; this.leaves = leaves; }

        public Builder straight(int base, int a, int b) { cherry = false; this.base = base; randA = a; randB = b; return this; }
        public Builder cherry(int base, int a, int b, int branchMin, int branchMax, int lenMin, int lenMax, int startMin, int startMax, int endMin, int endMax) {
            cherry = true; this.base = base; randA = a; randB = b;
            this.branchMin = branchMin; this.branchMax = branchMax; branchLenMin = lenMin; branchLenMax = lenMax;
            startOffMin = startMin; startOffMax = startMax; endOffMin = endMin; endOffMax = endMax; return this;
        }
        public Builder blob(int radius, int offset, int height) { cherryLeaves = false; this.radius = radius; this.offset = offset; fHeight = height; return this; }
        public Builder cherryLeaves(int radius, int offset, int height, float cornerHole, float hanging, float hangingExt, float wideHole) {
            cherryLeaves = true; this.radius = radius; this.offset = offset; fHeight = height;
            this.cornerHole = cornerHole; this.hanging = hanging; this.hangingExt = hangingExt; this.wideHole = wideHole; return this;
        }
        public Builder attachedToLeaves(Supplier<IBlockState> s, float probability, int exclusionXZ, int requiredEmpty) {
            attached = s; attachedP = probability; exclXZ = exclusionXZ; required = requiredEmpty; return this;
        }
        /** allow growing on any solid block (default: dirt/grass like 1.20 sapling soil) */
        public Builder anySoil() { requireGrass = false; return this; }
        public WorldGenAbstractTree build() { return new Gen(this); }
    }

    private static int uni(Random r, int min, int max) { return max <= min ? min : min + r.nextInt(max - min + 1); }

    private static final class Gen extends WorldGenAbstractTree {
        final Builder b;
        Gen(Builder b) { super(true); this.b = b; }

        @Override
        public boolean generate(World w, Random r, BlockPos pos) {
            int h = b.base + r.nextInt(b.randA + 1) + r.nextInt(b.randB + 1);
            if (pos.getY() < 1 || pos.getY() + h + b.fHeight + 1 > w.getHeight()) return false;
            Block soil = w.getBlockState(pos.down()).getBlock();
            if (b.requireGrass ? !(soil == Blocks.GRASS || soil == Blocks.DIRT || soil == Blocks.FARMLAND || soil.getRegistryName().getPath().contains("grass") || soil.getRegistryName().getPath().contains("dirt"))
                    : !w.getBlockState(pos.down()).isSideSolid(w, pos.down(), EnumFacing.UP)) return false;
            for (int y = 0; y <= h; y++) if (!free(w, pos.up(y))) return false; // two_layers_feature_size(limit 1, lower 0): trunk column only
            List<BlockPos> leaves = new ArrayList<>();
            List<Attach> at = b.cherry ? cherryTrunk(w, r, pos, h) : straightTrunk(w, pos, h);
            for (Attach a : at) {
                if (b.cherryLeaves) cherryFoliage(w, r, a, leaves); else blobFoliage(w, r, a, leaves);
            }
            if (b.attached != null) attachedToLeaves(w, r, leaves);
            return true;
        }

        boolean free(World w, BlockPos p) {
            IBlockState s = w.getBlockState(p);
            return s.getBlock().isReplaceable(w, p) || s.getMaterial() == Material.LEAVES || s.getMaterial() == Material.PLANTS || s.getBlock() instanceof net.minecraft.block.BlockSapling
                    || s.getBlock().getRegistryName().getPath().endsWith("sapling");
        }

        void logAt(World w, Random r, BlockPos p, EnumFacing.Axis axis) {
            if (!free(w, p)) return;
            IBlockState s = withAxis(b.log.apply(r), axis);
            setBlockAndNotifyAdequately(w, p, s);
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        static IBlockState withAxis(IBlockState s, EnumFacing.Axis axis) {
            for (IProperty p : s.getPropertyKeys()) {
                if (!p.getName().equals("axis")) continue;
                for (Object v : p.getAllowedValues())
                    if (p.getName((Comparable) v).equalsIgnoreCase(axis.getName())) return s.withProperty(p, (Comparable) v);
            }
            return s;
        }

        List<Attach> straightTrunk(World w, BlockPos pos, int h) {
            for (int y = 0; y < h; y++) logAt(w, w.rand, pos.up(y), EnumFacing.Axis.Y);
            return Collections.singletonList(new Attach(pos.up(h), 0));
        }

        /** 1.20 CherryTrunkPlacer */
        List<Attach> cherryTrunk(World w, Random r, BlockPos pos, int h) {
            int count = uni(r, b.branchMin, b.branchMax);
            boolean three = count >= 3, two = count >= 2;
            int start1 = Math.max(0, h - 1 + uni(r, b.startOffMin, b.startOffMax));
            int start2 = Math.max(0, h - 1 + uni(r, b.startOffMin, b.startOffMax));
            if (start2 >= start1) start2++;
            int trunk = three ? h : two ? Math.max(start1, start2) + 1 : start1 + 1;
            for (int y = 0; y < trunk; y++) logAt(w, r, pos.up(y), EnumFacing.Axis.Y);
            List<Attach> out = new ArrayList<>();
            if (three) out.add(new Attach(pos.up(trunk), 0));
            EnumFacing dir = EnumFacing.Plane.HORIZONTAL.random(r);
            out.add(branch(w, r, pos, h, dir, start1, start1 < trunk - 1));
            if (two) out.add(branch(w, r, pos, h, dir.getOpposite(), start2, start2 < trunk - 1));
            return out;
        }

        Attach branch(World w, Random r, BlockPos pos, int h, EnumFacing dir, int startY, boolean fromSide) {
            int y = startY;
            int end = h + uni(r, b.endOffMin, b.endOffMax);
            int len = uni(r, b.branchLenMin, b.branchLenMax);
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(pos.getX(), pos.getY() + y, pos.getZ());
            // horizontal run (its first step diagonal up when the branch leaves a taller trunk)
            for (int i = 0; i < len; i++) {
                m.move(dir);
                if (i == 0 && !fromSide) { m.move(EnumFacing.UP); }
                logAt(w, r, m.toImmutable(), dir.getAxis());
            }
            int top = pos.getY() + end;
            while (m.getY() < top - 1) { m.move(EnumFacing.UP); logAt(w, r, m.toImmutable(), EnumFacing.Axis.Y); }
            return new Attach(m.toImmutable().up(), 0);
        }

        void leaf(World w, BlockPos p, List<BlockPos> out) {
            IBlockState s = w.getBlockState(p);
            if (!(s.getBlock().isAir(s, w, p) || s.getBlock().isReplaceable(w, p))) return;
            setBlockAndNotifyAdequately(w, p, b.leaves.get());
            out.add(p);
        }

        /** 1.20 BlobFoliagePlacer */
        void blobFoliage(World w, Random r, Attach a, List<BlockPos> out) {
            BlockPos c = a.pos;
            for (int i = b.offset; i >= b.offset - b.fHeight; i--) {
                int range = Math.max(b.radius + a.radiusOffset - 1 - i / 2, 0);
                for (int dx = -range; dx <= range; dx++)
                    for (int dz = -range; dz <= range; dz++) {
                        if (Math.abs(dx) == range && Math.abs(dz) == range && range != 0 && (r.nextInt(2) == 0 || i == 0)) continue;
                        leaf(w, c.add(dx, i, dz), out);
                    }
            }
        }

        /** 1.20 CherryFoliagePlacer */
        void cherryFoliage(World w, Random r, Attach a, List<BlockPos> out) {
            BlockPos c = a.pos.up(b.offset);
            int i = b.radius + a.radiusOffset - 1;
            cherryRow(w, r, c, i - 2, b.fHeight - 3, false, out);
            cherryRow(w, r, c, i - 1, b.fHeight - 4, false, out);
            for (int j = b.fHeight - 5; j >= 0; j--) cherryRow(w, r, c, i, j, false, out);
            cherryRow(w, r, c, i, -1, true, out);
            cherryRow(w, r, c, i - 1, -2, true, out);
        }

        void cherryRow(World w, Random r, BlockPos c, int range, int y, boolean hang, List<BlockPos> out) {
            if (range < 0) return;
            for (int dx = -range; dx <= range; dx++)
                for (int dz = -range; dz <= range; dz++) {
                    int ax = Math.abs(dx), az = Math.abs(dz);
                    if (y == -1 && (ax == range || az == range) && r.nextFloat() < b.wideHole) continue;
                    boolean corner = ax == range && az == range;
                    if (corner && range > 0 && r.nextFloat() < b.cornerHole) continue;
                    if (y != -1 && corner && range > 1) continue; // 1.20 skips exact corners outside the wide bottom row
                    BlockPos p = c.add(dx, y, dz);
                    leaf(w, p, out);
                    if (hang && (ax == range || az == range) && r.nextFloat() < b.hanging) {
                        BlockPos d = p.down();
                        leaf(w, d, out);
                        if (r.nextFloat() < b.hangingExt) leaf(w, d.down(), out);
                    }
                }
        }

        /** 1.20 AttachedToLeavesDecorator, direction down */
        void attachedToLeaves(World w, Random r, List<BlockPos> leaves) {
            List<BlockPos> shuffled = new ArrayList<>(leaves);
            Collections.shuffle(shuffled, r);
            List<BlockPos> placed = new ArrayList<>();
            outer:
            for (BlockPos l : shuffled) {
                BlockPos p = l.down();
                if (r.nextFloat() >= b.attachedP) continue;
                for (BlockPos q : placed)
                    if (Math.abs(q.getX() - p.getX()) <= b.exclXZ && Math.abs(q.getZ() - p.getZ()) <= b.exclXZ && Math.abs(q.getY() - p.getY()) <= b.exclY) continue outer;
                for (int k = 0; k < b.required; k++) if (!w.isAirBlock(p.down(k))) continue outer;
                setBlockAndNotifyAdequately(w, p, b.attached.get());
                placed.add(p);
            }
        }
    }
}
