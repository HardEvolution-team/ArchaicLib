package com.electrifiedded.archaiclib.haev.api.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Presents one {@link PartInstance} to the network as an {@link IReeDevice}. Its terminals sit ON the
 * pin voxels (which are ordinary store conductors), each in its own block — a part lying across a
 * block seam is one device spanning both blocks. After each solve it lets the definition read the
 * result, then integrates the body temperature and destroys the part if it overheats.
 */
public final class PartDevice implements IReeDevice {

    private final PartInstance part;
    private final World world;
    private final List<Terminal> terminals = new ArrayList<>();
    private final Map<String, BlockPos> terminalBlocks = new HashMap<>();
    private final BlockPos anchor;

    PartDevice(PartInstance part, World world) {
        this.part = part;
        this.world = world;
        List<int[]> cells = part.pinCells();
        List<PartDefinition.Pin> pins = part.def().pins();
        for (int i = 0; i < pins.size(); i++) {
            int[] g = cells.get(i);
            WireVoxel socket = WireVoxel.wire(Math.floorMod(g[0], 16), Math.floorMod(g[1], 16),
                    Math.floorMod(g[2], 16));
            terminals.add(new Terminal(pins.get(i).name(), pins.get(i).polarity(), socket));
            terminalBlocks.put(pins.get(i).name(), PartInstance.blockOf(g));
        }
        this.anchor = cells.isEmpty() ? PartInstance.blockOf(new int[]{part.originX(), part.originY(), part.originZ()})
                : PartInstance.blockOf(cells.get(0));
    }

    public PartInstance part() { return part; }

    @Override public BlockPos wirePos() { return anchor; }

    /** Pins are store voxels already; the device adds none of its own. */
    @Override public Set<WireVoxel> wireVoxels() { return Set.of(); }

    @Override public List<Terminal> terminals() { return terminals; }

    @Override public BlockPos terminalPos(Terminal t) {
        BlockPos p = terminalBlocks.get(t.name());
        return p == null ? anchor : p;
    }

    @Override public Drive drive() { return part.def().drive(part); }

    @Override
    public double driveFrequency() {
        Drive d = drive();
        return d.frequencyHz();
    }

    @Override
    public void stamp(Circuit circuit, Map<String, Integer> terminalNodes) {
        part.clearComps();
        part.def().stamp(part, circuit, terminalNodes);
    }

    @Override
    public void onSolved(Circuit.Solution solution, Map<String, Integer> terminalNodes, Drive drive) {
        if (world == null || world.isRemote) return;
        double seconds = solution.windowSeconds() > 0 ? solution.windowSeconds()
                : com.electrifiedded.archaiclib.haev.api.ree.network.ReeNetworkManager.WINDOW_SECONDS;
        if (solution.isValid()) {
            part.def().onSolved(part, solution, terminalNodes, seconds);
        } else {
            part.clearReadout();
        }
        ReePartManager.INSTANCE.afterSolve(world, part, seconds);
    }
}
