package com.electrifiedded.archaiclib.flux.asm;

import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** Lets {@code FluxRules} answer where GregTech compares voltages, so FE mode has no explosions or burnt cables. */
final class GregTechPatch {
    private static final String RULES = "com/electrifiedded/archaiclib/flux/core/FluxRules";
    private static final String CABLE = "gregtech/common/pipelike/cable/tile/TileEntityCable";
    private static final String NET = "gregtech/common/pipelike/cable/net/EnergyNetHandler";

    static boolean target(String name) {
        return name.equals(CABLE) || name.equals(NET) || name.startsWith("gregtech/api/capability/impl/EnergyContainer")
                || name.startsWith("gregtech/common/metatileentities/converter/ConverterTrait");
    }

    static boolean apply(ClassNode cls) {
        boolean changed = false;
        for (MethodNode m : cls.methods) {
            if (cls.name.equals(CABLE) && m.name.equals("applyHeat") && m.desc.equals("(I)V")) {
                InsnList code = new InsnList();
                code.add(new VarInsnNode(ILOAD, 1));
                code.add(new MethodInsnNode(INVOKESTATIC, RULES, "cableHeat", "(I)I", false));
                code.add(new VarInsnNode(ISTORE, 1));
                m.instructions.insert(code);
                changed = true;
            }
            if (!m.name.equals("acceptEnergyFromNetwork")) continue;
            String limit = cls.name.equals(NET) ? "getMaxVoltage" : "getInputVoltage";
            if (!cls.name.equals(NET) && !explodes(m)) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (!(n instanceof MethodInsnNode call) || !call.name.equals(limit) || !call.desc.equals("()J")) continue;
                m.instructions.insert(call, new MethodInsnNode(INVOKESTATIC, RULES, "maxVoltage", "(J)J", false));
                changed = true;
            }
        }
        return changed;
    }

    private static boolean explodes(MethodNode m) {
        for (AbstractInsnNode n : m.instructions)
            if (n instanceof MethodInsnNode call && call.name.equals("doExplosion")) return true;
        return false;
    }
}
