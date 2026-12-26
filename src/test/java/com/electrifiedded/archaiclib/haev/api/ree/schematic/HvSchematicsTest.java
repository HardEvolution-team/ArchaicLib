package com.electrifiedded.archaiclib.haev.api.ree.schematic;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.StoreWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The bundled high-voltage modules deliver what they promise: the multiplier ~0.8 MV, the NST 15 kV / 30 mA. */
class HvSchematicsTest {

    private static SchematicPart bundled(String file) throws Exception {
        try (InputStream in = SchematicLibrary.class.getResourceAsStream(SchematicLibrary.BUNDLED_ROOT + file)) {
            return SchematicParser.parseAll(new String(in.readAllBytes(), StandardCharsets.UTF_8), file).get(0);
        }
    }

    /** Solve a lone module (optionally with a resistor across its pins) for n windows; returns {Vpeak, Irms}. */
    private static double[] run(String file, double loadOhms, int windows) throws Exception {
        return run(file, loadOhms, windows, false);
    }

    private static double[] run(String file, double loadOhms, int windows, boolean sparkGap) throws Exception {
        PartDefinition def = bundled(file);
        PartInstance p = new PartInstance(1, def, 0, 0, 0, EnumFacing.EAST, EnumFacing.UP, null);
        def.initState(p);
        WireStore store = new WireStore();
        List<IReeDevice.Terminal> terms = new ArrayList<>();
        Map<String, BlockPos> blocks = new HashMap<>();
        List<int[]> cells = p.pinCells();
        for (int i = 0; i < cells.size(); i++) {
            int[] g = cells.get(i);
            WireVoxel v = WireVoxel.wire(Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16));
            store.add(PartInstance.blockOf(g).toLong(), v);
            terms.add(new IReeDevice.Terminal(def.pins().get(i).name(), def.pins().get(i).polarity(), v));
            blocks.put(def.pins().get(i).name(), PartInstance.blockOf(g));
        }
        long[] keys = new long[2];
        for (int i = 0; i < 2; i++) {
            int[] g = cells.get(i);
            keys[i] = CircuitAssembler.cellKey(PartInstance.blockOf(g).toLong(), Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16));
        }
        IReeDevice dev = new IReeDevice() {
            @Override public List<Terminal> terminals() { return terms; }
            @Override public BlockPos terminalPos(Terminal t) { return blocks.get(t.name()); }
            @Override public void stamp(Circuit c, Map<String, Integer> n) { p.clearComps(); p.def().stamp(p, c, n); }
            @Override public BlockPos wirePos() { return blocks.values().iterator().next(); }
            @Override public java.util.Set<WireVoxel> wireVoxels() { return java.util.Set.of(); }
        };
        double t = 0, v = 0, i = 0;
        double[] warm = null;
        for (int w = 0; w < windows; w++) {
            List<IWireHost> hosts = new ArrayList<>();
            for (long k : store.positions().toLongArray()) hosts.add(new StoreWireHost(BlockPos.fromLong(k), store));
            boolean on = loadOhms > 0 && (!sparkGap || v > 4.2e5);
            List<CircuitAssembler.Link> links = on ? List.of(new CircuitAssembler.Link(keys[0], keys[1], loadOhms)) : List.of();
            CircuitAssembler.Assembly a = CircuitAssembler.assemble(hosts, List.of(dev), java.util.Set.of(), java.util.Set.of(), links);
            t += 0.2;
            Circuit.Solution s = a.circuit().solveTransient(t, 0.2, a.frequency(), warm);
            assertTrue(s.isValid());
            warm = s.finalUnknowns();
            def.onSolved(p, s, a.deviceTerminalNodes().get(0), 0.2);
            Map<String, Integer> n = a.deviceTerminalNodes().get(0);
            v = s.voltagePeak(n.get(def.pins().get(0).name()), n.get(def.pins().get(1).name()));
            if (on) i = s.componentCurrentRms(a.linkComponents()[0]);
            if (sparkGap) System.out.printf("window %d gap=%s V=%.0f%n", w, on, v);
        }
        return new double[]{v, i};
    }

    @Test
    void multiplierReachesHundredsOfKilovolts() throws Exception {
        double[] r = run("hv_multiplier.json", 0, 15);
        assertTrue(r[0] > 4e5 && r[0] < 1.2e6, "no-load output " + r[0]);
    }

    @Test
    void multiplierSparkCycle() throws Exception {
        run("hv_multiplier.json", 1540, 40, true);
    }

    @Test
    void neonTransformerIsCurrentLimited() throws Exception {
        double[] open = run("nst_15kv.json", 0, 3);
        assertTrue(open[0] > 17e3 && open[0] < 25e3, "open-circuit peak " + open[0]);
        double[] shorted = run("nst_15kv.json", 100, 3);
        assertTrue(shorted[1] > 0.02 && shorted[1] < 0.045, "short-circuit current " + shorted[1]);
    }
}
