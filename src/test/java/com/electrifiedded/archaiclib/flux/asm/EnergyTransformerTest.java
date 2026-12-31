package com.electrifiedded.archaiclib.flux.asm;

import com.electrifiedded.archaiclib.flux.api.*;
import com.electrifiedded.archaiclib.flux.core.FluxConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import java.io.IOException;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EnergyTransformerTest extends ClassLoader {
    private final EnergyTransformer transformer = new EnergyTransformer();

    EnergyTransformerTest() { super(EnergyTransformerTest.class.getClassLoader()); }

    @AfterEach void defaultMode() { FluxConfig.mode = FluxMode.FE; }

    private byte[] original(String name) throws IOException {
        try (var in = getResourceAsStream(name.replace('.', '/') + ".class")) {
            assertNotNull(in, name);
            return in.readAllBytes();
        }
    }

    private byte[] patch(String name) throws IOException { return transformer.transform(name, name, original(name)); }

    private ClassNode tree(String name) throws IOException {
        ClassNode cls = new ClassNode();
        new ClassReader(patch(name)).accept(cls, 0);
        return cls;
    }

    private Class<?> loadPatched(String name) throws IOException {
        byte[] bytes = patch(name);
        return defineClass(name, bytes, 0, bytes.length);
    }

    /** Calls to {@code name} in the methods called {@code in}. */
    private static long calls(ClassNode cls, String in, String name) {
        return cls.methods.stream().filter(m -> m.name.equals(in)).flatMap(m -> List.of(m.instructions.toArray()).stream())
                .filter(n -> n instanceof MethodInsnNode c && c.name.equals(name)).count();
    }

    @Test void targetJarsMatch() throws Exception {
        for (String name : List.of("ic2.core.block.comp.Energy", "gregtech.api.capability.impl.EnergyContainerHandler",
                "mekanism.common.tile.prefab.TileEntityElectricBlock", "com.hbm.tileentity.machine.TileEntityMachineBattery")) {
            assertTrue(List.of(new ClassReader(patch(name)).getInterfaces()).contains("com/electrifiedded/archaiclib/flux/api/FluxOwner"), name);
        }
    }

    @Test void gridServesNeighboursBeforeEveryTransfer() throws Exception {
        ClassNode net = tree(GridPatch.NET.replace('/', '.'));
        int transfers = 0;
        for (MethodNode m : net.methods) for (AbstractInsnNode n : m.instructions) {
            if (!(n instanceof MethodInsnNode c) || !c.name.equals("startTransferCalc")) continue;
            transfers++;
            assertEquals("push", ((MethodInsnNode) n.getPrevious()).name, m.name);
        }
        assertEquals(2, transfers);
        ClassNode tile = tree(GridPatch.TILE.replace('/', '.'));
        assertTrue(tile.interfaces.contains("com/electrifiedded/archaiclib/flux/core/SourceBudget$Holder"));
        assertEquals(1, calls(tile, "setSourceData", "clip"));
        assertEquals(1, calls(tree(GridPatch.LEG.replace('/', '.')), "applyCableEffects", "cableEffects"));
    }

    @Test void gregTechAsksTheModeAboutVoltage() throws Exception {
        assertEquals(1, calls(tree("gregtech.api.capability.impl.EnergyContainerHandler"), "acceptEnergyFromNetwork", "maxVoltage"));
        assertEquals(1, calls(tree("gregtech.api.capability.impl.EnergyContainerBatteryBuffer"), "acceptEnergyFromNetwork", "maxVoltage"));
        assertEquals(3, calls(tree("gregtech.common.pipelike.cable.net.EnergyNetHandler"), "acceptEnergyFromNetwork", "maxVoltage"));
        assertEquals(1, calls(tree("gregtech.common.pipelike.cable.tile.TileEntityCable"), "applyHeat", "cableHeat"));
    }

    @Test void galacticraftSimulateFlagsAreFixed() throws Exception {
        String tiles = "micdoodle8.mods.galacticraft.core.energy.tile.TileBaseUniversalElectrical";
        for (String[] c : new String[][]{{tiles, "acceptEnergy", "receiveElectricity"}, {tiles + "Source", "extractEnergy", "extractEnergyGC"},
                {tiles + "Source$ForgeEmitter", "extractEnergy", "extractEnergyGC"}}) {
            MethodNode m = tree(c[0]).methods.stream().filter(x -> x.name.equals(c[1]) && x.desc.contains("Z)")).findFirst().orElseThrow();
            int fixed = 0;
            for (AbstractInsnNode n : m.instructions)
                if (n instanceof MethodInsnNode call && call.name.equals(c[2]) && n.getPrevious().getOpcode() == Opcodes.IXOR) fixed++;
            assertEquals(1, fixed, c[0]);
        }
    }

    @Test void oneMinecraftJouleIsOneUnit() throws Exception {
        for (String name : List.of("buildcraft.api.mj.MjToRfAutoConvertor", "buildcraft.energy.tile.TileDynamoMJ", "buildcraft.energy.tile.TileEngineRF",
                "buildcraft.transport.pipe.flow.PipeFlowPower", "buildcraft.lib.engine.TileEngineBase_BC8")) {
            for (MethodNode m : tree(name).methods) for (AbstractInsnNode n : m.instructions) {
                assertFalse(n instanceof FieldInsnNode f && f.name.equals("mjPerRf"), name);
                assertFalse(n instanceof MethodInsnNode c && c.name.equals("isRfAutoConversionEnabled"), name);
            }
        }
    }

    @Test void galacticraftWiresAcceptForeignCables() throws Exception {
        ClassNode wire = tree(GalacticraftPatch.WIRE.replace('/', '.'));
        assertEquals(1, calls(wire, "receivePower", "leftover"));
        assertEquals(1, calls(wire, "injectEnergy", "sender"));
        assertTrue(calls(wire, "getCapability", "face") > 0);
        assertEquals(0, calls(wire, "getCapability", "isInstance") + calls(wire, "hasCapability", "isInstance"));
        assertEquals(1, calls(wire, "acceptsEnergyFrom", "isInstance"));
        ClassNode util = tree(GalacticraftPatch.UTIL.replace('/', '.'));
        assertEquals(1, calls(util, "getAdjacentPowerConnections", "connections"));
        assertEquals(1, calls(util, "setAdjacentPowerConnections", "addCables"));
        assertTrue(calls(util, "otherModsEnergyTransfer", "transfer") > 0);
    }

    @Test void galacticraftCountsMicroJoules() throws Exception {
        for (String name : List.of(GalacticraftPatch.UTIL, "micdoodle8/mods/galacticraft/core/energy/grid/EnergyNetwork")) {
            int micro = 0;
            for (MethodNode m : tree(name.replace('/', '.')).methods) for (AbstractInsnNode n : m.instructions) {
                assertFalse(n instanceof FieldInsnNode f && f.name.equals("TO_BC_RATIO"), name);
                if (n instanceof LdcInsnNode c && c.cst.equals(1e6f)) micro++;
            }
            assertTrue(micro > 0, name);
        }
    }

    @Test void pipesConnectToForgeEnergy() throws Exception {
        assertTrue(calls(tree(BuildCraftPatch.MJ_PIPE.replace('/', '.')), "canConnect", "connects") > 0);
        ClassNode rf = tree(BuildCraftPatch.RF_PIPE.replace('/', '.'));
        assertEquals(1, calls(rf, "onTick", "demand"));
        assertEquals(0, calls(rf, "onTick", "getEnergyStored"));
        assertEquals(1, calls(tree(BuildCraftPatch.CONVERTOR.replace('/', '.')), "implGetPowerRequested", "demand"));
    }

    @Test void cableRefreshesItsMask() throws Exception {
        assertEquals(1, calls(tree("ic2.core.block.wiring.TileEntityCable"), "uf$refresh", "updateConnectivity"));
    }

    @Test void unknownVersionStillLoads() {
        ClassWriter w = new ClassWriter(0);
        w.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, GridPatch.TILE, null, "java/lang/Object", null);
        w.visitEnd();
        byte[] foreign = w.toByteArray();
        assertSame(foreign, transformer.transform("x", "ic2.core.energy.grid.Tile", foreign));
    }

    @Test void transferBetweenPatchedComponents() throws Exception {
        Class<?> gc = loadPatched("micdoodle8.mods.galacticraft.core.energy.tile.EnergyStorage");
        Class<?> bc = loadPatched("buildcraft.api.mj.MjBattery");
        FluxOwner source = (FluxOwner) gc.getConstructor(float.class).newInstance(20f);
        FluxOwner sink = (FluxOwner) bc.getConstructor(long.class).newInstance(3_500_000L);
        gc.getMethod("setEnergyStored", float.class).invoke(source, 10.25f);
        assertEquals(3_500_000L, FluxUtil.transfer(source.uf$flux(), sink.uf$flux(), Long.MAX_VALUE));
        assertEquals(6.75f, gc.getMethod("getEnergyStoredGC").invoke(source));
        assertEquals(3_500_000L, bc.getMethod("extractAll").invoke(sink));
        assertEquals(0, sink.uf$flux().getStored());
    }

    @Test void readingCapacityKeepsAnOverfilledBattery() throws Exception {
        Class<?> bc = loadPatched("buildcraft.api.mj.MjBattery");
        FluxOwner battery = (FluxOwner) bc.getConstructor(long.class).newInstance(1_000_000L);
        bc.getMethod("addPower", long.class, boolean.class).invoke(battery, 5_000_000L, false);
        assertEquals(0, battery.uf$flux().receiveFlux(1, false));
        assertEquals(5_000_000L, bc.getMethod("extractAll").invoke(battery));
    }

    @Test void forgeAndFluxShareThePatchedBattery() throws Exception {
        Class<?> bc = loadPatched("buildcraft.api.mj.MjBattery");
        FluxOwner battery = (FluxOwner) bc.getConstructor(long.class).newInstance(2_500_000L);
        net.minecraftforge.energy.IEnergyStorage fe = battery.uf$flux();
        assertEquals(2, fe.receiveEnergy(4, true));
        assertEquals(0, battery.uf$flux().getStored());
        assertEquals(2, fe.receiveEnergy(4, false));
        assertEquals(500_000L, battery.uf$flux().receiveFlux(900_000L, false));
        assertEquals(2, fe.extractEnergy(4, false));
        assertEquals(500_000L, bc.getMethod("extractAll").invoke(battery));
    }
}
