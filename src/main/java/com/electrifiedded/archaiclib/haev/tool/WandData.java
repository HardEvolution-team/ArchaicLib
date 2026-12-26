package com.electrifiedded.archaiclib.haev.tool;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads/writes the Structure Wand's selection into the item's NBT. Keeping the whole
 * selection (points A/B, controller origin, ports, options, undo/redo history) inside the
 * {@link ItemStack} means Minecraft already syncs it to the client for free — the client
 * overlay renders from the held item with no custom packet (requirement §2.3 overlay,
 * §2.1 selection).
 */
public final class WandData {

    private static final String ROOT = "mbwand";
    private static final int MAX_HISTORY = 16;

    private WandData() {}

    private static NBTTagCompound root(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) { tag = new NBTTagCompound(); stack.setTagCompound(tag); }
        if (!tag.hasKey(ROOT)) tag.setTag(ROOT, new NBTTagCompound());
        return tag.getCompoundTag(ROOT);
    }

    // --- Points A / B (WorldEdit-style box corners) ---

    @Nullable public static BlockPos getA(ItemStack s) { return readPos(root(s), "a"); }
    @Nullable public static BlockPos getB(ItemStack s) { return readPos(root(s), "b"); }
    @Nullable public static BlockPos getController(ItemStack s) { return readPos(root(s), "c"); }
    public static boolean isStrictAir(ItemStack s) { return root(s).getBoolean("strictAir"); }

    public static void setStrictAir(ItemStack s, boolean v) { root(s).setBoolean("strictAir", v); }

    /** Set point A (pushes an undo checkpoint first). */
    public static void setA(ItemStack s, BlockPos p) { checkpoint(s); writePos(root(s), "a", p); }
    /** Set point B (pushes an undo checkpoint first). */
    public static void setB(ItemStack s, BlockPos p) { checkpoint(s); writePos(root(s), "b", p); }
    /** Mark controller origin (pushes an undo checkpoint first). */
    public static void setController(ItemStack s, BlockPos p) { checkpoint(s); writePos(root(s), "c", p); }

    public static void clear(ItemStack s) {
        checkpoint(s);
        NBTTagCompound r = root(s);
        r.removeTag("a"); r.removeTag("b"); r.removeTag("c"); r.removeTag("ports");
    }

    /** Both corners present? */
    public static boolean hasBox(ItemStack s) {
        NBTTagCompound r = root(s);
        return r.hasKey("a") && r.hasKey("b");
    }

    // --- Ports: list of {pos, role} ---

    public static void addPort(ItemStack s, BlockPos p, String role) {
        checkpoint(s);
        NBTTagList list = root(s).getTagList("ports", 10);
        // Replace if a port already marked at this pos.
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound e = list.getCompoundTagAt(i);
            if (readPos(e, "p") != null && readPos(e, "p").equals(p)) {
                e.setString("role", role);
                root(s).setTag("ports", list);
                return;
            }
        }
        NBTTagCompound e = new NBTTagCompound();
        writePos(e, "p", p);
        e.setString("role", role);
        list.appendTag(e);
        root(s).setTag("ports", list);
    }

    public static List<Port> getPorts(ItemStack s) {
        List<Port> out = new ArrayList<>();
        NBTTagList list = root(s).getTagList("ports", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound e = list.getCompoundTagAt(i);
            BlockPos p = readPos(e, "p");
            if (p != null) out.add(new Port(p, e.getString("role")));
        }
        return out;
    }

    public static final class Port {
        public final BlockPos pos;
        public final String role;
        public Port(BlockPos pos, String role) { this.pos = pos; this.role = role; }
    }

    // --- Test/preview mismatches (§2.3): stored so the client overlay boxes them, no packet ---

    public static void setTestMismatches(ItemStack s, List<BlockPos> bad) {
        NBTTagList list = new NBTTagList();
        for (BlockPos p : bad) {
            NBTTagCompound e = new NBTTagCompound();
            writePos(e, "p", p);
            list.appendTag(e);
        }
        root(s).setTag("test", list);
    }

    public static void clearTest(ItemStack s) {
        root(s).removeTag("test");
    }

    public static List<BlockPos> getTestMismatches(ItemStack s) {
        List<BlockPos> out = new ArrayList<>();
        NBTTagList list = root(s).getTagList("test", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            BlockPos p = readPos(list.getCompoundTagAt(i), "p");
            if (p != null) out.add(p);
        }
        return out;
    }

    // --- Undo / redo (§2.3) ---

    private static void checkpoint(ItemStack s) {
        NBTTagCompound r = root(s);
        NBTTagList undo = r.getTagList("undo", 10);
        undo.appendTag(snapshot(r));
        while (undo.tagCount() > MAX_HISTORY) undo.removeTag(0);
        r.setTag("undo", undo);
        r.removeTag("redo"); // new action invalidates redo
    }

    public static boolean undo(ItemStack s) {
        NBTTagCompound r = root(s);
        NBTTagList undo = r.getTagList("undo", 10);
        if (undo.tagCount() == 0) return false;
        NBTTagCompound prev = undo.getCompoundTagAt(undo.tagCount() - 1);
        NBTTagList redo = r.getTagList("redo", 10);
        redo.appendTag(snapshot(r));
        r.setTag("redo", redo);
        undo.removeTag(undo.tagCount() - 1);
        restore(r, prev);
        r.setTag("undo", undo);
        return true;
    }

    public static boolean redo(ItemStack s) {
        NBTTagCompound r = root(s);
        NBTTagList redo = r.getTagList("redo", 10);
        if (redo.tagCount() == 0) return false;
        NBTTagCompound next = redo.getCompoundTagAt(redo.tagCount() - 1);
        NBTTagList undo = r.getTagList("undo", 10);
        undo.appendTag(snapshot(r));
        r.setTag("undo", undo);
        redo.removeTag(redo.tagCount() - 1);
        restore(r, next);
        r.setTag("redo", redo);
        return true;
    }

    private static NBTTagCompound snapshot(NBTTagCompound r) {
        NBTTagCompound snap = new NBTTagCompound();
        for (String key : new String[]{"a", "b", "c", "ports", "strictAir"}) {
            if (r.hasKey(key)) snap.setTag(key, r.getTag(key).copy());
        }
        return snap;
    }

    private static void restore(NBTTagCompound r, NBTTagCompound snap) {
        for (String key : new String[]{"a", "b", "c", "ports", "strictAir"}) r.removeTag(key);
        for (String key : snap.getKeySet()) r.setTag(key, snap.getTag(key).copy());
    }

    // --- pos helpers ---

    private static void writePos(NBTTagCompound tag, String key, BlockPos p) {
        NBTTagCompound e = new NBTTagCompound();
        e.setInteger("x", p.getX()); e.setInteger("y", p.getY()); e.setInteger("z", p.getZ());
        tag.setTag(key, e);
    }

    @Nullable private static BlockPos readPos(NBTTagCompound tag, String key) {
        if (!tag.hasKey(key)) return null;
        NBTTagCompound e = tag.getCompoundTag(key);
        return new BlockPos(e.getInteger("x"), e.getInteger("y"), e.getInteger("z"));
    }
}
