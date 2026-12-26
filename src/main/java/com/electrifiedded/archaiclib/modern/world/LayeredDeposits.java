/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.NoiseGeneratorSimplex;
import net.minecraftforge.fml.common.registry.GameRegistry;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Large round deposits made of tilted layers of different stones. */
public final class LayeredDeposits {
    /** @param states one of them for each block; empty = the stone that is there stays */
    public record Layer(int weight, int min, int max, IBlockState... states) {}

    private final Block replaces;
    private final int dimension, rarity, minY, maxY;
    private final BooleanSupplier enabled;
    private final List<Layer[]> patterns = new ArrayList<>();

    /** one in {@code rarity} chunks */
    public LayeredDeposits(Block replaces, int dimension, int rarity, int minY, int maxY, BooleanSupplier enabled) {
        this.replaces = replaces; this.dimension = dimension; this.rarity = rarity; this.minY = minY; this.maxY = maxY; this.enabled = enabled;
    }
    public LayeredDeposits pattern(Layer... l) { patterns.add(l); return this; }

    public void register() {
        GameRegistry.registerWorldGenerator((r, cx, cz, w, gen, prov) -> {
            if (w.isRemote || w.provider.getDimension() != dimension || patterns.isEmpty() || !enabled.getAsBoolean() || r.nextInt(rarity) != 0) return;
            // the middle of the four chunks that may be written to
            place(w, r, new BlockPos(cx * 16 + 16, minY + r.nextInt(maxY - minY + 1), cz * 16 + 16), patterns.get(r.nextInt(patterns.size())));
        }, 9);
    }

    private static Layer roll(Layer[] l, Layer not, Random r) {
        int sum = 0;
        for (Layer x : l) if (x != not) sum += x.weight;
        int n = r.nextInt(sum);
        for (Layer x : l) if (x != not && (n -= x.weight) < 0) return x;
        return l[0];
    }

    public void place(World w, Random r, BlockPos at, Layer[] pattern) {
        final int size = 33, bound = 15;
        final float radius = 16;
        List<Layer> all = new ArrayList<>();
        List<Float> thick = new ArrayList<>();
        float total = 0;
        for (Layer last = null; total < size; ) {
            last = roll(pattern, last, r);
            float t = last.min + r.nextFloat() * (last.max - last.min);
            all.add(last); thick.add(t); total += t;
        }
        int n = all.size();
        float[] from = new float[n], reach = new float[n];
        float sum = -(total - size) * r.nextFloat();
        for (int i = 0; i < n; i++) { from[i] = i == 0 ? -100 : sum * 2 / size - 1; reach[i] = .5f + r.nextFloat() * .5f; sum += thick.get(i); }
        float gy = (float) Math.cbrt(r.nextFloat() * 2 - 1), flat = (float) Math.sqrt(1 - gy * gy);
        double a = r.nextFloat() * Math.PI * 2;
        float gx = (float) Math.cos(a) * flat, gz = (float) Math.sin(a) * flat;
        NoiseGeneratorSimplex bend = new NoiseGeneratorSimplex(r), edge = new NoiseGeneratorSimplex(r);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -bound; x <= bound; x++) for (int z = -bound; z <= bound; z++) for (int y = -bound; y <= bound; y++) {
            float dx = x / radius, dy = y / radius, dz = z / radius, d = dx * dx + dy * dy + dz * dz;
            p.setPos(at.getX() + x, at.getY() + y, at.getZ() + z);
            if (d > 1 || p.getY() < 1 || p.getY() > 254) continue;
            double nx = p.getX() * .125 + p.getY() * .09, nz = p.getZ() * .125 - p.getY() * .09;
            float v = gx * dx + gy * dy + gz * dz + (float) bend.getValue(nx, nz) * 1.75f / size;
            int i = n - 1;
            while (i > 0 && from[i] > v) i--;
            if (d > reach[i] * (.875f + .125f * (float) edge.getValue(nx, nz))) continue;
            IBlockState[] s = all.get(i).states;
            if (s.length > 0 && w.getBlockState(p).getBlock() == replaces) w.setBlockState(p, s[r.nextInt(s.length)], 2 | 16);
        }
    }
}
