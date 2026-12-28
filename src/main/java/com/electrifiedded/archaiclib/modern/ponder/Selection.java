/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.util.math.*;

import java.util.*;
import java.util.function.Predicate;

/** Blocks of a scene. A box gives a new selection when something is added; one of single blocks grows itself. */
public final class Selection implements Iterable<BlockPos>, Predicate<BlockPos> {
    private final Set<BlockPos> all = new LinkedHashSet<>();
    private final BlockPos min, max;

    Selection(BlockPos a, BlockPos b) {
        min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        for (BlockPos p : BlockPos.getAllInBox(min, max)) all.add(p.toImmutable());
    }
    private Selection(Selection s) { all.addAll(s.all); min = max = null; }

    @Override public boolean test(BlockPos p) { return all.contains(p instanceof BlockPos.MutableBlockPos ? p.toImmutable() : p); }
    public Selection add(Selection o) { Selection s = min == null ? this : new Selection(this); s.all.addAll(o.all); return s; }
    public Selection substract(Selection o) { Selection s = min == null ? this : new Selection(this); s.all.removeAll(o.all); return s; }
    public Selection copy() { return min == null ? new Selection(this) : new Selection(min, max); }
    @Override public Iterator<BlockPos> iterator() { return new ArrayList<>(all).iterator(); }

    public Vec3d getCenter() {
        if (min != null) return new AxisAlignedBB(min, max.add(1, 1, 1)).getCenter();
        if (all.isEmpty()) return Vec3d.ZERO;
        double x = 0, y = 0, z = 0;
        for (BlockPos p : all) { x += p.getX(); y += p.getY(); z += p.getZ(); }
        return new Vec3d(x / all.size() + .5, y / all.size() + .5, z / all.size() + .5);
    }
    void outline(Outliner o, Object slot, int color) {
        if (min != null) o.box(slot, new AxisAlignedBB(min, max.add(1, 1, 1)), color, 1 / 16f);
        else o.cluster(slot, all, color, 1 / 16f);
    }
}
