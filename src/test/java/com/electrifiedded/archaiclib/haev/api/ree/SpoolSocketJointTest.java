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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Точная симуляция стыка «жила спула ↔ сокет устройства».
 *
 * Геометрия как в игре: сокеты генератора сидят НА тайле (локальные пиксели внутри его блока,
 * все грани наружу экспонированы), жила лежит в СОСЕДНЕМ блоке и её торцевые клетки несут
 * односторонний контакт в сторону сокета (вторая половина пары — собственная all-face маска
 * сокета). Именно это делает auto-expose спула.
 */
class SpoolSocketJointTest {

    private record Host(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    private static final class Gen implements IReeDevice {
        final BlockPos pos;
        final WireVoxel plus = new WireVoxel(8, 10, 0, com.electrifiedded.archaiclib.haev.api.ree.Polarity.POSITIVE);
        final WireVoxel minus = new WireVoxel(8, 5, 0, com.electrifiedded.archaiclib.haev.api.ree.Polarity.NEGATIVE);
        Gen(BlockPos pos) { this.pos = pos; }
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        @Override public List<Terminal> terminals() {
            return List.of(new Terminal("+", com.electrifiedded.archaiclib.haev.api.ree.Polarity.POSITIVE, plus),
                           new Terminal("-", com.electrifiedded.archaiclib.haev.api.ree.Polarity.NEGATIVE, minus));
        }
        @Override public void stamp(Circuit c, Map<String, Integer> n) {
            int internal = c.newInternalNode();
            c.add(new Component.VoltageSource(internal, n.get("-"), Complex.real(120)));
            c.add(new Component.Resistor(internal, n.get("+"), 1.0));
        }
    }

    private static final class Load implements IReeDevice {
        // Сокеты на ПРОТИВОПОЛОЖНОЙ грани (z=15), смотрящие назад на жилу.
        final BlockPos pos;
        final WireVoxel plus = new WireVoxel(8, 10, 15, com.electrifiedded.archaiclib.haev.api.ree.Polarity.POSITIVE);
        final WireVoxel minus = new WireVoxel(8, 5, 15, com.electrifiedded.archaiclib.haev.api.ree.Polarity.NEGATIVE);
        final double[] seen = {Double.NaN};
        Load(BlockPos pos) { this.pos = pos; }
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        @Override public List<Terminal> terminals() {
            return List.of(new Terminal("+", com.electrifiedded.archaiclib.haev.api.ree.Polarity.POSITIVE, plus),
                           new Terminal("-", com.electrifiedded.archaiclib.haev.api.ree.Polarity.NEGATIVE, minus));
        }
        @Override public void stamp(Circuit c, Map<String, Integer> n) {
            c.add(new Component.Resistor(n.get("+"), n.get("-"), 100.0));
        }
        @Override public void onSolved(Circuit.Solution s, Map<String, Integer> n) {
            seen[0] = s.voltageAcross(n.get("+"), n.get("-"));
        }
    }

    /**
     * Колонна жилы вдоль Z в одном блоке: взаимные N/S контакты по цепочке, а на торцах —
     * ДОПОЛНИТЕЛЬНЫЙ контакт наружу блока (то, что добавляет exposeToward/auto-expose спула).
     * Без торцевых контактов колонна — это «старая» жила до фикса: цепь целая, но к сокетам
     * не подключена.
     */
    private static Set<WireVoxel> column(int x, int y, boolean exposeEnds) {
        Set<WireVoxel> out = new LinkedHashSet<>();
        for (int z = 0; z < 16; z++) {
            WireVoxel v = WireVoxel.isolatedWire(x, y, z).withContact(EnumFacing.NORTH)
                    .withContact(EnumFacing.SOUTH);
            
            out.add(v);
        }
        return out;
    }

    @Test
    void spoolStyleStrandPowersTheLoad() {
        // Генератор (0,0,0): сокеты на грани z=0 → наружу в блок (0,0,-1), локальный z=15.
        // Нагрузка (0,0,-2): сокеты на грани z=15 → наружу в блок (0,0,-1), локальный z=0.
        Gen gen = new Gen(new BlockPos(0, 0, 0));
        Load load = new Load(new BlockPos(0, 0, -2));

        Set<WireVoxel> wires = new LinkedHashSet<>();
        wires.addAll(column(8, 10, true));   // плюс-линия
        wires.addAll(column(8, 5, true));    // минус-линия

        List<IWireHost> hosts = List.of(gen, load, new Host(new BlockPos(0, 0, -1), wires));

        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(hosts, List.of(gen, load));
        assertTrue(asm.conductorEdges().size() > 0, "медный режим: рёбра-резисторы есть");
        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid());

        load.onSolved(s, asm.deviceTerminalNodes().get(1));
        assertTrue(load.seen[0] > 110.0,
                "нагрузка питается через стык 'жила-сокет' (V=" + load.seen[0] + ")");
    }

    /**
     * А вот СТАРАЯ жила (без контактов-торцов наружу... здесь колонна всегда имеет N/S на торцах,
     * поэтому старый случай имитируется разрывом: убираем линию минуса — сеть без обратного провода
     * не питает, и это НЕ должно валить солвер).
     */
    @Test
    void openReturnWireSolvesButDoesNotPower() {
        Gen gen = new Gen(new BlockPos(0, 0, 0));
        Load load = new Load(new BlockPos(0, 0, -2));
        Set<WireVoxel> wires = column(8, 10, true); // только плюс-линия, минуса нет

        List<IWireHost> hosts = List.of(gen, load, new Host(new BlockPos(0, 0, -1), wires));
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(hosts, List.of(gen, load));
        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid(), "разомкнутая сеть не должна делать солвер сингулярным");
        load.onSolved(s, asm.deviceTerminalNodes().get(1));
        assertTrue(load.seen[0] < 1e-6, "без обратного провода ток не течёт");
    }
}
