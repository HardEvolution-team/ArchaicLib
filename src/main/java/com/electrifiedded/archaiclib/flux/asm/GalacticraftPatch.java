package com.electrifiedded.archaiclib.flux.asm;

import org.objectweb.asm.tree.*;

import java.util.Set;

import static org.objectweb.asm.Opcodes.*;

/**
 * Galacticraft 4 mixes up "simulate" and "do it" at three doors for other mods: energy accepted from
 * Mekanism, and energy taken out over FE and RF. A simulated call moved energy and the real one did not.
 * Its wires also refuse the cables of other mods; see {@code GCWires}.
 */
final class GalacticraftPatch {
    private static final String TILES = "micdoodle8/mods/galacticraft/core/energy/tile/";
    private static final String SINK = TILES + "TileBaseUniversalElectrical";
    private static final String SOURCE = TILES + "TileBaseUniversalElectricalSource";
    static final String WIRE = TILES + "TileBaseUniversalConductor";
    static final String UTIL = "micdoodle8/mods/galacticraft/core/energy/EnergyUtil";
    private static final Set<String> TARGETS = Set.of(SINK, SOURCE, SOURCE + "$ForgeEmitter", WIRE, UTIL);
    private static final String HOOKS = "com/electrifiedded/archaiclib/flux/compat/galacticraft/GCWires";
    private static final String TILE = "Lnet/minecraft/tileentity/TileEntity;";
    private static final String SIDE = "Lnet/minecraft/util/EnumFacing;";

    static boolean target(String name) { return TARGETS.contains(name); }

    static boolean apply(ClassNode cls) {
        if (cls.name.equals(WIRE)) return wire(cls);
        if (cls.name.equals(UTIL)) return util(cls);
        boolean changed = false;
        for (MethodNode m : cls.methods) {
            boolean accept = cls.name.equals(SINK) && m.name.equals("acceptEnergy") && m.desc.endsWith("DZ)D");
            boolean extract = !cls.name.equals(SINK) && m.name.equals("extractEnergy") && m.desc.endsWith("IZ)I");
            if (!accept && !extract) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (!(n instanceof MethodInsnNode call)) continue;
                // receiveElectricity takes doReceive but is handed simulate as is.
                boolean wrong = accept && call.name.equals("receiveElectricity") && !negated(call)
                        // extractEnergyGC takes simulate but is handed !simulate.
                        || extract && call.name.equals("extractEnergyGC") && call.desc.equals("(FZ)F") && negated(call);
                if (!wrong) continue;
                m.instructions.insertBefore(call, new InsnNode(ICONST_1));
                m.instructions.insertBefore(call, new InsnNode(IXOR));
                changed = true;
            }
        }
        return changed;
    }

    private static boolean wire(ClassNode cls) {
        boolean changed = false;
        for (MethodNode m : cls.methods) {
            // Not acceptsEnergyFrom: cables are served by CableNetwork, as a wire may not be asked from IC2's worker threads.
            boolean sides = Set.of("hasCapability", "getCapability", "canConnectEnergy").contains(m.name);
            boolean mj = m.name.equals("receivePower") && m.desc.equals("(JZ)J");
            boolean ic2 = m.name.equals("injectEnergy");
            if (!sides && !mj && !ic2) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (sides && n instanceof MethodInsnNode call && call.owner.equals("java/lang/Class") && call.name.equals("isInstance")) {
                    m.instructions.set(call, new MethodInsnNode(INVOKESTATIC, HOOKS, "notForeign", "(Ljava/lang/Class;Ljava/lang/Object;)Z", false));
                    changed = true;
                } else if (m.name.equals("getCapability") && n.getOpcode() == ARETURN) {
                    InsnList code = new InsnList();
                    for (int arg = 0; arg < 3; arg++) code.add(new VarInsnNode(ALOAD, arg));
                    code.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "face", "(Ljava/lang/Object;" + TILE
                            + "Lnet/minecraftforge/common/capabilities/Capability;" + SIDE + ")Ljava/lang/Object;", false));
                    m.instructions.insertBefore(n, code);
                    changed = true;
                } else if (ic2 && n instanceof MethodInsnNode call && call.name.equals("getTileEntityOnSide")) {
                    m.instructions.insertBefore(call, new MethodInsnNode(INVOKESTATIC, HOOKS, "sender", "(" + SIDE + ")" + SIDE, false));
                    changed = true;
                } else if (mj && n.getOpcode() == F2L) {
                    InsnList code = new InsnList();
                    code.add(new VarInsnNode(LLOAD, 1));
                    code.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "leftover", "(JJ)J", false));
                    m.instructions.insert(n, code);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static boolean util(ClassNode cls) {
        boolean changed = false;
        for (MethodNode m : cls.methods) {
            for (AbstractInsnNode n : m.instructions.toArray()) {
                InsnList code = new InsnList();
                if (m.name.equals("getAdjacentPowerConnections") && n.getOpcode() == ARETURN) {
                    code.add(new VarInsnNode(ALOAD, 0));
                    code.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "connections", "([" + TILE + TILE + ")[" + TILE, false));
                } else if (m.name.equals("setAdjacentPowerConnections") && n.getOpcode() == RETURN) {
                    for (int arg = 0; arg < 3; arg++) code.add(new VarInsnNode(ALOAD, arg));
                    code.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "addCables", "(" + TILE + "Ljava/util/List;Ljava/util/List;)V", false));
                } else if (m.name.equals("otherModsEnergyTransfer") && n.getOpcode() == FRETURN) {
                    code.add(new VarInsnNode(ALOAD, 0));
                    code.add(new VarInsnNode(ALOAD, 1));
                    code.add(new VarInsnNode(FLOAD, 2));
                    code.add(new VarInsnNode(ILOAD, 3));
                    code.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "transfer", "(F" + TILE + SIDE + "FZ)F", false));
                } else continue;
                m.instructions.insertBefore(n, code);
                changed = true;
            }
        }
        return changed;
    }

    /** javac compiles {@code !flag} as a last argument to a branch that ends in ICONST_0. */
    private static boolean negated(AbstractInsnNode call) {
        AbstractInsnNode last = call.getPrevious();
        while (last != null && last.getOpcode() < 0) last = last.getPrevious();
        return last != null && last.getOpcode() == ICONST_0;
    }
}
