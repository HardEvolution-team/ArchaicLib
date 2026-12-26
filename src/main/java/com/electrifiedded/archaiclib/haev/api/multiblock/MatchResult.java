package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable outcome of a validation job, produced by the (off-thread) validator and applied
 * on the main thread by the controller. Contains only plain data — positions and roles — so
 * it crosses the thread boundary safely without carrying any world/TE references.
 */
public final class MatchResult {

    public static final MatchResult NO_MATCH =
            new MatchResult(false, -1, EnumFacing.NORTH, Collections.emptyList(),
                    Collections.emptyMap(), null);

    private final boolean matched;
    private final int patternIndex;          // which alternative matched
    private final EnumFacing facing;
    private final List<BlockPos> partPositions;
    private final Map<PortRole, List<BlockPos>> ports;
    private final String failureReason;      // null when matched

    public MatchResult(boolean matched, int patternIndex, EnumFacing facing,
                       List<BlockPos> partPositions, Map<PortRole, List<BlockPos>> ports,
                       String failureReason) {
        this.matched = matched;
        this.patternIndex = patternIndex;
        this.facing = facing;
        this.partPositions = partPositions;
        this.ports = ports;
        this.failureReason = failureReason;
    }

    public boolean isMatched() { return matched; }
    public int getPatternIndex() { return patternIndex; }
    public EnumFacing getFacing() { return facing; }
    public List<BlockPos> getPartPositions() { return partPositions; }

    public List<BlockPos> getPorts(PortRole role) {
        return ports.getOrDefault(role, Collections.emptyList());
    }

    public Map<PortRole, List<BlockPos>> getPorts() { return ports; }
    public String getFailureReason() { return failureReason; }

    public static Map<PortRole, List<BlockPos>> emptyPorts() {
        return new EnumMap<>(PortRole.class);
    }
}
