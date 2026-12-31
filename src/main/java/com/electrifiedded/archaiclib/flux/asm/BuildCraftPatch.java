package com.electrifiedded.archaiclib.flux.asm;

import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** Lets BuildCraft's power pipes connect to every energy block and ask it how much it wants. */
final class BuildCraftPatch {
    private static final String HOOKS = "com/electrifiedded/archaiclib/flux/compat/buildcraft/BCPipes";
    static final String MJ_PIPE = "buildcraft/transport/pipe/flow/PipeFlowPower";
    static final String RF_PIPE = "buildcraft/transport/pipe/flow/PipeFlowRedstoneFlux";
    static final String CONVERTOR = "buildcraft/api/mj/MjToRfAutoConvertor";
    private static final String FE = "net/minecraftforge/energy/IEnergyStorage";
    private static final String TILE_CHECK = "(Lnet/minecraft/util/EnumFacing;Lnet/minecraft/tileentity/TileEntity;)Z";

    static boolean target(String name) { return name.equals(MJ_PIPE) || name.equals(RF_PIPE) || name.equals(CONVERTOR); }

    static boolean apply(ClassNode cls) {
        boolean changed = false;
        for (MethodNode m : cls.methods) {
            switch (cls.name) {
                case MJ_PIPE -> { if (m.name.equals("canConnect") && m.desc.equals(TILE_CHECK)) changed |= connect(m); }
                case RF_PIPE -> {
                    if (m.name.equals("onTick")) changed |= demand(m);
                    if (m.name.equals("getCapability")) changed |= showPlainPipes(cls, m);
                }
                default -> { if (m.name.equals("implGetPowerRequested")) changed |= convertorDemand(cls, m); }
            }
        }
        if (!changed) throw new IllegalStateException("Unsupported BuildCraft power pipe: " + cls.name);
        return true;
    }

    private static boolean connect(MethodNode m) {
        boolean found = false;
        for (AbstractInsnNode n : m.instructions.toArray()) {
            if (n.getOpcode() != IRETURN) continue;
            InsnList code = new InsnList();
            code.add(new VarInsnNode(ALOAD, 1));
            code.add(new VarInsnNode(ALOAD, 2));
            code.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "connects", "(Z" + TILE_CHECK.substring(1), false));
            m.instructions.insertBefore(n, code);
            found = true;
        }
        return found;
    }

    /** {@code max - stored} becomes {@code demand - 0}. */
    private static boolean demand(MethodNode m) {
        boolean found = false;
        for (AbstractInsnNode n : m.instructions.toArray()) {
            if (!(n instanceof MethodInsnNode call) || !call.owner.equals(FE)) continue;
            if (call.name.equals("getMaxEnergyStored")) {
                m.instructions.set(call, new MethodInsnNode(INVOKESTATIC, HOOKS, "demand", "(L" + FE + ";)I", false));
                found = true;
            } else if (call.name.equals("getEnergyStored")) {
                m.instructions.insertBefore(call, new InsnNode(POP));
                m.instructions.set(call, new InsnNode(ICONST_0));
            }
        }
        return found;
    }

    /** Only wooden pipes had an FE side, so FE cables did not connect to the others. Theirs still accepts nothing. */
    private static boolean showPlainPipes(ClassNode cls, MethodNode m) {
        boolean found = false;
        for (AbstractInsnNode n : m.instructions.toArray()) {
            if (!(n instanceof FieldInsnNode f) || f.getOpcode() != GETFIELD || !f.owner.equals(cls.name) || !f.name.equals("isReceiver")) continue;
            m.instructions.insertBefore(f, new InsnNode(POP));
            m.instructions.set(f, new InsnNode(ICONST_1));
            found = true;
        }
        return found;
    }

    private static boolean convertorDemand(ClassNode cls, MethodNode m) {
        m.instructions.clear();
        m.tryCatchBlocks.clear();
        if (m.localVariables != null) m.localVariables.clear();
        m.instructions.add(new VarInsnNode(ALOAD, 0));
        m.instructions.add(new FieldInsnNode(GETFIELD, cls.name, "rf", "L" + FE + ";"));
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "demand", "(L" + FE + ";)I", false));
        m.instructions.add(new InsnNode(I2L));
        m.instructions.add(new LdcInsnNode(1_000_000L)); // micro-MJ
        m.instructions.add(new InsnNode(LMUL));
        m.instructions.add(new InsnNode(LRETURN));
        return true;
    }
}
