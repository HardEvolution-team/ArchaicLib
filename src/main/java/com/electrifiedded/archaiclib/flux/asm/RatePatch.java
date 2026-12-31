package com.electrifiedded.archaiclib.flux.asm;

import com.electrifiedded.archaiclib.flux.core.FluxSwitches;
import org.objectweb.asm.tree.*;
import java.util.Set;
import static org.objectweb.asm.Opcodes.*;

/** One unit is one HYEU in every mod: EU, FE, RF, Mekanism's J, Galacticraft's gJ and BuildCraft's MJ. */
final class RatePatch {
    static final String GT = "gregtech/api/capability/FeCompat";
    private static final String GC = "micdoodle8/mods/galacticraft/core/energy/EnergyConfigHandler";
    private static final Set<String> MEK = Set.of("FROM_RF", "TO_RF", "FROM_FORGE", "TO_FORGE",
            "FROM_IC2", "TO_IC2", "FROM_TESLA", "TO_TESLA");
    private static final Set<String> GC_UNITS = Set.of("RF_RATIO", "IC2_RATIO", "MEKANISM_RATIO", "BC3_RATIO",
            "TO_RF_RATIO", "TO_IC2_RATIO", "TO_MEKANISM_RATIO", "TO_RF_RATIOdisp",
            "TO_IC2_RATIOdisp", "TO_MEKANISM_RATIOdisp", "TO_BC_RATIOdisp");

    // These two convert to and from micro-MJ.
    private static final String GC_TO_MICRO = "TO_BC_RATIO", GC_FROM_MICRO = "BC8_INTERNAL_RATIO";

    private static final String MJ = "buildcraft/api/mj/";
    private static final String MJ_RATE = "mjPerRf", MJ_SWITCH = "isRfAutoConversionEnabled";

    static boolean candidate(String name) {
        return MEK.contains(name) || GC_UNITS.contains(name) || GC_TO_MICRO.equals(name) || GC_FROM_MICRO.equals(name) || MJ_RATE.equals(name) || MJ_SWITCH.equals(name);
    }

    /**
     * BuildCraft engines and power pipes feed FE blocks when its RF conversion is on, so it always is. The one
     * exception is the FE side it then puts on its own machines: that refuses any packet that does not fit
     * whole, and BCPort does the job instead.
     */
    private static boolean buildcraft(ClassNode cls, MethodNode m, AbstractInsnNode n) {
        if (n instanceof MethodInsnNode call && call.getOpcode() == INVOKESTATIC && call.owner.equals(MJ + "MjAPI") && call.name.equals(MJ_SWITCH)) {
            m.instructions.set(n, new InsnNode(cls.name.equals(MJ + "MjCapabilityHelper") ? ICONST_0 : ICONST_1));
            return true;
        }
        if (n instanceof FieldInsnNode f && f.getOpcode() == GETFIELD && f.owner.equals(MJ + "MjRfConversion") && f.name.equals(MJ_RATE)
                && !cls.name.equals(f.owner)) {
            m.instructions.insertBefore(n, new InsnNode(POP));
            m.instructions.set(n, new LdcInsnNode(1_000_000L)); // micro-MJ
            return true;
        }
        return false;
    }

    static boolean apply(ClassNode cls) {
        boolean changed = false;
        // The rate belongs to the mod that owns it, not to the class that reads it.
        boolean gregtech = FluxSwitches.covers(GT), galacticraft = FluxSwitches.covers(GC),
                mekanism = FluxSwitches.covers("mekanism/"), buildcraft = FluxSwitches.covers(MJ);
        for (MethodNode m : cls.methods) {
            if (gregtech && GT.equals(cls.name) && m.name.equals("ratio") && m.desc.equals("(Z)I")) {
                m.instructions.clear();
                m.tryCatchBlocks.clear();
                if (m.localVariables != null) m.localVariables.clear();
                m.instructions.add(new InsnNode(ICONST_1));
                m.instructions.add(new InsnNode(IRETURN));
                changed = true;
                continue;
            }
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (buildcraft && buildcraft(cls, m, n)) {
                    changed = true;
                    continue;
                }
                if (!(n instanceof FieldInsnNode f)) continue;
                if (galacticraft && f.getOpcode() == GETSTATIC && f.owner.equals(GC) && f.desc.equals("F") && GC_UNITS.contains(f.name)) {
                    m.instructions.set(f, new InsnNode(FCONST_1));
                    changed = true;
                } else if (galacticraft && f.getOpcode() == GETSTATIC && f.owner.equals(GC) && (f.name.equals(GC_TO_MICRO) || f.name.equals(GC_FROM_MICRO))) {
                    m.instructions.set(f, new LdcInsnNode(f.name.equals(GC_TO_MICRO) ? 1e6f : 1e-6f));
                    changed = true;
                } else if (mekanism && f.getOpcode() == GETFIELD && f.owner.equals("mekanism/common/config/GeneralConfig")
                        && MEK.contains(f.name) && f.getNext() instanceof MethodInsnNode call
                        && call.name.equals("val") && call.desc.equals("()D")) {
                    m.instructions.set(f, new InsnNode(POP));
                    m.instructions.set(call, new InsnNode(DCONST_1));
                    changed = true;
                }
            }
        }
        return changed;
    }
}
