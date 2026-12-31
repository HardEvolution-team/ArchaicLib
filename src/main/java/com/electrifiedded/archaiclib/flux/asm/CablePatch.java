package com.electrifiedded.archaiclib.flux.asm;

import org.objectweb.asm.tree.*;

import java.util.Set;

import static org.objectweb.asm.Opcodes.*;

/** Turns the IC2 cable into a {@code FluxCable} and shows cable connections to blocks outside the grid. */
final class CablePatch {
    private static final String CABLE = "ic2/core/block/wiring/TileEntityCable";
    private static final String API = "com/electrifiedded/archaiclib/flux/api/";
    private static final String CORE = "com/electrifiedded/archaiclib/flux/core/";
    private static final String RF = "cofh/redstoneflux/api/";
    private static final String OLD_RF = "cofh/api/energy/";

    /** IC2 WTH draws its own cables, and only towards tiles that are grid nodes themselves. IC2's machines are not. */
    private static final Set<String> ADDON_BLOCKS = Set.of("com/ded/icwth/blocks/cable/BlockTierCable",
            "com/ded/icwth/blocks/quantum/BlockQuantumCable");
    private static final String SHOWS = "Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/EnumFacing;)Z";

    static boolean target(String name) {
        return CABLE.equals(name) || ADDON_BLOCKS.contains(name) || name.equals(RF + "IEnergyReceiver") || name.equals(OLD_RF + "IEnergyReceiver")
                || name.equals(RF + "IEnergyConnection") || name.equals(OLD_RF + "IEnergyConnection");
    }

    static boolean apply(ClassNode cls) {
        if (CABLE.equals(cls.name)) {
            cls.interfaces.add(CORE + "FluxCable");
            MethodNode mask = new MethodNode(ACC_PUBLIC, "uf$connections", "()I", null, null);
            mask.instructions.add(new VarInsnNode(ALOAD, 0));
            mask.instructions.add(new FieldInsnNode(GETFIELD, CABLE, "connectivity", "B"));
            mask.instructions.add(new InsnNode(IRETURN));
            cls.methods.add(mask);
            MethodNode refresh = new MethodNode(ACC_PUBLIC, "uf$refresh", "()V", null, null);
            refresh.instructions.add(new VarInsnNode(ALOAD, 0));
            refresh.instructions.add(new MethodInsnNode(INVOKESPECIAL, CABLE, "updateConnectivity", "()V", false));
            refresh.instructions.add(new InsnNode(RETURN));
            cls.methods.add(refresh);
            for (String rf : new String[]{RF, OLD_RF}) {
                if (CablePatch.class.getClassLoader().getResource(rf + "IEnergyReceiver.class") != null)
                    cls.interfaces.add(rf + "IEnergyReceiver");
            }
            extendMask(cls);
        } else if (ADDON_BLOCKS.contains(cls.name)) {
            return showNeighbours(cls);
        } else {
            // Share the existing sided RF methods without linking CoFH on FE-only clients.
            cls.interfaces.add(API + (cls.name.endsWith("Receiver") ? "RfConnection$Receiver" : "RfConnection"));
        }
        return true;
    }

    private static boolean showNeighbours(ClassNode cls) {
        for (MethodNode m : cls.methods) {
            if (!m.name.equals("connectsTo") || !m.desc.equals("(" + SHOWS) || (m.access & ACC_STATIC) != 0) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (n.getOpcode() != IRETURN) continue;
                InsnList code = new InsnList();
                for (int arg = 1; arg <= 3; arg++) code.add(new VarInsnNode(ALOAD, arg));
                code.add(new MethodInsnNode(INVOKESTATIC, CORE + "CableNetwork", "shows", "(Z" + SHOWS, false));
                m.instructions.insertBefore(n, code);
            }
            return true;
        }
        throw new IllegalStateException("Unsupported addon cable: " + cls.name);
    }

    private static void extendMask(ClassNode cls) {
        // Extend the computed mask BEFORE IC2 compares and syncs it to the client.
        for (MethodNode m : cls.methods) {
            if (!m.name.equals("updateConnectivity") || !m.desc.equals("()V")) continue;
            for (AbstractInsnNode n : m.instructions) {
                if (!(n instanceof FieldInsnNode f) || f.getOpcode() != GETFIELD || !f.name.equals("connectivity")) continue;
                if (!(f.getNext() instanceof VarInsnNode mask) || mask.getOpcode() != ILOAD) continue;
                InsnList code = new InsnList();
                code.add(new VarInsnNode(ALOAD, 0));
                code.add(new VarInsnNode(ILOAD, mask.var));
                code.add(new MethodInsnNode(INVOKESTATIC, CORE + "CableNetwork", "connections", "(L" + CABLE + ";I)I", false));
                code.add(new VarInsnNode(ISTORE, mask.var));
                m.instructions.insert(f, code);
                return;
            }
        }
        throw new IllegalStateException("Unsupported IC2 cable connectivity layout");
    }
}
