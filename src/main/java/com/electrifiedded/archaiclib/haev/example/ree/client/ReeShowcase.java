package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.api.ree.CurrentType;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.CoilWinder;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry;
import com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.SpanStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import com.electrifiedded.archaiclib.haev.example.ree.ItemCoilWinder;
import com.electrifiedded.archaiclib.haev.example.ree.ReeExampleBootstrap;
import com.electrifiedded.archaiclib.haev.example.ree.TileReeGenerator;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.init.Blocks;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.io.File;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Development aid, inert unless the JVM runs with {@code -Dhaev.reeShots=1}: opens a test world and
 * builds working electrical rigs — a Jacob's ladder on a 15 kV neon-sign transformer, a Cockcroft–Walton
 * multiplier sparking to a grounded rod, an induction furnace, wires overloaded until they glow, smoke
 * and melt — then films each one ({@code -Dhaev.reeShots.ffmpeg=<exe>} → mp4) and takes screenshots
 * into {@code screenshots/ree_*}, and quits.
 */
@SideOnly(Side.CLIENT)
public final class ReeShowcase {
    private static final String WORLD = "haev_ree_test";
    private static final int Y = 121;

    /** A shot: name, camera (x y z yaw pitch), time of day, seconds to wait first, seconds to film, rig to build first. */
    private record Shot(String name, double x, double y, double z, float yaw, float pitch, long time, double warm,
                        double film, Runnable before) {}

    private final List<Shot> shots = new ArrayList<>();
    private int state, wait, index;
    private boolean launched;
    private double filmEnd, shotAt1, shotAt2;
    private int shotsTaken;
    private Recorder rec;
    private final String ffmpeg = System.getProperty("haev.reeShots.ffmpeg", "");

    public static void initIfRequested() {
        if (!"1".equals(System.getProperty("haev.reeShots"))) return;
        MinecraftForge.EVENT_BUS.register(new ReeShowcase());
    }

    private ReeShowcase() {
        String only = System.getProperty("haev.reeShots.only", "");
        add(new Shot("demo_ladders", 105.5, Y + 2.3, 5.2, 180, 4, 13200, 8, 5, () -> server(w -> com.electrifiedded.archaiclib.haev.example.ree.ReeDemo.build(w, new BlockPos(100, Y, 0)))), only);
        add(new Shot("demo_ladder", 103.5, Y + 2.3, 2.6, 180, 0, 13200, 1, 6, null), only);
        add(new Shot("demo_ladder_b", 103.5, Y + 2.3, 2.6, 180, 0, 13200, 0.3, 2, null), only);
        add(new Shot("demo_transformer", 112.3, Y + 1.9, 4.6, 180, 14, 13200, 1, 3, null), only);
        add(new Shot("demo_pulse", 117.0, Y + 1.9, 3.2, 180, 8, 13200, 1, 6, null), only);
        add(new Shot("demo_blowout", 121.5, Y + 1.7, 3.2, 180, 6, 13200, 1, 4, null), only);
        add(new Shot("demo_street", 135.5, Y + 3.0, 7.5, 180, 8, 13200, 1, 3, null), only);
        add(new Shot("demo_meter_wire", 112.75, Y + 1.5, 1.9, 180, 25, 13200, 1, 2, () -> { cmd("/gamerule sendCommandFeedback false"); cmd("/replaceitem entity @p slot.weapon.mainhand archaiclib:ree_meter"); }), only);
        add(new Shot("demo_meter_field", 121.5, Y + 1.25, 2.0, 180, 8, 13200, 1, 2, null), only);
        add(new Shot("ladder", 0.5, Y + 1.3, 1.9, 180, 6, 13200, 6, 18, null), only);
        add(new Shot("ladder_close", 0.75, Y + 1.0, 1.6, 172, -12, 13200, 1, 10, null), only);
        add(new Shot("multiplier", 15.0, Y + 1.5, 3.6, 180, 6, 13200, 8, 14, null), only);
        add(new Shot("spark_close", 14.83, Y + 1.72, 1.25, 180, 9, 13200, 18, 10, null), only);
        add(new Shot("power_ladder", -9.5, Y + 1.5, 2.9, 180, -6, 13200, 3, 16, null), only);
        add(new Shot("water", 22.4, Y + 0.85, 1.7, 180, 14, 13200, 6, 12, null), only);
        add(new Shot("furnace", 29.0, Y + 1.0, 1.6, 160, 22, 13200, 150, 20, null), only);
        add(new Shot("wires", 40.6, Y + 1.45, 0.9, 180, 12, 13200, 0.5, 26, () -> server(ReeShowcase::buildWires)), only);
    }

    private void add(Shot s, String only) {
        if (only.isEmpty() || java.util.Arrays.stream(only.split(",")).anyMatch(s.name::startsWith)) shots.add(s);
    }

    private static void cmd(String c) { Minecraft.getMinecraft().player.sendChatMessage(c); }

    private static void server(java.util.function.Consumer<WorldServer> job) {
        IntegratedServer s = Minecraft.getMinecraft().getIntegratedServer();
        if (s == null) return;
        s.addScheduledTask(() -> {
            try { job.accept(s.getWorld(0)); }
            catch (Exception e) { HaevModule.LOGGER.error("[ReeShots] build failed", e); }
        });
    }

    private static double now() { return System.nanoTime() * 1e-9; }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!launched) {
            if (mc.currentScreen instanceof GuiMainMenu) {
                launched = true;
                if (new File(mc.gameDir, "saves/" + WORLD).isDirectory()) {
                    mc.launchIntegratedServer(WORLD, WORLD, null);
                } else {
                    WorldSettings ws = new WorldSettings(4242424242L, GameType.CREATIVE, true, false, WorldType.FLAT);
                    ws.enableCommands();
                    mc.launchIntegratedServer(WORLD, WORLD, ws);
                }
            }
            return;
        }
        if (mc.player == null || mc.world == null) return;
        mc.gameSettings.pauseOnLostFocus = false;
        if (mc.currentScreen != null) mc.displayGuiScreen(null);
        mc.gameSettings.hideGUI = index >= shots.size() || !shots.get(index).name.startsWith("demo_meter");
        // Plain picture: the shots are there to see the wires.
        com.electrifiedded.archaiclib.haev.client.config.WorldShaders.horror.enabled = false;
        mc.player.capabilities.isFlying = true;
        if (wait > 0) { wait--; return; }
        switch (state) {
            case 0 -> {
                cmd("/gamerule doDaylightCycle false");
                cmd("/gamerule doWeatherCycle false");
                cmd("/gamerule doMobSpawning false");
                cmd("/gamerule doFireTick false");
                cmd("/weather clear 999999");
                cmd("/time set 13200");
                cmd("/tp @p 15 " + (Y + 3) + " 6");
                wait = 100;
                state = 1;
            }
            case 1 -> {
                server(ReeShowcase::buildAll);
                wait = 200;
                state = 2;
            }
            case 2 -> {
                if (index >= shots.size()) {
                    HaevModule.LOGGER.info("[ReeShots] done");
                    mc.shutdown();
                    state = 9;
                    return;
                }
                Shot s = shots.get(index);
                if (s.before != null) s.before.run();
                cmd("/time set " + s.time);
                cmd(String.format(java.util.Locale.ROOT, "/tp @p %.3f %.3f %.3f %.1f %.1f", s.x, s.y - mc.player.getEyeHeight(), s.z, s.yaw, s.pitch));
                wait = (int) (s.warm * 20) + 20;
                state = 3;
            }
            case 3 -> {
                Shot s = shots.get(index);
                look(mc, s);
                filmEnd = now() + s.film;
                shotAt1 = now() + s.film * 0.35;
                shotAt2 = now() + s.film * 0.7;
                shotsTaken = 0;
                if (!ffmpeg.isEmpty()) {
                    File out = new File(mc.gameDir, "screenshots/ree_" + s.name + ".mp4");
                    out.getParentFile().mkdirs();
                    rec = Recorder.start(ffmpeg, out, mc.displayWidth, mc.displayHeight);
                }
                HaevModule.LOGGER.info("[ReeShots] filming {}", s.name);
                state = 4;
            }
            case 4 -> look(mc, shots.get(index));
            default -> { }
        }
    }

    private static void look(Minecraft mc, Shot s) {
        mc.player.rotationYaw = mc.player.prevRotationYaw = s.yaw;
        mc.player.rotationPitch = mc.player.prevRotationPitch = s.pitch;
        mc.player.rotationYawHead = mc.player.prevRotationYawHead = s.yaw;
    }

    @SubscribeEvent
    public void onRender(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.END || state != 4) return;
        Minecraft mc = Minecraft.getMinecraft();
        Shot s = shots.get(index);
        double t = now();
        if (rec != null) rec.frame(mc, t);
        if ((shotsTaken == 0 && t >= shotAt1) || (shotsTaken == 1 && t >= shotAt2)) {
            ScreenShotHelper.saveScreenshot(mc.gameDir, "ree_" + s.name + "_" + (++shotsTaken) + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }
        if (t >= filmEnd) {
            if (rec != null) { rec.finish(); rec = null; }
            HaevModule.LOGGER.info("[ReeShots] filmed {} (arcs {}, sparks {}, fps {})", s.name,
                    ClientReeFx.ARCS.size(), ClientReeFx.SPARKS.size(), Minecraft.getDebugFPS());
            index++;
            state = 2;
            wait = 5;
        }
    }

    // ------------------------------------------------------------------ rigs (server thread)

    private static void fill(WorldServer w, int x0, int y0, int z0, int x1, int y1, int z1, IBlockState st) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            w.setBlockState(new BlockPos(x, y, z), st, 2);
        }
    }

    static void buildAll(WorldServer w) {
        fill(w, -16, Y, -8, 50, Y + 8, 10, Blocks.AIR.getDefaultState());
        fill(w, -16, Y - 4, -8, 50, Y - 2, 10, Blocks.STONE.getDefaultState());
        fill(w, -16, Y - 1, -8, 50, Y - 1, 10, Blocks.GRASS.getDefaultState());
        // a dark backdrop wall so the discharges read well
        fill(w, -16, Y, -6, 50, Y + 7, -6, Blocks.STONEBRICK.getDefaultState());
        buildLadder(w, 0, 0);
        buildMultiplier(w, 14, 0);
        buildFurnace(w, 28, 0);
        buildPowerLadder(w, -10, 0);
        buildWater(w, 22, 0);
        HaevModule.LOGGER.info("[ReeShots] rigs built");
    }

    private static PartInstance place(WorldServer w, String schematic, int bx, int by, int bz) {
        PartDefinition def = PartRegistry.get("schematic:" + schematic);
        if (def == null) {
            HaevModule.LOGGER.error("[ReeShots] schematic {} not loaded", schematic);
            return null;
        }
        ReePartManager.Placement p = ReePartManager.INSTANCE.place(w, def, bx * 16 + 4, by * 16, bz * 16 + 8,
                EnumFacing.EAST, EnumFacing.UP, null);
        if (p.part() == null) HaevModule.LOGGER.error("[ReeShots] place {} failed: {}", schematic, p.result());
        return p.part();
    }

    private static long pinKey(PartInstance p, int i) { return PartInstance.cellKey(p.pinCells().get(i)); }

    private static long free(WorldServer w) { return ReeWireManager.INSTANCE.spans(w).newFreeKey(); }

    private static WireSpan span(WorldServer w, long ka, double[] a, long kb, double[] b, WireMaterial m, boolean bare, double sag) {
        WireSpan s = ReeWireManager.INSTANCE.addSpan(w, ka, a, kb, b, m.index(), bare, sag);
        if (s == null) HaevModule.LOGGER.error("[ReeShots] span failed {} -> {}", ka, kb);
        return s;
    }

    /** 15 kV / 30 mA neon-sign transformer feeding two 2.2 m copper horns on a stone plinth. */
    static void buildLadder(WorldServer w, int x, int z) {
        fill(w, x - 1, Y, z - 1, x + 1, Y, z + 1, Blocks.STONE_SLAB.getDefaultState());
        PartInstance nst = place(w, "nst_15kv", x - 3, Y, z + 3);
        if (nst == null) return;
        double cx = x + 0.5, cz = z + 0.5, base = Y + 0.5 + 0.08;
        double half0 = 0.0015 + 0.004; // 3 mm gap between the horn surfaces at the throat
        double top = base + 1.6, halfTop = 0.06;
        for (int side = -1; side <= 1; side += 2) {
            long foot = free(w), throat = free(w), tip = free(w);
            double[] f = {cx + side * 0.06, Y + 0.5 + 0.012, cz};
            double[] th = {cx + side * half0, base, cz};
            double[] tp = {cx + side * halfTop, top, cz};
            span(w, foot, f, throat, th, WireMaterial.COPPER, true, 0);
            span(w, throat, th, tip, tp, WireMaterial.COPPER, true, 0);
            long pin = pinKey(nst, side < 0 ? 0 : 1);
            span(w, pin, WireSpan.centre(pin), foot, f, WireMaterial.COPPER, false, 0.08);
        }
    }

    /** 0.8 MV Cockcroft–Walton stack: terminal rod at 1.6 m, grounded rod 0.45 m from its tip. */
    static void buildMultiplier(WorldServer w, int x, int z) {
        PartInstance hv = place(w, "hv_multiplier", x - 2, Y, z + 2);
        if (hv == null) return;
        long out = pinKey(hv, 0), gnd = pinKey(hv, 1);
        // insulated feed up to the terminal, then a bare horizontal electrode
        long t0 = free(w), t1 = free(w), t2 = free(w);
        double h = Y + 1.6;
        double[] p0 = {x + 0.0, h, z + 0.5}, p1 = {x + 0.2, h, z + 0.5}, p2 = {x + 0.6, h, z + 0.5};
        span(w, out, WireSpan.centre(out), t0, p0, WireMaterial.COPPER, false, 0.05);
        span(w, t0, p0, t1, p1, WireMaterial.COPPER, true, 0);
        span(w, t1, p1, t2, p2, WireMaterial.STEEL, true, 0);
        // the grounded rod, standing on the grass (touching earth), 0.45 m from the tip
        long g0 = free(w), g1 = free(w);
        double gx = x + 1.05;
        double[] q0 = {gx, Y + 0.004, z + 0.5}, q1 = {gx, h + 0.4, z + 0.5};
        span(w, g0, q0, g1, q1, WireMaterial.STEEL, true, 0);
        span(w, gnd, WireSpan.centre(gnd), g0, q0, WireMaterial.COPPER, false, 0.05);
    }

    /**
     * A stiff 3 kV / 50 Hz supply (60 Ω behind it) on tungsten horns 0.5 mm apart at the throat: a
     * fat, yellow-white power arc that races up and loops over the top.
     */
    static void buildPowerLadder(WorldServer w, int x, int z) {
        fill(w, x - 1, Y, z - 1, x + 1, Y, z + 1, Blocks.STONE_SLAB.getDefaultState());
        BlockPos gen = new BlockPos(x, Y, z - 3);
        w.setBlockState(gen, ReeExampleBootstrap.generator.getDefaultState(), 3);
        if (w.getTileEntity(gen) instanceof TileReeGenerator g) {
            g.setCurrentType(CurrentType.AC);
            g.setVoltage(3000);
            g.setFrequency(50);
            g.setOutputResistance(60);
        }
        long plus = CircuitAssembler.cellKey(gen.toLong(), 8, 10, 0), minus = CircuitAssembler.cellKey(gen.toLong(), 8, 5, 0);
        double cx = x + 0.5, cz = z + 0.5, base = Y + 0.5 + 0.08;
        double half0 = 0.00025 + 0.004, top = base + 1.4, halfTop = 0.09;
        for (int side = -1; side <= 1; side += 2) {
            long foot = free(w), throat = free(w), tip = free(w);
            double[] f = {cx + side * 0.06, Y + 0.5 + 0.012, cz};
            double[] th = {cx + side * half0, base, cz};
            double[] tp = {cx + side * halfTop, top, cz};
            span(w, foot, f, throat, th, WireMaterial.TUNGSTEN, true, 0);
            span(w, throat, th, tip, tp, WireMaterial.TUNGSTEN, true, 0);
            long pin = side < 0 ? plus : minus;
            bundleTo(w, pin, foot, f, 4);
        }
    }

    private static void bundleTo(WorldServer w, long pin, long to, double[] b, int strands) {
        double[] a = WireSpan.centre(pin);
        for (int i = 0; i < strands; i++) {
            double[] m = {(a[0] + b[0]) / 2 + 0.01 * i, (a[1] + b[1]) / 2 + 0.2, (a[2] + b[2]) / 2};
            long k = free(w);
            span(w, pin, a, k, m, WireMaterial.COPPER, false, 0);
            span(w, k, m, to, b, WireMaterial.COPPER, false, 0);
        }
    }

    /** A second multiplier whose terminal hangs 0.3 m over a pond: sparks strike the water. */
    static void buildWater(WorldServer w, int x, int z) {
        fill(w, x - 1, Y - 1, z - 1, x + 1, Y - 1, z + 1, Blocks.WATER.getDefaultState());
        PartInstance hv = place(w, "hv_multiplier", x - 4, Y, z + 2);
        if (hv == null) return;
        long out = pinKey(hv, 0), gnd = pinKey(hv, 1);
        long t0 = free(w), t1 = free(w), t2 = free(w);
        double h = Y + 0.3;
        double[] p0 = {x - 1.6, Y + 1.0, z + 0.5}, p1 = {x - 0.4, Y + 0.6, z + 0.5}, p2 = {x + 0.5, h, z + 0.5};
        span(w, out, WireSpan.centre(out), t0, p0, WireMaterial.COPPER, false, 0.05);
        span(w, t0, p0, t1, p1, WireMaterial.COPPER, false, 0);
        span(w, t1, p1, t2, p2, WireMaterial.STEEL, true, 0);
        long g0 = free(w), g1 = free(w);
        double[] q0 = {x - 2.5, Y + 0.004, z + 0.5}, q1 = {x - 2.5, Y + 0.6, z + 0.5};
        span(w, g0, q0, g1, q1, WireMaterial.STEEL, true, 0);
        span(w, gnd, WireSpan.centre(gnd), g0, q0, WireMaterial.COPPER, false, 0.05);
    }

    /** A pulsed generator driving a 6-turn coil on a 4×4×14-pixel iron core. */
    static void buildFurnace(WorldServer w, int x, int z) {
        BlockPos gen = new BlockPos(x + 2, Y, z);
        w.setBlockState(gen, ReeExampleBootstrap.generator.getDefaultState(), 3);
        if (w.getTileEntity(gen) instanceof TileReeGenerator g) {
            g.setCurrentType(CurrentType.PULSED_DC);
            g.setVoltage(400);
            g.setFrequency(800);
            g.setDutyCycle(0.5);
            g.setOutputResistance(0.2);
        }
        BlockPos core = new BlockPos(x, Y, z);
        for (int py = 1; py <= 14; py++) for (int px = 6; px <= 9; px++) for (int pz = 6; pz <= 9; pz++) {
            ReeWireManager.INSTANCE.add(w, core, WireVoxel.iron(px, py, pz));
        }
        CoilWinder.Plan plan = ItemCoilWinder.windAt(w, core, 6, 1, 6, 6);
        if (plan == null) { HaevModule.LOGGER.error("[ReeShots] coil plan failed"); return; }
        long a = ItemCoilWinder.keyOf(plan.leadA()), b = ItemCoilWinder.keyOf(plan.leadB());
        long plus = CircuitAssembler.cellKey(gen.toLong(), 8, 10, 0), minus = CircuitAssembler.cellKey(gen.toLong(), 8, 5, 0);
        // Hundreds of amps: each lead is a bundle of six 1 mm² strands.
        bundle(w, plus, a, 24, 0.2);
        bundle(w, minus, b, 24, -0.2);
    }

    private static void bundle(WorldServer w, long from, long to, int strands, double offsetZ) {
        double[] a = WireSpan.centre(from), b = WireSpan.centre(to);
        for (int i = 0; i < strands; i++) {
            double ang = i * Math.PI * 2 / strands;
            double[] m = {(a[0] + b[0]) / 2 + 0.02 * Math.cos(ang), (a[1] + b[1]) / 2 + 0.06 + 0.02 * Math.sin(ang),
                    (a[2] + b[2]) / 2 + offsetZ};
            long k = free(w);
            span(w, from, a, k, m, WireMaterial.COPPER, false, 0);
            span(w, k, m, to, b, WireMaterial.COPPER, false, 0);
        }
    }

    /**
     * Overloaded conductors: a bare copper loop on a stiff 60 V supply (glows, melts, draws an arc), a
     * bare nichrome heater on 24 V (steady orange glow) and an insulated copper loop on 6 V (smokes, then
     * its jacket burns off).
     */
    static void buildWires(WorldServer w) {
        int x = 40, z = 0;
        loop(w, new BlockPos(x, Y, z - 2), 60, 0.15, WireMaterial.COPPER, true, 1.3);
        loop(w, new BlockPos(x + 2, Y, z - 2), 100, 0.05, WireMaterial.NICHROME, true, 1.1);
        loop(w, new BlockPos(x - 2, Y, z - 2), 30, 0.5, WireMaterial.COPPER, false, 0.9);
    }

    /** A loop from the generator's (rear) sockets, over the top and across in front of it. */
    private static void loop(WorldServer w, BlockPos gen, double volts, double rOut, WireMaterial m, boolean bare, double height) {
        w.setBlockState(gen, ReeExampleBootstrap.generator.getDefaultState(), 3);
        if (w.getTileEntity(gen) instanceof TileReeGenerator g) {
            g.setCurrentType(CurrentType.DC);
            g.setVoltage(volts);
            g.setOutputResistance(rOut);
        }
        long plus = CircuitAssembler.cellKey(gen.toLong(), 8, 10, 0), minus = CircuitAssembler.cellKey(gen.toLong(), 8, 5, 0);
        double[] pp = WireSpan.centre(plus), pm = WireSpan.centre(minus);
        double gx = gen.getX(), gy = gen.getY(), gz = gen.getZ();
        double[] p1 = {gx + 0.35, gy + 1.15, gz - 0.08}, p2 = {gx - 0.2, gy + height, gz + 1.7};
        double[] p3 = {gx + 1.2, gy + height, gz + 1.7}, p4 = {gx + 0.65, gy + 1.15, gz - 0.08};
        long k1 = free(w), k2 = free(w), k3 = free(w), k4 = free(w);
        span(w, plus, pp, k1, p1, m, bare, 0);
        span(w, k1, p1, k2, p2, m, bare, 0.02);
        span(w, k2, p2, k3, p3, m, bare, 0.03);
        span(w, k3, p3, k4, p4, m, bare, 0.02);
        span(w, k4, p4, minus, pm, m, bare, 0);
    }

    // ------------------------------------------------------------------ video

    /** Real-time 30 fps capture of the framebuffer piped into ffmpeg (H.264 mp4). */
    private static final class Recorder {
        private static final double FPS = 30;
        private final Process proc;
        private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(90);
        private final Thread writer;
        private final int w, h;
        private final ByteBuffer buf;
        private double next = -1;
        private volatile boolean done;

        private Recorder(Process p, int w, int h) {
            this.proc = p;
            this.w = w;
            this.h = h;
            this.buf = BufferUtils.createByteBuffer(w * h * 4);
            writer = new Thread(() -> {
                try (OutputStream os = proc.getOutputStream()) {
                    while (!done || !queue.isEmpty()) {
                        byte[] f = queue.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                        if (f != null) os.write(f);
                    }
                } catch (Exception e) {
                    HaevModule.LOGGER.error("[ReeShots] ffmpeg pipe", e);
                }
            }, "ree-recorder");
            writer.start();
        }

        static Recorder start(String ffmpeg, File out, int w, int h) {
            try {
                ProcessBuilder pb = new ProcessBuilder(ffmpeg, "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
                        "-s", w + "x" + h, "-r", String.valueOf((int) FPS), "-i", "-", "-vf", "vflip,scale=trunc(iw/2)*2:trunc(ih/2)*2",
                        "-c:v", "libx264", "-preset", "medium", "-crf", "19", "-pix_fmt", "yuv420p", out.getAbsolutePath());
                pb.redirectErrorStream(true);
                pb.redirectOutput(new File(out.getAbsolutePath() + ".log"));
                return new Recorder(pb.start(), w, h);
            } catch (Exception e) {
                HaevModule.LOGGER.error("[ReeShots] can't start ffmpeg", e);
                return null;
            }
        }

        void frame(Minecraft mc, double t) {
            if (next < 0) next = t;
            if (t < next) return;
            buf.clear();
            mc.getFramebuffer().bindFramebuffer(false);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            byte[] f = new byte[w * h * 4];
            buf.get(f);
            while (next <= t) {
                queue.offer(f);
                next += 1 / FPS;
            }
        }

        void finish() {
            done = true;
            try {
                writer.join(30_000);
                proc.waitFor(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
