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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** JSON schematics: parsing, errors, and the bundled examples actually working as circuits. */
class SchematicTest {

    // ------------------------------------------------------------------
    // Harness: a placed schematic part, optionally wired to other parts, solved window by window
    // ------------------------------------------------------------------

    private static SchematicPart bundled(String file) throws Exception {
        try (InputStream in = SchematicLibrary.class.getResourceAsStream(SchematicLibrary.BUNDLED_ROOT + file)) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return SchematicParser.parseAll(text, file).get(0);
        }
    }

    private static SchematicPart parse(String json) {
        return SchematicParser.parseAll(json, "test.json").get(0);
    }

    private static PartInstance place(PartDefinition def, int x) {
        PartInstance p = new PartInstance(x + 1, def, x, 0, 0, EnumFacing.EAST, EnumFacing.UP, null);
        def.initState(p);
        return p;
    }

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

    private static final class Bench {
        final WireStore store = new WireStore();
        final List<PartInstance> parts = new ArrayList<>();
        double t;
        double[] warm;

        PartInstance add(PartDefinition def, int x) {
            PartInstance p = place(def, x);
            for (int[] g : p.pinCells()) {
                store.add(PartInstance.blockOf(g).toLong(),
                        WireVoxel.wire(Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16)));
            }
            parts.add(p);
            return p;
        }

        void wire(int x0, int x1, int z) {
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
                store.add(new BlockPos(Math.floorDiv(x, 16), 0, Math.floorDiv(z, 16)).toLong(),
                        WireVoxel.wire(Math.floorMod(x, 16), 0, Math.floorMod(z, 16)));
            }
        }

        void wireZ(int x, int z0, int z1) {
            for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) {
                store.add(new BlockPos(Math.floorDiv(x, 16), 0, Math.floorDiv(z, 16)).toLong(),
                        WireVoxel.wire(Math.floorMod(x, 16), 0, Math.floorMod(z, 16)));
            }
        }

        Circuit.Solution step() {
            List<IWireHost> hosts = new ArrayList<>();
            for (long k : store.positions().toLongArray()) hosts.add(new StoreWireHost(BlockPos.fromLong(k), store));
            List<IReeDevice> devs = new ArrayList<>();
            for (PartInstance p : parts) devs.add(device(p));
            CircuitAssembler.Assembly a = CircuitAssembler.assemble(hosts, devs);
            t += 0.2;
            Circuit.Solution s = a.circuit().solveTransient(t, 0.2, a.frequency(), warm);
            assertTrue(s.isValid(), "solve failed at t=" + t);
            warm = s.finalUnknowns();
            for (int i = 0; i < parts.size(); i++) {
                parts.get(i).def().onSolved(parts.get(i), s, a.deviceTerminalNodes().get(i), 0.2);
            }
            return s;
        }
    }

    // ------------------------------------------------------------------
    // Units + parsing
    // ------------------------------------------------------------------

    @Test
    void unitsParseLikeAnEngineerWrites() {
        assertEquals(4700, Units.parse("4.7k", Units.Kind.OHM, "t"), 1e-9);
        assertEquals(4700, Units.parse("4.7 kΩ", Units.Kind.OHM, "t"), 1e-9);
        assertEquals(1e-4, Units.parse("100uF", Units.Kind.FARAD, "t"), 1e-15);
        assertEquals(1e-4, Units.parse("100 µF", Units.Kind.FARAD, "t"), 1e-15);
        assertEquals(1e5, Units.parse("100kV", Units.Kind.VOLT, "t"), 1e-9);
        assertEquals(0.02, Units.parse("20mA", Units.Kind.AMP, "t"), 1e-12);
        assertEquals(1e6, Units.parse("1M", Units.Kind.OHM, "t"), 1e-6);
        assertEquals(54000, Units.parse("15Wh", Units.Kind.JOULE, "t"), 1e-6);
        assertEquals(0.5, Units.parse("500mAh", Units.Kind.AMP_HOUR, "t"), 1e-12);
        assertEquals(0.8, Units.parse("80%", Units.Kind.RATIO, "t"), 1e-12);
        assertThrows(SchematicException.class, () -> Units.parse("10 V", Units.Kind.OHM, "t"));
        assertThrows(SchematicException.class, () -> Units.parse("banana", Units.Kind.OHM, "t"));
    }

    @Test
    void allBundledExamplesParse() throws Exception {
        for (String f : SchematicLibrary.BUNDLED) {
            if (f.endsWith(".json")) assertTrue(bundled(f).id().startsWith(SchematicPart.ID_PREFIX), f);
        }
    }

    @Test
    void errorsNameTheProblem() {
        SchematicException touching = assertThrows(SchematicException.class, () -> parse("""
                {"id":"x","pins":[{"name":"a","at":[0,0]},{"name":"b","at":[1,0]}],
                 "body":[[0,1,0]],
                 "components":[{"id":"R","type":"resistor","between":["a","b"],"resistance":1}]}"""));
        assertTrue(touching.getMessage().contains("touch"), touching.getMessage());

        SchematicException badProp = assertThrows(SchematicException.class, () -> parse("""
                {"id":"x","pins":[{"name":"a","at":[0,0]},{"name":"b","at":[2,0]}],
                 "components":[{"id":"R","type":"resistor","between":["a","b"],"resistance":1}],
                 "controls":[{"component":"R","property":"capacitance"}]}"""));
        assertTrue(badProp.getMessage().contains("no property"), badProp.getMessage());

        SchematicException unknown = assertThrows(SchematicException.class, () -> parse("""
                {"id":"x","pins":[{"name":"a","at":[0,0]},{"name":"b","at":[2,0]}],
                 "components":[{"id":"R","type":"flux_capacitor","between":["a","b"]}]}"""));
        assertTrue(unknown.getMessage().contains("unknown type"), unknown.getMessage());
    }

    // ------------------------------------------------------------------
    // Behaviour
    // ------------------------------------------------------------------

    @Test
    void supercapTakes100kVAndStoresFifteenWattHours() throws Exception {
        SchematicPart cap = bundled("supercap_100kv.json");
        // A 100 kV source module charging the supercap through 10 kΩ (τ = 0.108 s).
        SchematicPart src = parse("""
                {"id":"hv","pins":[{"name":"+","at":[0,0],"polarity":"+"},{"name":"-","at":[2,0],"polarity":"-"}],
                 "components":[{"id":"V","type":"vsource","between":["+","-"],"voltage":"100kV","resistance":"10k"}]}""");
        Bench b = new Bench();
        PartInstance hv = b.add(src, 0);       // pins x=0 (+), x=2 (-)
        PartInstance sc = b.add(cap, 10);      // pins x=10 (+), x=14 (-)
        b.wireZ(0, 1, 4); b.wire(0, 10, 4); b.wireZ(10, 1, 3);        // + to + (south side)
        b.wireZ(2, -1, -6); b.wire(2, 14, -6); b.wireZ(14, -5, -1);   // - to - (north side)
        for (int i = 0; i < 10; i++) b.step();
        double v = sc.extra(0);
        assertEquals(100_000, v, 1000, "charged to the full 100 kV (nothing failed)");
        assertEquals(15 * 3600, sc.extra(1), 1500, "≈ 15 Wh stored");
        assertEquals(0, sc.faults());
        assertFalse(sc.burned());
        assertTrue(hv.amps() >= 0);
    }

    @Test
    void ledFlasherActuallyFlashes() throws Exception {
        SchematicPart f = bundled("led_flasher.json");
        Bench b = new Bench();
        PartInstance p = b.add(f, 0);
        int changes = 0;
        Boolean led1WasBrighter = null;
        for (int i = 0; i < 60; i++) { // 12 s
            b.step();
            double g1 = p.glow(0), g2 = p.glow(1);
            if (Math.abs(g1 - g2) < 0.1) continue;
            boolean now = g1 > g2;
            if (led1WasBrighter != null && now != led1WasBrighter) changes++;
            led1WasBrighter = now;
        }
        assertTrue(changes >= 6, "LEDs alternate: " + changes + " swaps in 12 s");
        assertTrue(p.extra(0) < 100, "the internal battery drains");
    }

    @Test
    void regulatedSupplyHoldsItsVoltageAndSwitchesOff() throws Exception {
        SchematicPart psu = bundled("adjustable_psu.json");
        SchematicPart load = parse("""
                {"id":"load","pins":[{"name":"a","at":[0,0]},{"name":"b","at":[2,0]}],
                 "components":[{"id":"R","type":"resistor","between":["a","b"],"resistance":100}]}""");
        Bench b = new Bench();
        PartInstance p = b.add(psu, 0);        // out x=0, gnd x=3
        b.add(load, 10);                        // a x=10, b x=12
        b.wireZ(0, 1, 4); b.wire(0, 10, 4); b.wireZ(10, 1, 3);
        b.wireZ(3, -1, -6); b.wire(3, 12, -6); b.wireZ(12, -5, -1);
        for (int i = 0; i < 3; i++) b.step();
        assertEquals(12.0, p.extra(0), 0.6, "regulated ≈ 12 V into 100 Ω");
        assertTrue(p.glow() > 0.3, "power LED on");

        p.setParam(0, 1); // 5 V option
        for (int i = 0; i < 3; i++) b.step();
        assertEquals(5.0, p.extra(0), 0.5, "5 V setting");

        p.setToggled(false); // right-click toggle
        for (int i = 0; i < 3; i++) b.step();
        assertTrue(Math.abs(p.extra(0)) < 0.2, "switched off: " + p.extra(0));
    }

    @Test
    void transformerModuleStepsDown() throws Exception {
        SchematicPart tr = bundled("step_down_transformer.json");
        SchematicPart ac = parse("""
                {"id":"ac","pins":[{"name":"a","at":[0,0],"polarity":"+"},{"name":"b","at":[2,0],"polarity":"-"}],
                 "components":[{"id":"V","type":"vsource","between":["a","b"],"voltage":230,"waveform":"sine","frequency":50}]}""");
        Bench b = new Bench();
        b.add(ac, 20);                          // a x=20, b x=22
        PartInstance t = b.add(tr, 0);          // p1 (0,0) p2 (0,2) s1 (4,0) s2 (4,2) — local y maps to -z here
        // local +y with right=EAST, outward=UP is NORTH (-z): p2 at z=-2, s2 at z=-2.
        b.wireZ(20, 1, 4); b.wire(-1, 20, 4); b.wireZ(-1, 0, 3);      // a → p1 (0,0,0) via x = -1
        b.wireZ(22, -6, -1); b.wire(-3, 22, -6); b.wireZ(-3, -5, -2); // b → ...
        b.wire(-3, -1, -2);                                           // ... → p2 (0,0,-2)
        for (int i = 0; i < 5; i++) b.step();
        assertEquals(23.0, t.extra(0), 2.5, "230 V × 0.1 on the open secondary");
        assertEquals(0, t.faults());
    }

    @Test
    void limitsOnlyApplyWhenTheFileSetsThem() {
        String common = """
                {"id":"%s","pins":[{"name":"a","at":[0,0],"polarity":"+"},{"name":"b","at":[2,0],"polarity":"-"}],
                 "components":[{"id":"V","type":"vsource","between":["a","m"],"voltage":50},
                               {"id":"R","type":"resistor","between":["m","b"],"resistance":1 %s}]}""";
        Bench free = new Bench();
        PartInstance p1 = free.add(parse(String.format(common, "free", "")), 0);
        free.wireZ(0, 1, 2); free.wire(0, 2, 2); free.wireZ(2, 1, 1);
        free.step();
        assertEquals(0, p1.faults(), "2.5 kW in a resistor with no limits: fine");

        Bench lim = new Bench();
        PartInstance p2 = lim.add(parse(String.format(common, "lim", ", \"maxPower\": \"100W\"")), 0);
        lim.wireZ(0, 1, 2); lim.wire(0, 2, 2); lim.wireZ(2, 1, 1);
        lim.step();
        assertEquals(1, p2.faults(), "maxPower 100 W exceeded → R fails open");
        lim.step();
        assertTrue(p2.amps() < 1e-6, "open resistor: no current any more");
    }

    @Test
    void folderLoadReportsBadFilesButKeepsTheGoodOnes(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        String ok = """
                {"id":"%s","pins":[{"name":"a","at":[0,0]},{"name":"b","at":[2,0]}],
                 "components":[{"id":"R","type":"resistor","between":["a","b"],"resistance":"1k"}]}""";
        java.nio.file.Files.writeString(dir.resolve("a.json"), String.format(ok, "one"));
        java.nio.file.Files.createDirectories(dir.resolve("sub"));
        java.nio.file.Files.writeString(dir.resolve("sub/b.json"), "[" + String.format(ok, "two") + "," + String.format(ok, "one") + "]");
        java.nio.file.Files.writeString(dir.resolve("broken.json"), "{ \"id\": \"x\", ");
        SchematicLibrary.LoadResult r = SchematicLibrary.loadDirectory(dir);
        assertEquals(3, r.files());
        assertEquals(2, r.parts().size(), "one + two load");
        assertEquals(2, r.errors().size(), "broken JSON + duplicate id: " + r.errors());
        assertTrue(r.errors().stream().anyMatch(e -> e.contains("already defined")));
    }

    @Test
    void partsOfAMissingSchematicAreKeptNotDeleted() {
        SchematicPart def = parse("""
                {"id":"keepme","pins":[{"name":"a","at":[0,0]},{"name":"b","at":[2,0]}],
                 "components":[{"id":"R","type":"resistor","between":["a","b"],"resistance":"1k"}]}""");
        com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry.registerOrReplace(def);
        com.electrifiedded.archaiclib.haev.api.ree.part.PartStore store = new com.electrifiedded.archaiclib.haev.api.ree.part.PartStore();
        store.put(place(def, 0));
        net.minecraft.nbt.NBTTagCompound saved = store.writeToNBT(new net.minecraft.nbt.NBTTagCompound());

        com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry.remove(def.id());  // file deleted / typo
        com.electrifiedded.archaiclib.haev.api.ree.part.PartStore gone = new com.electrifiedded.archaiclib.haev.api.ree.part.PartStore();
        gone.readFromNBT(saved);
        assertEquals(0, gone.all().size());
        assertEquals(1, gone.orphanCount(), "kept as an orphan");

        com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry.registerOrReplace(def);  // file fixed
        com.electrifiedded.archaiclib.haev.api.ree.part.PartStore back = new com.electrifiedded.archaiclib.haev.api.ree.part.PartStore();
        back.readFromNBT(gone.writeToNBT(new net.minecraft.nbt.NBTTagCompound()));
        assertEquals(1, back.all().size(), "comes back when the schematic returns");
        com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry.remove(def.id());
    }
}
