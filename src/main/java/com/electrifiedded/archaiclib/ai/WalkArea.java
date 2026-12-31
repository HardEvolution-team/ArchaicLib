package com.electrifiedded.archaiclib.ai;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Predicate;

/** Which cells of a set a mob can really walk between (one block up or down per step, ladders and stairs). */
public final class WalkArea {

    private WalkArea() {}

    /**
     * The cells of {@code stand} (feet positions) that can be walked to and back from {@code starts}.
     *
     * @param climb cells holding a ladder or vine: they connect the levels above and below
     */
    public static Set<BlockPos> connected(Set<BlockPos> stand, Collection<BlockPos> starts, Predicate<BlockPos> climb) {
        Set<BlockPos> seen = new HashSet<>();
        Set<BlockPos> out = new LinkedHashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (BlockPos s : starts) if ((stand.contains(s) || climb.test(s)) && seen.add(s)) queue.add(s);
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            if (stand.contains(p)) out.add(p);
            boolean ladder = climb.test(p);
            for (EnumFacing f : EnumFacing.HORIZONTALS) {
                for (int dy = 1; dy >= -1; dy--) visit(p.offset(f).up(dy), stand, climb, seen, queue);
            }
            if (ladder) visit(p.up(), stand, climb, seen, queue);
            if (ladder || climb.test(p.down())) visit(p.down(), stand, climb, seen, queue);
        }
        return out;
    }

    private static void visit(BlockPos n, Set<BlockPos> stand, Predicate<BlockPos> climb, Set<BlockPos> seen, ArrayDeque<BlockPos> queue) {
        if (seen.contains(n) || !stand.contains(n) && !climb.test(n)) return;
        seen.add(n);
        queue.add(n);
    }
}
