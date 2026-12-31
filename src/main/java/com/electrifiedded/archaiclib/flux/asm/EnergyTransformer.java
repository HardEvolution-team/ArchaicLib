package com.electrifiedded.archaiclib.flux.asm;

import com.electrifiedded.archaiclib.flux.core.FluxSwitches;
import net.minecraft.launchwrapper.IClassTransformer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static org.objectweb.asm.Opcodes.*;

/** Replace charge fields and their callers before the JVM links the mod classes. */
public final class EnergyTransformer implements IClassTransformer {
    private static final Logger LOG = LogManager.getLogger("Unified Flux");
    private static final String API = "com/electrifiedded/archaiclib/flux/api/";
    private static final String OWNER = API + "FluxOwner";
    private static final String BUFFER = API + "FluxBuffer";
    private static final String B = "L" + BUFFER + ";";

    private record Slot(String owner, String field, String type, String capacity) {
        String suffix() { return owner.startsWith("buildcraft/") ? "Micro" : type; }
    }

    private static final List<Slot> SLOTS = Stream.of(
        new Slot("ic2/core/block/comp/Energy", "storage", "D", "capacity"),
        new Slot("gregtech/api/capability/impl/EnergyContainerHandler", "energyStored", "J", "maxCapacity"),
        new Slot("mekanism/common/tile/prefab/TileEntityElectricBlock", "electricityStored", "D", "maxEnergy"),
        new Slot("micdoodle8/mods/galacticraft/core/energy/tile/EnergyStorage", "energy", "F", "capacity"),
        new Slot("buildcraft/api/mj/MjBattery", "microJoules", "J", "capacity"),
        new Slot("buildcraft/lib/engine/TileEngineBase_BC8", "power", "J", "getMaxPower()")
    ).filter(s -> FluxSwitches.covers(s.owner)).toList();

    private final Map<String, Boolean> inherited = new ConcurrentHashMap<>();
    private final Map<String, Optional<Slot>> hbm = new ConcurrentHashMap<>();

    // NTM has many independent stores. Only replace a field returned directly by getPower().
    private Optional<Slot> hbmSlot(String name, ClassNode current) {
        if (name == null || !name.startsWith("com/hbm/tileentity/") || !FluxSwitches.covers(name)) return Optional.empty();
        Optional<Slot> cached = hbm.get(name);
        if (cached != null) return cached;
        ClassNode cls = current;
        if (!name.equals(current.name)) {
            try (InputStream in = getClass().getClassLoader().getResourceAsStream(name + ".class")) {
                if (in == null) return Optional.empty();
                cls = new ClassNode();
                new ClassReader(in).accept(cls, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot inspect " + name, e);
            }
        }
        Optional<Slot> result = hbmSlot(cls.superName, current);
        if (result.isPresent()) {
            String field = result.get().field;
            if (cls.fields.stream().anyMatch(f -> f.name.equals(field) && f.desc.equals("J"))) result = Optional.empty();
        } else if (cls.methods.stream().anyMatch(m -> m.name.equals("getMaxPower") && m.desc.equals("()J"))) {
            for (MethodNode m : cls.methods) {
                if (!m.name.equals("getPower") || !m.desc.equals("()J")) continue;
                FieldInsnNode field = null;
                int count = 0;
                for (AbstractInsnNode n : m.instructions) {
                    if (n.getOpcode() >= 0) count++;
                    if (n instanceof FieldInsnNode f && f.getOpcode() == GETFIELD && f.desc.equals("J") && f.owner.equals(name)) field = f;
                }
                if (count != 3 || field == null) continue;
                for (FieldNode f : cls.fields) {
                    if (f.name.equals(field.name) && f.desc.equals("J") && (f.access & (ACC_STATIC | ACC_FINAL)) == 0)
                        result = Optional.of(new Slot(name, field.name, "J", "getMaxPower()"));
                }
            }
        }
        hbm.put(name, result);
        return result;
    }

    // javac may use a subclass as the symbolic field owner. Stop at a shadowing declaration.
    private boolean matches(String name, Slot slot) {
        if (slot.owner.equals(name)) return true;
        if (name == null || name.startsWith("java/") || name.startsWith("net/minecraft/")) return false;
        String key = name + ':' + slot.owner + ':' + slot.field;
        Boolean known = inherited.get(key);
        if (known != null) return known;
        boolean found = false;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(name + ".class")) {
            if (in != null) {
                ClassNode cls = new ClassNode();
                new ClassReader(in).accept(cls, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                found = cls.fields.stream().noneMatch(f -> f.name.equals(slot.field) && f.desc.equals(slot.type))
                        && matches(cls.superName, slot);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot resolve " + key, e);
        }
        inherited.put(key, found);
        return found;
    }

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || transformedName == null || transformedName.startsWith("com.electrifiedded.archaiclib.flux.")) return bytes;
        try {
            return patch(bytes);
        } catch (RuntimeException e) {
            // A class we cannot patch must still load: the mod then keeps its own behaviour there.
            LOG.error("Could not patch {}. Its energy will not be unified.", transformedName, e);
            return bytes;
        }
    }

    private static boolean known(String name) {
        return CablePatch.target(name) || GridPatch.target(name) || GregTechPatch.target(name) || GalacticraftPatch.target(name)
                || BuildCraftPatch.target(name) || RatePatch.GT.equals(name) || SLOTS.stream().anyMatch(s -> s.owner.equals(name));
    }

    /** Looks for relevant member names in the constant pool, to skip building a tree for most classes. */
    private static boolean mentions(ClassReader reader) {
        char[] chars = new char[reader.getMaxStringLength()];
        for (int i = 1; i < reader.getItemCount(); i++) {
            int offset = reader.getItem(i);
            if (offset == 0) continue;
            int tag = reader.readByte(offset - 1);
            if (tag != 9 && tag != 10) continue; // Fieldref, Methodref
            int pair = reader.getItem(reader.readUnsignedShort(offset + 2));
            String member = reader.readUTF8(pair, chars);
            if (RatePatch.candidate(member)) return true;
            if (tag != 9) continue;
            for (Slot slot : SLOTS) if (slot.field.equals(member)) return true;
            if (reader.readUTF8(pair + 2, chars).equals("J") && reader.readClass(offset, chars).startsWith("com/hbm/tileentity/")) return true;
        }
        return false;
    }

    private byte[] patch(byte[] bytes) {
        ClassReader reader = new ClassReader(bytes);
        if (!known(reader.getClassName()) && !mentions(reader)) return bytes;
        ClassNode cls = new ClassNode();
        reader.accept(cls, 0);
        boolean changed = RatePatch.apply(cls);
        boolean covered = FluxSwitches.covers(cls.name);
        if (covered && CablePatch.target(cls.name)) changed |= CablePatch.apply(cls);
        if (covered && GridPatch.target(cls.name)) changed |= GridPatch.apply(cls);
        if (covered && GregTechPatch.target(cls.name)) changed |= GregTechPatch.apply(cls);
        if (covered && GalacticraftPatch.target(cls.name)) changed |= GalacticraftPatch.apply(cls);
        if (covered && BuildCraftPatch.target(cls.name)) changed |= BuildCraftPatch.apply(cls);
        Optional<Slot> own = hbmSlot(cls.name, cls);
        for (MethodNode method : cls.methods) {
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof FieldInsnNode f) || (f.getOpcode() != GETFIELD && f.getOpcode() != PUTFIELD)) continue;
                if (f.owner.startsWith("com/hbm/tileentity/") && f.desc.equals("J")) {
                    Optional<Slot> target = hbmSlot(f.owner, cls).filter(s -> s.field.equals(f.name));
                    if (target.isPresent()) {
                        redirect(method, f, target.get());
                        changed = true;
                    }
                    continue;
                }
                for (Slot slot : SLOTS) {
                    if (!slot.field.equals(f.name) || !slot.type.equals(f.desc) || !matches(f.owner, slot)) continue;
                    redirect(method, f, slot);
                    changed = true;
                    break;
                }
            }
        }
        for (Slot slot : own.isPresent() ? List.of(own.get()) : SLOTS) {
            if (!slot.owner.equals(cls.name)) continue;
            FieldNode field = cls.fields.stream().filter(f -> f.name.equals(slot.field)).findFirst().orElse(null);
            // Mekanism CE keeps a thread-safe AtomicDouble here. It stays, and MekPort talks to its API.
            if (field != null && field.desc.equals("Lcom/google/common/util/concurrent/AtomicDouble;")) continue;
            if (field == null || !field.desc.equals(slot.type)) {
                LOG.warn("Unknown version of {}: no field {} {}. It keeps its own storage.", cls.name, slot.type, slot.field);
                continue;
            }
            cls.fields.remove(field);
            install(cls, slot);
            changed = true;
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cls.accept(writer);
        return writer.toByteArray();
    }

    private static void redirect(MethodNode method, FieldInsnNode f, Slot slot) {
        boolean read = f.getOpcode() == GETFIELD;
        String desc = "(L" + OWNER + ";" + (read ? ")" + f.desc : f.desc + ")V");
        method.instructions.set(f, new MethodInsnNode(INVOKESTATIC, API + "FluxFields",
                (read ? "read" : "write") + slot.suffix(), desc, false));
    }

    private static void install(ClassNode cls, Slot slot) {
        cls.interfaces.add(OWNER);
        cls.visitField(ACC_PRIVATE | ACC_SYNTHETIC, "uf$buffer", B, null, null);
        MethodVisitor mv = cls.visitMethod(ACC_PUBLIC | ACC_FINAL, "uf$data", "()" + B, null, null);
        mv.visitCode();
        Label ready = new Label();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, cls.name, "uf$buffer", B);
        mv.visitJumpInsn(IFNONNULL, ready);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitMethodInsn(INVOKESTATIC, BUFFER, "unlimited", "()" + B, false);
        mv.visitFieldInsn(PUTFIELD, cls.name, "uf$buffer", B);
        mv.visitLabel(ready);
        mv.visitFrame(F_SAME, 0, null, 0, null);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, cls.name, "uf$buffer", B);
        mv.visitInsn(ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        mv = cls.visitMethod(ACC_PUBLIC | ACC_FINAL, "uf$flux", "()" + B, null, null);
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitMethodInsn(INVOKEVIRTUAL, cls.name, "uf$data", "()" + B, false);
        mv.visitVarInsn(ALOAD, 0);
        if (slot.capacity.endsWith("()")) {
            mv.visitMethodInsn(INVOKEVIRTUAL, cls.name, slot.capacity.replace("()", ""), "()" + slot.type, false);
        } else {
            mv.visitFieldInsn(GETFIELD, cls.name, slot.capacity, slot.type);
        }
        mv.visitMethodInsn(INVOKESTATIC, API + "FluxFields", "capacity" + slot.suffix(), "(" + B + slot.type + ")" + B, false);
        mv.visitInsn(ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
    }
}
