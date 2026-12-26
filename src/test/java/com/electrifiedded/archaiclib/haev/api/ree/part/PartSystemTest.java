package com.electrifiedded.archaiclib.haev.api.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.StoreWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import com.electrifiedded.archaiclib.haev.example.ree.part.ReeParts;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pixel parts: geometry, storage, catalogue sanity, and real circuits built from parts + wire. */
class PartSystemTest {

    static { ReeParts.all(); }

    // ------------------------------------------------------------------
    // Geometry
    // ------------------------------------------------------------------

    @Test
    void floorPartRunsAlongRightAndGrowsOutward() {
        assertArrayEquals(new int[]{1, 0, 0}, PartGeometry.cellOffset(EnumFacing.EAST, EnumFacing.UP, new int[]{1, 0, 0}));
        assertArrayEquals(new int[]{0, 1, 0}, PartGeometry.cellOffset(EnumFacing.EAST, EnumFacing.UP, new int[]{0, 0, 1}));
        assertArrayEquals(new int[]{0, 0, -1}, PartGeometry.cellOffset(EnumFacing.UP, EnumFacing.NORTH, new int[]{0, 0, 1}));
    }

    @Test
    void everyOrientationIsAProperRotationAndCellZeroStaysPut() {
        for (EnumFacing outward : EnumFacing.VALUES) {
            for (EnumFacing right : EnumFacing.VALUES) {
                if (!PartGeometry.valid(right, outward)) continue;
                EnumFacing up = PartGeometry.up(right, outward);
                assertNotEquals(right.getAxis(), up.getAxis());
                assertNotEquals(outward.getAxis(), up.getAxis());
                // The render transform must map local cell (i,j,k) exactly onto its integer cell.
                int[] off = PartGeometry.cellOffset(right, outward, new int[]{2, 0, 1});
                double[] centre = PartGeometry.point(right, outward, 0, 0, 0, 2.5, 0.5, 1.5);
                assertEquals(off[0] + 0.5, centre[0], 1e-9);
                assertEquals(off[1] + 0.5, centre[1], 1e-9);
                assertEquals(off[2] + 0.5, centre[2], 1e-9);
            }
        }
    }

    @Test
    void placementOrientationIsAlwaysValid() {
        for (EnumFacing outward : EnumFacing.VALUES) {
            for (EnumFacing look : EnumFacing.HORIZONTALS) {
                assertTrue(PartGeometry.valid(PartGeometry.placementRight(outward, look, false), outward));
                assertTrue(PartGeometry.valid(PartGeometry.placementRight(outward, look, true), outward));
            }
        }
    }

    // ------------------------------------------------------------------
    // Catalogue sanity: pins never touch (they would short), cells never overlap
    // ------------------------------------------------------------------

    @Test
    void pinsNeverTouchAndCellsAreDistinct() {
        for (PartDefinition def : PartRegistry.all()) {
            List<PartDefinition.Pin> pins = def.pins();
            for (int i = 0; i < pins.size(); i++) {
                assertEquals(0, pins.get(i).cell()[2], def.id() + " pin must lie in the wire layer");
                for (int j = i + 1; j < pins.size(); j++) {
                    int[] a = pins.get(i).cell(), b = pins.get(j).cell();
                    int d = Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
                    assertTrue(d > 1, def.id() + ": pins " + i + "/" + j + " touch");
                }
            }
            List<int[]> all = def.allCells();
            for (int i = 0; i < all.size(); i++) {
                for (int j = i + 1; j < all.size(); j++) {
                    assertFalse(java.util.Arrays.equals(all.get(i), all.get(j)), def.id() + " duplicate cell");
                }
            }
            assertNotNull(def.model(new PartInstance(1, def, 0, 0, 0, EnumFacing.EAST, EnumFacing.UP, null)));
        }
    }

    @Test
    void storeIndexesPinsAndBodyAndRoundTripsNbt() {
        PartStore store = new PartStore();
        PartInstance r = new PartInstance(store.nextId(), ReeParts.RESISTOR, 30, 1, -5,
                EnumFacing.WEST, EnumFacing.UP, new double[]{4700, 2});
        store.put(r);
        long pin0 = PartInstance.cellKey(r.globalCell(new int[]{0, 0, 0}));
        long body = PartInstance.cellKey(r.globalCell(new int[]{1, 0, 0}));
        assertTrue(store.isPin(pin0));
        assertTrue(store.isBody(body));
        assertFalse(store.cellsFree(new PartInstance(99, ReeParts.RESISTOR, 30, 1, -5,
                EnumFacing.WEST, EnumFacing.UP, null)));

        NBTTagCompound tag = store.writeToNBT(new NBTTagCompound());
        PartStore back = new PartStore();
        back.readFromNBT(tag);
        PartInstance r2 = back.get(r.id());
        assertEquals(4700, r2.param(0), 1e-9);
        assertEquals(EnumFacing.WEST, r2.right());
        assertTrue(back.isBody(body));
        assertTrue(back.nextId() > r.id());
    }

    @Test
    void seriesSteppingAndColourCode() {
        PartParam r = ReeParts.RESISTOR.params().get(0);
        assertEquals(5600, r.step(4700, +1, false), 1e-6);
        assertEquals(3900, r.step(4700, -1, false), 1e-6);
        assertEquals(1000, r.step(820, +1, false), 1e-6);
        assertEquals(47000, r.step(4700, +1, true), 1e-6);
        // 4.7 kΩ = yellow, violet, red, gold.
        PartModel m = ReeParts.RESISTOR.model(new PartInstance(1, ReeParts.RESISTOR, 0, 0, 0,
                EnumFacing.EAST, EnumFacing.UP, new double[]{4700, 1}));
        List<Integer> colours = new ArrayList<>();
        for (PartModel.Box b : m.boxes()) colours.add(b.rgb());
        assertTrue(colours.containsAll(List.of(0xF4D21F, 0x7B2C9E, 0xC62828, 0xC9A227)));
    }

    // ------------------------------------------------------------------
    // Parts in real circuits: wired through the wire store, assembled, solved
    // ------------------------------------------------------------------

    /** A minimal device adapter over a PartInstance (PartDevice without the world). */
    private static IReeDevice device(PartInstance p) {
        List<IReeDevice.Terminal> terms = new ArrayList<>();
        Map<String, BlockPos> blocks = new HashMap<>();
        List<int[]> cells = p.pinCells();
        for (int i = 0; i < cells.size(); i++) {
            int[] g = cells.get(i);
            PartDefinition.Pin pin = p.def().pins().get(i);
            terms.add(new IReeDevice.Terminal(pin.name(), pin.polarity(),
                    WireVoxel.wire(Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16))));
            blocks.put(pin.name(), PartInstance.blockOf(g));
        }
        return new IReeDevice() {
            @Override public List<Terminal> terminals() { return terms; }
            @Override public BlockPos terminalPos(Terminal t) { return blocks.get(t.name()); }
            @Override public void stamp(Circuit c, Map<String, Integer> n) { p.clearComps(); p.def().stamp(p, c, n); }
            @Override public BlockPos wirePos() { return blocks.values().iterator().next(); }
            @Override public java.util.Set<WireVoxel> wireVoxels() { return java.util.Set.of(); }
        };
    }

    private static void addPins(WireStore store, PartInstance p) {
        for (int[] g : p.pinCells()) {
            store.add(PartInstance.blockOf(g).toLong(),
                    WireVoxel.wire(Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16)));
        }
    }

    /** Lay a straight painted wire (all contacts) between two global cells along one axis. */
    private static void wire(WireStore store, int[] a, int[] b) {
        int[] d = {Integer.signum(b[0] - a[0]), Integer.signum(b[1] - a[1]), Integer.signum(b[2] - a[2])};
        int[] c = a.clone();
        while (true) {
            store.add(PartInstance.blockOf(c).toLong(),
                    WireVoxel.wire(Math.floorMod(c[0], 16), Math.floorMod(c[1], 16), Math.floorMod(c[2], 16)));
            if (java.util.Arrays.equals(c, b)) break;
            for (int k = 0; k < 3; k++) c[k] += d[k];
        }
    }

    private static List<IWireHost> hosts(WireStore store) {
        List<IWireHost> out = new ArrayList<>();
        for (long k : store.positions().toLongArray()) out.add(new StoreWireHost(BlockPos.fromLong(k), store));
        return out;
    }

    private record Solved(Circuit.Solution s, CircuitAssembler.Assembly a) {}

    private static Solved solve(WireStore store, List<PartInstance> parts, double t, double[] warm) {
        List<IReeDevice> devs = new ArrayList<>();
        for (PartInstance p : parts) devs.add(device(p));
        CircuitAssembler.Assembly a = CircuitAssembler.assemble(hosts(store), devs);
        Circuit.Solution s = a.circuit().solveTransient(t, 0.2, 0, warm);
        for (int i = 0; i < parts.size(); i++) parts.get(i).def().onSolved(parts.get(i), s, a.deviceTerminalNodes().get(i), 0.2);
        return new Solved(s, a);
    }

    @Test
    void batteryResistorLedCircuitThroughWireAcrossBlockSeams() {
        // Li-ion cell, 150 Ω resistor and a red LED on a floor, joined by painted wire; the loop
        // deliberately crosses block boundaries (x = 16) — the old components never connected.
        WireStore store = new WireStore();
        PartInstance bat = new PartInstance(1, ReeParts.BATTERY, 10, 0, 0, EnumFacing.EAST, EnumFacing.UP, null);
        ReeParts.BATTERY.initState(bat);
        PartInstance res = new PartInstance(2, ReeParts.RESISTOR, 18, 0, 0, EnumFacing.EAST, EnumFacing.UP,
                new double[]{150, 1});
        PartInstance led = new PartInstance(3, ReeParts.LED, 18, 0, 6, EnumFacing.EAST, EnumFacing.UP, null);
        for (PartInstance p : List.of(bat, res, led)) addPins(store, p);
        // bat+ (15,0,0) → res.a (18,0,0)
        wire(store, new int[]{16, 0, 0}, new int[]{17, 0, 0});
        // res.b (21,0,0) → led.a (18,0,6): down z at x=22 then back along x=... route via (22,0,0)->(22,0,3)->(18,0,3)->(18,0,5)
        wire(store, new int[]{22, 0, 0}, new int[]{22, 0, 3});
        wire(store, new int[]{21, 0, 3}, new int[]{18, 0, 3});
        wire(store, new int[]{18, 0, 4}, new int[]{18, 0, 5});
        // led.k (20,0,6) → bat− (10,0,0): (21,0,6)->(21,0,9)->(9,0,9)->(9,0,0)
        wire(store, new int[]{21, 0, 6}, new int[]{21, 0, 9});
        wire(store, new int[]{20, 0, 9}, new int[]{9, 0, 9});
        wire(store, new int[]{9, 0, 8}, new int[]{9, 0, 0});

        Solved r = solve(store, List.of(bat, res, led), 0.2, null);
        assertTrue(r.s().isValid());
        // (≈4.2 V − 1.9 V) / (150 + 8 Ω LED bulk + wire) ≈ 14.5 mA
        assertTrue(led.amps() > 0.011 && led.amps() < 0.017, "LED current " + led.amps());
        assertTrue(led.glow() > 0.5, "LED lit");
        assertEquals(led.amps(), res.amps(), 1e-4, "series loop: same current everywhere");
        assertTrue(bat.state(0) < 1.0, "the cell discharges");
    }

    @Test
    void ledWithoutResistorBurnsAndFuseBlowsOnAShort() {
        // LED straight across a Li-ion cell: amps flow, it dies of heat within seconds.
        WireStore store = new WireStore();
        PartInstance bat = new PartInstance(1, ReeParts.BATTERY, 0, 0, 0, EnumFacing.EAST, EnumFacing.UP, null);
        ReeParts.BATTERY.initState(bat);
        PartInstance led = new PartInstance(2, ReeParts.LED, 7, 0, 0, EnumFacing.EAST, EnumFacing.UP, null);
        addPins(store, bat);
        addPins(store, led);
        wire(store, new int[]{6, 0, 0}, new int[]{6, 0, 0});                      // bat+ (5) → led.a (7)
        wire(store, new int[]{10, 0, 0}, new int[]{10, 0, 3});                     // led.k (9) → ...
        wire(store, new int[]{9, 0, 3}, new int[]{-1, 0, 3});
        wire(store, new int[]{-1, 0, 2}, new int[]{-1, 0, 0});                     // → bat− (0)
        Solved r = solve(store, List.of(bat, led), 0.2, null);
        assertTrue(led.amps() > 0.08, "no current limit: " + led.amps());
        double t = PartThermal.step(20, led.watts(), ReeParts.LED.thermalResistance(led),
                ReeParts.LED.thermalCapacity(led), 3.0);
        assertTrue(t > ReeParts.LED.failTemperature(led), "LED cooks: " + t + " °C");

        // A 1 A fuse carrying a ~10x overload: element passes its melting point within a second.
        PartInstance fuse = new PartInstance(3, ReeParts.FUSE, 0, 0, 0, EnumFacing.EAST, EnumFacing.UP,
                new double[]{3});
        double r1 = 0.06; // ≈ element resistance at 1 A
        double tf = PartThermal.step(20, 10 * 10 * r1, ReeParts.FUSE.thermalResistance(fuse),
                ReeParts.FUSE.thermalCapacity(fuse), 0.2);
        assertTrue(tf > ReeParts.FUSE.failTemperature(fuse), "fuse blows: " + tf);
        double tRated = PartThermal.equilibrium(1 * 1 * r1, ReeParts.FUSE.thermalResistance(fuse));
        assertTrue(tRated < ReeParts.FUSE.failTemperature(fuse), "fuse holds at rated current");
    }

    @Test
    void capacitorChargesKeepsChargeAndVentsWhenReversed() {
        // Battery (3.7 V Li-ion) → 1 kΩ → 1000 µF: τ = 1 s; after 1 s ≈ 63 %.
        WireStore store = new WireStore();
        PartInstance bat = new PartInstance(1, ReeParts.BATTERY, 0, 0, 0, EnumFacing.EAST, EnumFacing.UP, null);
        ReeParts.BATTERY.initState(bat);
        PartInstance res = new PartInstance(2, ReeParts.RESISTOR, 7, 0, 0, EnumFacing.EAST, EnumFacing.UP,
                new double[]{1000, 1});
        PartInstance cap = new PartInstance(3, ReeParts.CAPACITOR, 12, 0, 0, EnumFacing.EAST, EnumFacing.UP,
                new double[]{1000e-6, 1});
        for (PartInstance p : List.of(bat, res, cap)) addPins(store, p);
        wire(store, new int[]{6, 0, 0}, new int[]{6, 0, 0});    // bat+ → res.a
        wire(store, new int[]{11, 0, 0}, new int[]{11, 0, 0});  // res.b → cap+
        wire(store, new int[]{15, 0, 0}, new int[]{15, 0, 4});  // cap− → ...
        wire(store, new int[]{14, 0, 4}, new int[]{-1, 0, 4});
        wire(store, new int[]{-1, 0, 3}, new int[]{-1, 0, 0});  // → bat−
        double[] warm = null;
        for (int k = 1; k <= 5; k++) warm = solve(store, List.of(bat, res, cap), k * 0.2, warm).s().finalUnknowns();
        double v = cap.state(0);
        double emf = bat.extra(1);
        assertEquals(emf * (1 - Math.exp(-1)), v, 0.25, "RC charge after one time constant");
        assertFalse(cap.takeFailureRequest(), "charging normally is fine");

        // A charged cap on its own keeps its charge (nothing to discharge through but gmin).
        WireStore alone = new WireStore();
        addPins(alone, cap);
        solve(alone, List.of(cap), 2.0, null);
        assertEquals(v, cap.state(0), 0.01, "isolated capacitor holds its charge");

        // Reverse-charged electrolytic: it vents.
        PartInstance rev = new PartInstance(4, ReeParts.CAPACITOR, 0, 0, 0, EnumFacing.EAST, EnumFacing.UP, null);
        rev.setState(0, -5);
        WireStore rs = new WireStore();
        addPins(rs, rev);
        solve(rs, List.of(rev), 0.2, null);
        assertTrue(rev.takeFailureRequest(), "reverse polarity destroys an electrolytic");
    }
}
