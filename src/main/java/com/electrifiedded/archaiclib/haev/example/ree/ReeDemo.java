package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.api.ree.CurrentType;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry;
import com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.init.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One scene of everything the energy engine does by itself, along +X from an origin: a Jacob's ladder
 * too wide to start that a candle lights and its twin without one, a transformer of two coils on an
 * iron frame, a small coil that kicks a big one beside it into a spark, an arc blown aside by a magnet
 * and a street of lamps. Command: {@code /reedemo} (32×9×12 blocks in front of the player).
 */
public final class ReeDemo {
    private ReeDemo() {}

    public static final int LADDER = 3, TWIN = 7, TRANSFORMER = 11, PULSE = 16, BLOWOUT = 21, STREET = 25;

    public static final class Command extends CommandBase {
        @Override public String getName() { return "reedemo"; }
        @Override public String getUsage(ICommandSender s) { return "/reedemo"; }
        @Override public int getRequiredPermissionLevel() { return 2; }
        @Override public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
            if (sender.getEntityWorld() instanceof WorldServer w) build(w, sender.getPosition().add(-14, 0, -8));
        }
    }

    public static void build(WorldServer w, BlockPos o) {
        for (WireSpan s : new ArrayList<>(ReeWireManager.INSTANCE.spans(w).all())) {
            double[] p = s.pointAt(0.5);
            if (p[0] >= o.getX() && p[0] < o.getX() + 48 && p[2] >= o.getZ() - 4 && p[2] < o.getZ() + 8
                    && p[1] >= o.getY() - 1 && p[1] < o.getY() + 9) ReeWireManager.INSTANCE.removeSpan(w, s.id());
        }
        for (PartInstance part : new ArrayList<>(ReePartManager.INSTANCE.parts(w))) {
            double[] p = WireSpan.centre(PartInstance.cellKey(part.pinCells().get(0)));
            if (p[0] >= o.getX() && p[0] < o.getX() + 48 && p[2] >= o.getZ() - 4 && p[2] < o.getZ() + 8
                    && p[1] >= o.getY() - 1 && p[1] < o.getY() + 9) ReePartManager.INSTANCE.remove(w, part.id());
        }
        fill(w, o.add(0, 0, -4), o.add(47, 7, 7), Blocks.AIR.getDefaultState());
        fill(w, o.add(0, -1, -4), o.add(47, -1, 7), Blocks.STONEBRICK.getDefaultState());
        fill(w, o.add(0, 0, -4), o.add(47, 5, -4), Blocks.STONEBRICK.getDefaultState());
        ladder(w, o.add(LADDER, 0, 0), true);
        ladder(w, o.add(TWIN, 0, 0), false);
        transformer(w, o.add(TRANSFORMER, 0, 0));
        pulse(w, o.add(PULSE, 0, 0));
        blowout(w, o.add(BLOWOUT, 0, 0));
        street(w, o.add(STREET, 0, 0));
    }

    // ---- exhibits ----

    /** 15 kV neon transformer on horns 20 mm apart: holds in cold air, breaks down through a flame. */
    private static void ladder(WorldServer w, BlockPos p, boolean candle) {
        fill(w, p.add(-1, 0, -1), p.add(1, 0, 1), Blocks.STONE_SLAB.getStateFromMeta(8));
        PartDefinition def = PartRegistry.get("schematic:nst_15kv");
        ReePartManager.Placement pl = def == null ? null : ReePartManager.INSTANCE.place(w, def, p.getX() * 16 - 12, p.getY() * 16,
                p.getZ() * 16 + 40, EnumFacing.EAST, EnumFacing.UP, null);
        if (pl == null || pl.part() == null) { HaevModule.LOGGER.error("[ReeDemo] no neon transformer"); return; }
        if (candle) w.setBlockState(p.up(), ReeExampleBootstrap.candle.getDefaultState(), 3);
        double x = p.getX() + 0.5, z = p.getZ() + 0.5, y = p.getY() + 1.72;
        for (int s = -1; s <= 1; s += 2) {
            long foot = free(w), throat = free(w), tip = free(w);
            double[] f = {x + s * 0.12, y - 0.05, z}, t = {x + s * 0.014, y, z}, e = {x + s * 0.045, y + 1.5, z};
            span(w, foot, f, throat, t, WireMaterial.COPPER, true, 0);
            span(w, throat, t, tip, e, WireMaterial.COPPER, true, 0);
            long pin = PartInstance.cellKey(pl.part().pinCells().get(s < 0 ? 0 : 1));
            span(w, pin, WireSpan.centre(pin), foot, f, WireMaterial.COPPER, false, 0.08);
        }
    }

    /** 24 V in, a lamp for 230 V out: 6 and 60 turns on two limbs of one iron frame. */
    private static void transformer(WorldServer w, BlockPos p) {
        int bx = p.getX() * 16, by = p.getY() * 16, bz = p.getZ() * 16 + 6;
        for (int x = 0; x < 30; x++) for (int y = 0; y < 30; y++) for (int z = 0; z < 4; z++) {
            if (x < 4 || x > 25 || y < 4 || y > 25) add(w, bx + x, by + y, bz + z, WireVoxel.iron(bx + x & 15, by + y & 15, bz + z & 15));
        }
        long[] in = coil(w, bx + 2, by + 12, bz + 2, 3, 6, 1);
        long[] out = coil(w, bx + 28, by + 5, bz + 2, 3, 20, 3);
        BlockPos g = p.add(-2, 0, -2), l = p.add(3, 0, -2);
        generator(w, g, CurrentType.AC, 24, 50, 0.05, 1);
        w.setBlockState(l, ReeExampleBootstrap.lamp.getDefaultState(), 3);
        lead(w, socket(g, true), in[0], 0.2, 3);
        lead(w, socket(g, false), in[1], 0.35, 3);
        lead(w, socket(l, true), out[0], 0.2, 1);
        lead(w, socket(l, false), out[1], 0.35, 1);
    }

    /** One short DC pulse a second into 5 turns; 60 turns beside them end in a 0.4 mm spark gap. No common wire or iron. */
    private static void pulse(WorldServer w, BlockPos p) {
        int bx = p.getX() * 16 + 8, by = p.getY() * 16 + 3, bz = p.getZ() * 16 + 8;
        rod(w, bx, by, bz, 12);
        long[] in = coil(w, bx, by + 3, bz, 3, 5, 1);
        rod(w, bx + 11, by, bz, 24);
        long[] out = coil(w, bx + 11, by + 2, bz, 3, 20, 3);
        BlockPos g = p.add(-1, 0, -2);
        generator(w, g, CurrentType.PULSED_DC, 3000, 1, 10, 0.0005);
        lead(w, socket(g, true), in[0], 0.2, 2);
        lead(w, socket(g, false), in[1], 0.35, 2);
        double x = p.getX() + 1.4, y = p.getY() + 2.1, z = p.getZ() + 0.9;
        for (int s = 0; s < 2; s++) {
            long a = free(w), b = free(w);
            double[] tip = {x + (s == 0 ? -0.0042 : 0.0042), y, z}, end = {x + (s == 0 ? -0.2 : 0.2), y, z};
            span(w, a, tip, b, end, WireMaterial.TUNGSTEN, true, 0);
            span(w, out[s], WireSpan.centre(out[s]), b, end, WireMaterial.COPPER, false, 0.02);
        }
    }

    /** A DC arc between two rods, and an electromagnet behind it that pushes it aside. */
    private static void blowout(WorldServer w, BlockPos p) {
        BlockPos g = p.add(-1, 0, -2), m = p.add(1, 0, -2);
        generator(w, g, CurrentType.DC, 1500, 0, 250, 1);
        double x = p.getX() + 0.5, y = p.getY() + 1.4, z = p.getZ() + 1.1;
        for (int s = -1; s <= 1; s += 2) {
            long a = free(w), b = free(w);
            double[] tip = {x + s * 0.0041, y, z}, end = {x + s * 0.35, y + 0.35, z};
            span(w, a, tip, b, end, WireMaterial.TUNGSTEN, true, 0);
            span(w, socket(g, s < 0), WireSpan.centre(socket(g, s < 0)), b, end, WireMaterial.COPPER, false, 0.05);
        }
        int bx = p.getX() * 16 + 8, by = p.getY() * 16 + 4, bz = p.getZ() * 16 + 8;
        rod(w, bx, by, bz, 14);
        long[] c = coil(w, bx, by + 2, bz, 3, 10, 1);
        generator(w, m, CurrentType.DC, 12, 0, 0.5, 1);
        lead(w, socket(m, true), c[0], 0.2, 3);
        lead(w, socket(m, false), c[1], 0.35, 3);
    }

    /** Forty lamps on one line of free wires: a network of a few hundred parts. */
    private static void street(WorldServer w, BlockPos p) {
        BlockPos g = p.add(0, 0, 1);
        generator(w, g, CurrentType.AC, 230, 50, 0.5, 1);
        long[] line = {socket(g, true), socket(g, false)};
        double[][] at = {WireSpan.centre(line[0]), WireSpan.centre(line[1])};
        for (int i = 0; i < 40; i++) {
            BlockPos l = p.add(1 + i % 20, i / 20 * 2, -2);
            if (i >= 20) l = p.add(1 + 39 - i, 2, -2);
            if (l.getY() > p.getY()) w.setBlockState(l.down(), Blocks.STONE_SLAB.getStateFromMeta(8), 2);
            w.setBlockState(l, ReeExampleBootstrap.lamp.getDefaultState(), 3);
            for (int s = 0; s < 2; s++) {
                long k = free(w);
                double[] q = {l.getX() + 0.5, l.getY() + 1.15 + 0.12 * s, l.getZ() - 0.1};
                span(w, line[s], at[s], k, q, WireMaterial.COPPER, false, 0.03);
                long sock = socket(l, s == 0);
                span(w, k, q, sock, WireSpan.centre(sock), WireMaterial.COPPER, false, 0);
                line[s] = k;
                at[s] = q;
            }
        }
    }

    // ---- building ----

    private static void fill(World w, BlockPos a, BlockPos b, IBlockState st) {
        for (BlockPos q : BlockPos.getAllInBox(a, b)) {
            for (WireVoxel v : new ArrayList<>(ReeWireManager.INSTANCE.voxelsAt(w, q))) ReeWireManager.INSTANCE.remove(w, q, v);
            w.setBlockState(q, st, 2);
        }
    }

    private static void generator(World w, BlockPos p, CurrentType type, double volts, double hz, double ohms, double duty) {
        w.setBlockState(p, ReeExampleBootstrap.generator.getDefaultState(), 3);
        if (!(w.getTileEntity(p) instanceof TileReeGenerator g)) return;
        g.setCurrentType(type);
        g.setVoltage(volts);
        g.setFrequency(hz);
        g.setDutyCycle(duty);
        g.setOutputResistance(ohms);
    }

    private static long socket(BlockPos p, boolean plus) { return CircuitAssembler.cellKey(p.toLong(), 8, plus ? 10 : 5, 0); }

    private static long free(World w) { return ReeWireManager.INSTANCE.spans(w).newFreeKey(); }

    private static void span(World w, long ka, double[] a, long kb, double[] b, WireMaterial m, boolean bare, double sag) {
        if (ReeWireManager.INSTANCE.addSpan(w, ka, a, kb, b, m.index(), bare, sag) == null) {
            HaevModule.LOGGER.error("[ReeDemo] wire {} -> {} failed", ka, kb);
        }
    }

    /** An insulated lead of several strands over the back of a machine. */
    private static void lead(World w, long from, long to, double up, int strands) {
        double[] a = WireSpan.centre(from), b = WireSpan.centre(to);
        for (int i = 0; i < strands; i++) {
            long k = free(w);
            double[] m = {(a[0] + b[0]) / 2, Math.max(a[1], b[1]) + up + 0.02 * i, Math.min(a[2], b[2]) - 0.05 - 0.02 * i};
            span(w, from, a, k, m, WireMaterial.COPPER, false, 0);
            span(w, k, m, to, b, WireMaterial.COPPER, false, 0);
        }
    }

    private static void add(World w, int x, int y, int z, WireVoxel v) {
        ReeWireManager.INSTANCE.add(w, new BlockPos(x >> 4, y >> 4, z >> 4), v);
    }

    private static void rod(World w, int cx, int y0, int cz, int height) {
        for (int y = 0; y < height; y++) for (int x = -2; x < 2; x++) for (int z = -2; z < 2; z++) {
            add(w, cx + x, y0 + y, cz + z, WireVoxel.iron(cx + x & 15, y0 + y & 15, cz + z & 15));
        }
    }

    /**
     * Winds {@code rows} turns upwards around a vertical axis, then further layers over them, up and
     * down in turn, all in one sense. Returns the cells of the wire's two ends.
     */
    private static long[] coil(World w, int cx, int y0, int cz, int r0, int rows, int layers) {
        List<int[]> path = new ArrayList<>();
        int y = y0, step = 1;
        for (int l = 0; l < layers; l++) {
            List<int[]> ring = ring(cx, cz, r0 + l);
            int n = ring.size(), k = 0;
            // The next layer begins right outside the cell the last one ended at.
            for (int i = 0; i < n && l > 0; i++) {
                int[] e = path.get(path.size() - 1), c = ring.get(i);
                if (Math.abs(e[0] - c[0]) + Math.abs(e[2] - c[1]) == 1) k = i;
            }
            for (int t = 0; t < rows; t++) {
                for (int i = 0; i < n - 1; i++) {
                    int[] c = ring.get((k + i) % n);
                    path.add(new int[]{c[0], y, c[1]});
                }
                k = (k + n - 2) % n;
                if (t < rows - 1) y += step;
            }
            step = -step;
        }
        Map<List<Integer>, Integer> contacts = new HashMap<>();
        for (int i = 0; i < path.size(); i++) for (int j : new int[]{i - 1, i + 1}) {
            if (j < 0 || j >= path.size()) continue;
            int[] a = path.get(i), b = path.get(j);
            contacts.merge(List.of(a[0], a[1], a[2]),
                    1 << EnumFacing.getFacingFromVector(b[0] - a[0], b[1] - a[1], b[2] - a[2]).getIndex(), (p, q) -> p | q);
        }
        for (int[] c : path) {
            add(w, c[0], c[1], c[2], WireVoxel.fromPacked(WireVoxel.wire(c[0] & 15, c[1] & 15, c[2] & 15).packed(), contacts.get(List.of(c[0], c[1], c[2]))));
        }
        return new long[]{key(path.get(0)), key(path.get(path.size() - 1))};
    }

    private static List<int[]> ring(int cx, int cz, int r) {
        List<int[]> out = new ArrayList<>();
        for (int i = -r; i < r; i++) out.add(new int[]{cx + i, cz - r});
        for (int i = -r; i < r; i++) out.add(new int[]{cx + r, cz + i});
        for (int i = r; i > -r; i--) out.add(new int[]{cx + i, cz + r});
        for (int i = r; i > -r; i--) out.add(new int[]{cx - r, cz + i});
        return out;
    }

    private static long key(int[] c) {
        return CircuitAssembler.cellKey(new BlockPos(c[0] >> 4, c[1] >> 4, c[2] >> 4).toLong(), c[0] & 15, c[1] & 15, c[2] & 15);
    }
}
