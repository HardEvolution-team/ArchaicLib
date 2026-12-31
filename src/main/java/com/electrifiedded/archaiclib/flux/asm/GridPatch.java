package com.electrifiedded.archaiclib.flux.asm;

import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** Hooks in IC2's energy net: serve non-IC2 neighbours before each transfer, and drop tier damage in FE mode. */
final class GridPatch {
    private static final String CORE = "com/electrifiedded/archaiclib/flux/core/";
    static final String NET = "ic2/core/energy/grid/EnergyNetLocal";
    static final String TILE = "ic2/core/energy/grid/Tile";
    static final String LEG = "ic2/core/energy/leg/EnergyCalculatorLeg";
    private static final String BUDGET = CORE + "SourceBudget";

    static boolean target(String name) { return name.equals(NET) || name.equals(TILE) || name.equals(LEG); }

    static boolean apply(ClassNode cls) {
        boolean done = switch (cls.name) {
            case NET -> pushBeforeTransfer(cls);
            case TILE -> budget(cls);
            case LEG -> cableEffects(cls);
            default -> throw new IllegalArgumentException(cls.name);
        };
        if (!done) throw new IllegalStateException("Unsupported IC2 grid: " + cls.name);
        return true;
    }

    // The transfer may run on worker threads. This is the last moment that is surely on the server thread.
    private static boolean pushBeforeTransfer(ClassNode cls) {
        boolean found = false;
        for (MethodNode m : cls.methods) {
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (!(n instanceof MethodInsnNode call) || !call.name.equals("startTransferCalc")) continue;
                InsnList code = new InsnList();
                code.add(new VarInsnNode(ALOAD, 0));
                code.add(new MethodInsnNode(INVOKESTATIC, CORE + "IC2Output", "push", "(L" + NET + ";)V", false));
                m.instructions.insertBefore(call, code);
                found = true;
            }
        }
        return found;
    }

    private static boolean budget(ClassNode cls) {
        cls.interfaces.add(BUDGET + "$Holder");
        cls.visitField(ACC_PRIVATE | ACC_SYNTHETIC, "uf$budget", "L" + BUDGET + ";", null, null);
        MethodVisitor mv = cls.visitMethod(ACC_PUBLIC, "uf$budget", "()L" + BUDGET + ";", null, null);
        Label ready = new Label();
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, cls.name, "uf$budget", "L" + BUDGET + ";");
        mv.visitJumpInsn(IFNONNULL, ready);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitTypeInsn(NEW, BUDGET);
        mv.visitInsn(DUP);
        mv.visitMethodInsn(INVOKESPECIAL, BUDGET, "<init>", "()V", false);
        mv.visitFieldInsn(PUTFIELD, cls.name, "uf$budget", "L" + BUDGET + ";");
        mv.visitLabel(ready);
        mv.visitFrame(F_SAME, 0, null, 0, null);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, cls.name, "uf$budget", "L" + BUDGET + ";");
        mv.visitInsn(ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        for (MethodNode m : cls.methods) {
            if (!m.name.equals("setSourceData") || !m.desc.equals("(DI)V")) continue;
            InsnList code = new InsnList();
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new MethodInsnNode(INVOKEVIRTUAL, cls.name, "uf$budget", "()L" + BUDGET + ";", false));
            code.add(new VarInsnNode(DLOAD, 1));
            code.add(new MethodInsnNode(INVOKEVIRTUAL, BUDGET, "clip", "(D)D", false));
            code.add(new VarInsnNode(DSTORE, 1));
            m.instructions.insert(code);
            return true;
        }
        return false;
    }

    // Melting cables, shocks and exploding sinks all hang on the first setting this method reads.
    private static boolean cableEffects(ClassNode cls) {
        for (MethodNode m : cls.methods) {
            if (!m.name.equals("applyCableEffects")) continue;
            for (AbstractInsnNode n : m.instructions) {
                if (!(n instanceof MethodInsnNode call) || !call.name.equals("getBool") || !call.desc.equals("()Z")) continue;
                m.instructions.insert(call, new MethodInsnNode(INVOKESTATIC, CORE + "FluxRules", "cableEffects", "(Z)Z", false));
                return true;
            }
        }
        return false;
    }
}
