package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Длинные линии: серия-редукция обязана давать ТОЧНУЮ физику непрореженного solve при любой
 * длине, держа матрицу малой. Полный контур 800 пикселей меди (туда 400 + обратно 400)
 * сокращается до горстки эквивалентных резисторов; падение напряжения, ток и учёт сегментов
 * для нагрева сохраняются.
 */
class LongLineTest {

    private record Host(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    /** Генератор с сокетами на восточной грани блока. */
    private static final class Gen implements IReeDevice {
        final BlockPos pos;
        final double emf, rOut;
        final double[] currentOut = new double[1];
        final WireVoxel plus = new WireVoxel(15, 10, 8, Polarity.POSITIVE);
        final WireVoxel minus = new WireVoxel(15, 4, 8, Polarity.NEGATIVE);

        Gen(BlockPos pos, double emf, double rOut) { this.pos = pos; this.emf = emf; this.rOut = rOut; }

        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        @Override public List<Terminal> terminals() {
            return List.of(new Terminal("+", Polarity.POSITIVE, plus),
                           new Terminal("-", Polarity.NEGATIVE, minus));
        }
        @Override public void stamp(Circuit c, Map<String, Integer> n) {
            int internal = c.newInternalNode();
            c.add(new Component.VoltageSource(internal, n.get("-"), Complex.real(emf)));
            c.add(new Component.Resistor(internal, n.get("+"), rOut));
        }
        @Override public void onSolved(Circuit.Solution s, Map<String, Integer> n) {
            currentOut[0] = s.sourceCurrent(0).abs();
        }
    }

    /** Нагрузка с сокетами на западной грани блока (смотрит назад на конец линий). */
    private static final class Load implements IReeDevice {
        final BlockPos pos;
        final double ohms;
        final double[] seen = new double[1];
        final WireVoxel plus = new WireVoxel(0, 10, 8, Polarity.POSITIVE);
        final WireVoxel minus = new WireVoxel(0, 4, 8, Polarity.NEGATIVE);

        Load(BlockPos pos, double ohms) { this.pos = pos; this.ohms = ohms; }

        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        @Override public List<Terminal> terminals() {
            return List.of(new Terminal("+", Polarity.POSITIVE, plus),
                           new Terminal("-", Polarity.NEGATIVE, minus));
        }
        @Override public void stamp(Circuit c, Map<String, Integer> n) {
            c.add(new Component.Resistor(n.get("+"), n.get("-"), ohms));
        }
        @Override public void onSolved(Circuit.Solution s, Map<String, Integer> n) {
            seen[0] = s.voltageAcross(n.get("+"), n.get("-"));
        }
    }

    @Test
    void eightHundredPixelRoundTripPowersTheLoadExactly() {
        int len = 400;
        double emf = 120, rOut = 1, rLoad = 50;
        double rPerPx = CircuitAssembler.RESISTANCE_PER_VOXEL;
        double rLineTotal = 2 * (len + 1) * rPerPx; // 400 звеньев + стык на каждом конце // туда и обратно

        Gen gen = new Gen(new BlockPos(-1, 0, 0), emf, rOut);
        Load load = new Load(new BlockPos(Math.floorDiv(len - 1, 16) + 1, 0, 0), rLoad);

        List<IWireHost> hosts = new ArrayList<>();
        hosts.add(gen);
        hosts.add(load);
        // Плюс-линия y=10 и минус-линия y=4, обе длиной len, с взаимными E/W контактами.
        Map<Long, Set<WireVoxel>> byBlock = new LinkedHashMap<>();
        for (int i = 0; i < len; i++) {
            long key = new BlockPos(Math.floorDiv(i, 16), 0, 0).toLong();
            int lx = Math.floorMod(i, 16);
            byBlock.computeIfAbsent(key, k -> new LinkedHashSet<>())
                    .add(WireVoxel.isolatedWire(lx, 10, 8)
                            .withContact(EnumFacing.WEST).withContact(EnumFacing.EAST));
            byBlock.computeIfAbsent(key, k -> new LinkedHashSet<>())
                    .add(WireVoxel.isolatedWire(lx, 4, 8)
                            .withContact(EnumFacing.WEST).withContact(EnumFacing.EAST));
        }
        for (Map.Entry<Long, Set<WireVoxel>> e : byBlock.entrySet()) {
            hosts.add(new Host(BlockPos.fromLong(e.getKey()), e.getValue()));
        }

        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(hosts, List.of(gen, load));

        System.out.println("[dbg] groups=" + asm.edgeGroups().size()
                + " condEdges=" + asm.conductorEdges().size() + " cellToNode=" + asm.cellToNode().size());

        Circuit.Solution s = asm.circuit().solveDC();
        System.out.println("[dbg-s]" + " g=" + asm.edgeGroups().size() + " src=" + s.sourceCurrent(0) + " v1=" + s.voltageReal(1) + " v2=" + s.voltageReal(2) + " v3=" + s.voltageReal(3));
        assertTrue(s.isValid());

        double expectedI = emf / (rOut + rLineTotal + rLoad);
        gen.onSolved(s, asm.deviceTerminalNodes().get(0));
        load.onSolved(s, asm.deviceTerminalNodes().get(1));
        assertEquals(expectedI, gen.currentOut[0], expectedI * 1e-6,
                "ток совпадает с аналитикой полной серии");

        System.out.println("[dbg] src=" + s.sourceCurrent(0) + " v1=" + s.voltageReal(1)
                + " v2=" + s.voltageReal(2) + " v3=" + s.voltageReal(3));
        load.onSolved(s, asm.deviceTerminalNodes().get(1));
        assertEquals(expectedI * rLoad, load.seen[0], expectedI * rLoad * 1e-6,
                "нагрузка питается через 800 пикселей меди с точным падением");
    }

    /** Ток в каждом сегменте линии равен току группы — нагрев работает на редуцированных рёбрах. */
    @Test
    void reducedEdgeGroupsCarryCurrentsForHeat() {
        int len = 304;
        Gen gen = new Gen(new BlockPos(-1, 0, 0), 120, 1);
        Load load = new Load(new BlockPos(Math.floorDiv(len - 1, 16) + 1, 0, 0), 100);

        List<IWireHost> hosts = new ArrayList<>();
        hosts.add(gen);
        hosts.add(load);
        Map<Long, Set<WireVoxel>> byBlock = new LinkedHashMap<>();
        for (int i = 0; i < len; i++) {
            long key = new BlockPos(Math.floorDiv(i, 16), 0, 0).toLong();
            byBlock.computeIfAbsent(key, k -> new LinkedHashSet<>())
                    .add(WireVoxel.isolatedWire(Math.floorMod(i, 16), 10, 8)
                            .withContact(EnumFacing.WEST).withContact(EnumFacing.EAST));
            byBlock.computeIfAbsent(key, k -> new LinkedHashSet<>())
                    .add(WireVoxel.isolatedWire(Math.floorMod(i, 16), 4, 8)
                            .withContact(EnumFacing.WEST).withContact(EnumFacing.EAST));
        }
        for (Map.Entry<Long, Set<WireVoxel>> e : byBlock.entrySet()) {
            hosts.add(new Host(BlockPos.fromLong(e.getKey()), e.getValue()));
        }

        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(hosts, List.of(gen, load));
        Circuit.Solution s = asm.circuit().solveDC();
        System.out.println("[dbg-s]" + " g=" + asm.edgeGroups().size() + " src=" + s.sourceCurrent(0) + " v1=" + s.voltageReal(1) + " v2=" + s.voltageReal(2) + " v3=" + s.voltageReal(3));
        assertTrue(s.isValid());

        double expectedI = 120.0 / (1 + 2 * (len + 1) * CircuitAssembler.RESISTANCE_PER_VOXEL + 100);
        boolean checked = false;
        for (CircuitAssembler.EdgeGroup g : asm.edgeGroups()) {
            if (g.ohmsEq() <= 0 || g.nodeA() == g.nodeB()) continue;
            double i = s.voltageAcross(g.nodeA(), g.nodeB()) / g.ohmsEq();
            assertEquals(expectedI, Math.abs(i), expectedI * 1e-6,
                    "каждое редуцированное ребро несёт серийный ток");
            checked = true;
        }
        assertTrue(checked, "есть хотя бы одно несущее ребро");
    }

    /** Кеш топологии: повторная сборка совпадает с полной, правка провода даёт промах. */
    @Test
    void topologyCacheReusesAndInvalidates() {
        int len = 200;
        Gen gen = new Gen(new BlockPos(-1, 0, 0), 120, 1);
        Load load = new Load(new BlockPos(Math.floorDiv(len - 1, 16) + 1, 0, 0), 100);
        List<IWireHost> hosts = new ArrayList<>();
        hosts.add(gen);
        hosts.add(load);
        Map<Long, Set<WireVoxel>> byBlock = new LinkedHashMap<>();
        for (int i = 0; i < len; i++) {
            long key = new BlockPos(Math.floorDiv(i, 16), 0, 0).toLong();
            for (int y : new int[]{10, 4}) {
                byBlock.computeIfAbsent(key, k -> new LinkedHashSet<>())
                        .add(WireVoxel.isolatedWire(Math.floorMod(i, 16), y, 8)
                                .withContact(EnumFacing.WEST).withContact(EnumFacing.EAST));
            }
        }
        for (Map.Entry<Long, Set<WireVoxel>> e : byBlock.entrySet()) {
            hosts.add(new Host(BlockPos.fromLong(e.getKey()), e.getValue()));
        }
        CircuitAssembler.TopologyCache cache = new CircuitAssembler.TopologyCache();
        double ref = 0;
        for (int k = 0; k < 3; k++) {
            CircuitAssembler.Assembly asm = CircuitAssembler.assemble(hosts, List.of(gen, load),
                    Set.of(), Set.of(), List.of(), cache);
            Circuit.Solution s = asm.circuit().solveDC();
            gen.onSolved(s, asm.deviceTerminalNodes().get(0));
            if (k == 0) ref = gen.currentOut[0];
            assertEquals(ref, gen.currentOut[0], 1e-12);
        }
        assertEquals(1, cache.misses);
        assertEquals(2, cache.hits);
        // Cut the + line in the middle: no current may flow any more, and the cache must notice.
        Set<WireVoxel> mid = byBlock.values().stream().skip(5).findFirst().orElseThrow();
        mid.removeIf(v -> v.y() == 10 && v.x() == 3);
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(hosts, List.of(gen, load),
                Set.of(), Set.of(), List.of(), cache);
        Circuit.Solution s = asm.circuit().solveDC();
        gen.onSolved(s, asm.deviceTerminalNodes().get(0));
        assertEquals(2, cache.misses);
        assertTrue(gen.currentOut[0] < 1e-6, "cut line carries " + gen.currentOut[0]);
    }
}
