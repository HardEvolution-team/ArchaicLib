package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.api.multiblock.BlockWorldState;
import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import com.electrifiedded.archaiclib.haev.api.multiblock.impl.WorldSnapshot;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Compares the current world against a {@link Pattern} anchored at a controller position and
 * reports which cells are wrong (requirement §2.3: guide the player / debug a build). Runs on
 * the main thread via a fresh {@link WorldSnapshot}; the client then boxes the mismatches
 * (see {@code SelectionRenderer.drawBox}).
 */
public final class StructureTester {

    private StructureTester() {}

    public static final class Mismatch {
        public final BlockPos pos;
        public final String expected;
        public Mismatch(BlockPos pos, String expected) { this.pos = pos; this.expected = expected; }
    }

    public static List<Mismatch> test(World world, BlockPos controllerPos, EnumFacing facing, Pattern pattern) {
        List<Pattern> single = Collections.singletonList(pattern);
        WorldSnapshot snap = WorldSnapshot.capture(world, controllerPos, facing, single);

        List<Mismatch> mismatches = new ArrayList<>();
        BlockWorldState cursor = new BlockWorldState();
        int[] rot = new int[2];

        for (int i = 0; i < pattern.cellCount(); i++) {
            int si = pattern.cellSymbol(i);
            Pattern.rotate(pattern.relX(i), pattern.relZ(i), facing, rot);
            int wx = controllerPos.getX() + rot[0];
            int wy = controllerPos.getY() + pattern.relY(i);
            int wz = controllerPos.getZ() + rot[1];
            int idx = snap.index(wx, wy, wz);
            BlockPos worldPos = new BlockPos(wx, wy, wz);
            if (idx < 0) {
                mismatches.add(new Mismatch(worldPos, pattern.predicateAt(si).describe()));
                continue;
            }
            cursor.set(snap.stateAt(idx), worldPos, new BlockPos(rot[0], pattern.relY(i), rot[1]),
                    snap.probeAt(idx), snap.oresAt(idx));
            if (!pattern.predicateAt(si).test(cursor)) {
                mismatches.add(new Mismatch(worldPos, pattern.predicateAt(si).describe()));
            }
        }
        return mismatches;
    }
}
