package com.electrifiedded.archaiclib.haev.api.multiblock.impl;

import com.electrifiedded.archaiclib.haev.api.multiblock.BlockWorldState;
import com.electrifiedded.archaiclib.haev.api.multiblock.IPredicate;
import com.electrifiedded.archaiclib.haev.api.multiblock.MatchResult;
import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import com.electrifiedded.archaiclib.haev.api.multiblock.PortRole;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.capabilities.Capability;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Pure, stateless-per-thread structure matcher. Given an immutable {@link Pattern} and an
 * immutable {@link WorldSnapshot}, it decides whether the structure is present — with no
 * world access and no locking, so it runs freely on a worker thread (requirement §1.1, §3).
 *
 * <p>A single {@code StructureValidator} instance owns reusable scratch buffers (the block
 * cursor, the probe adapter, the rotation scratch) and is confined to one job at a time, so
 * the whole traversal allocates nothing per cell. Positions in the returned {@link
 * MatchResult} are stored as <b>rotated offsets from the controller</b>, so the controller
 * resolves them with a plain {@code controllerPos.add(offset)} on the main thread.
 */
public final class StructureValidator {

    private final int[] rot = new int[2];
    private final BlockWorldState cursor = new BlockWorldState();
    private final ReusableProbe probe = new ReusableProbe();
    private final int[] counts = new int[64]; // per-symbol match counts (grows if needed)

    /** Try each alternative pattern in order; return the first that forms. */
    public MatchResult validate(BlockPos controllerPos, EnumFacing facing,
                                List<Pattern> patterns, WorldSnapshot snapshot) {
        return validate(controllerPos, new EnumFacing[]{ facing }, patterns, snapshot);
    }

    /** Try each candidate facing (× each alternative pattern); return the first that forms. */
    public MatchResult validate(BlockPos controllerPos, EnumFacing[] facings,
                                List<Pattern> patterns, WorldSnapshot snapshot) {
        String lastReason = "no pattern matched";
        for (EnumFacing facing : facings) {
            for (int pi = 0; pi < patterns.size(); pi++) {
                MatchResult r = validateOne(controllerPos, facing, patterns.get(pi), pi, snapshot);
                if (r.isMatched()) return r;
                lastReason = r.getFailureReason();
            }
        }
        return new MatchResult(false, -1, facings[0], java.util.Collections.emptyList(),
                java.util.Collections.emptyMap(), lastReason);
    }

    private MatchResult validateOne(BlockPos controllerPos, EnumFacing facing,
                                    Pattern pattern, int patternIndex, WorldSnapshot snapshot) {
        probe.bind(snapshot);
        int symCount = pattern.symbolCount();
        int[] localCounts = symCount <= counts.length ? counts : new int[symCount];
        for (int i = 0; i < symCount; i++) localCounts[i] = 0;

        List<BlockPos> parts = new ArrayList<>();
        Map<PortRole, List<BlockPos>> ports = new EnumMap<>(PortRole.class);

        int cellCount = pattern.cellCount();
        for (int i = 0; i < cellCount; i++) {
            int si = pattern.cellSymbol(i);
            IPredicate pred = pattern.predicateAt(si);

            Pattern.rotate(pattern.relX(i), pattern.relZ(i), facing, rot);
            int wx = controllerPos.getX() + rot[0];
            int wy = controllerPos.getY() + pattern.relY(i);
            int wz = controllerPos.getZ() + rot[1];

            int idx = snapshot.index(wx, wy, wz);
            if (idx < 0) {
                return fail(facing, "cell out of captured range at rel "
                        + pattern.relX(i) + "," + pattern.relY(i) + "," + pattern.relZ(i));
            }
            probe.index = idx;
            BlockPos rotatedOffset = new BlockPos(rot[0], pattern.relY(i), rot[1]);
            cursor.set(snapshot.stateAt(idx), controllerPos.add(rotatedOffset), rotatedOffset,
                    probe, snapshot.oresAt(idx));

            if (!pred.test(cursor)) {
                return fail(facing, "predicate '" + pred.describe() + "' failed at rel "
                        + pattern.relX(i) + "," + pattern.relY(i) + "," + pattern.relZ(i));
            }
            localCounts[si]++;

            // Record ports (rotated offset) and part cells that carried a tile-entity.
            PortRole role = pattern.portRoleAt(si);
            if (role.isPort()) {
                ports.computeIfAbsent(role, k -> new ArrayList<>()).add(rotatedOffset);
            }
            parts.add(rotatedOffset);
        }

        // min/max count check, grouped by predicate identity (a predicate may back >1 symbol).
        String countErr = checkCounts(pattern, localCounts, symCount);
        if (countErr != null) return fail(facing, countErr);

        return new MatchResult(true, patternIndex, facing, parts, ports, null);
    }

    private static String checkCounts(Pattern pattern, int[] counts, int symCount) {
        for (int s = 0; s < symCount; s++) {
            IPredicate pred = pattern.predicateAt(s);
            if (pred.minCount() == 0 && pred.maxCount() == Integer.MAX_VALUE) continue;
            int total = 0;
            for (int t = 0; t < symCount; t++) {
                if (pattern.predicateAt(t) == pred) total += counts[t];
            }
            if (total < pred.minCount()) {
                return "predicate '" + pred.describe() + "' needs >= " + pred.minCount()
                        + " (found " + total + ")";
            }
            if (total > pred.maxCount()) {
                return "predicate '" + pred.describe() + "' allows <= " + pred.maxCount()
                        + " (found " + total + ")";
            }
        }
        return null;
    }

    private static MatchResult fail(EnumFacing facing, String reason) {
        return new MatchResult(false, -1, facing, java.util.Collections.emptyList(),
                java.util.Collections.emptyMap(), reason);
    }

    /** Capability probe backed by the current snapshot cell — reused, no per-cell alloc. */
    private static final class ReusableProbe implements BlockWorldState.CapabilityProbe {
        private WorldSnapshot snapshot;
        private Capability<?>[] caps;
        int index;

        void bind(WorldSnapshot s) {
            this.snapshot = s;
            this.caps = s.probedCaps();
        }

        @Override
        public boolean has(Capability<?> cap) {
            long mask = snapshot.capMaskAt(index);
            if (mask == 0L) return false;
            for (int i = 0; i < caps.length; i++) {
                if (caps[i] == cap && (mask & (1L << i)) != 0L) return true;
            }
            return false;
        }
    }
}
