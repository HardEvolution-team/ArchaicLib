package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.NonNullList;

import java.util.function.IntFunction;

/**
 * A block that is only a place for a few small things standing on it (bottles, glasses, cups): their stacks, what the
 * client sees of them and when each appeared, for a wobble. Drawn by {@code client.StandingRenderer}.
 */
public abstract class TileStanding extends TileModern {
    protected final NonNullList<ItemStack> slots;
    private final long[] since;

    protected TileStanding(int size) {
        slots = NonNullList.withSize(size, ItemStack.EMPTY);
        since = new long[size];
        java.util.Arrays.fill(since, Long.MIN_VALUE);
    }

    public int size() { return slots.size(); }
    public ItemStack get(int slot) { return slots.get(slot); }
    public int count() {
        int n = 0;
        for (ItemStack s : slots) if (!s.isEmpty()) n++;
        return n;
    }
    /** the first empty slot, -1 = none */
    public int free() {
        for (int i = 0; i < slots.size(); i++) if (slots.get(i).isEmpty()) return i;
        return -1;
    }
    /** one of the stack */
    public void set(int slot, ItemStack s) {
        ItemStack one = s.copy();
        if (!one.isEmpty()) one.setCount(1);
        slots.set(slot, one);
        sync();
    }
    public ItemStack take(int slot) {
        ItemStack s = slots.get(slot);
        slots.set(slot, ItemStack.EMPTY);
        sync();
        return s;
    }
    /** the things move up to the first slots, in their order */
    public void compact() {
        int to = 0;
        for (int i = 0; i < slots.size(); i++) {
            ItemStack s = slots.get(i);
            if (s.isEmpty()) continue;
            if (i != to) { slots.set(to, s); slots.set(i, ItemStack.EMPTY); }
            to++;
        }
        sync();
    }

    /**
     * The thing nearest to a clicked point of the block (0..1), -1 = there is none.
     *
     * @param yaw   degrees the whole arrangement is turned clockwise (seen from above): 0 north, 90 east
     * @param place x and z of a slot in the unturned arrangement
     */
    public int nearest(float x, float z, float yaw, IntFunction<float[]> place) {
        double a = Math.toRadians(yaw), dx = x - .5, dz = z - .5;
        double ux = dx * Math.cos(a) + dz * Math.sin(a) + .5, uz = -dx * Math.sin(a) + dz * Math.cos(a) + .5, best = Double.MAX_VALUE;
        int found = -1;
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).isEmpty()) continue;
            float[] c = place.apply(i);
            double d = (ux - c[0]) * (ux - c[0]) + (uz - c[1]) * (uz - c[1]);
            if (d < best) { best = d; found = i; }
        }
        return found;
    }

    /** client: ticks since the thing in this slot appeared, -1 = long ago */
    public float age(int slot, float partial) {
        if (since[slot] == Long.MIN_VALUE) return -1;
        float a = world.getTotalWorldTime() - since[slot] + partial;
        return a < 40 ? Math.max(0, a) : -1;
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound t) {
        NBTTagList l = new NBTTagList();
        for (ItemStack s : slots) l.appendTag(s.writeToNBT(new NBTTagCompound()));
        t.setTag("Standing", l);
        return super.writeToNBT(t);
    }

    @Override
    public void readFromNBT(NBTTagCompound t) {
        super.readFromNBT(t);
        NBTTagList l = t.getTagList("Standing", 10);
        for (int i = 0; i < slots.size(); i++) {
            ItemStack s = i < l.tagCount() ? new ItemStack(l.getCompoundTagAt(i)) : ItemStack.EMPTY;
            if (world != null && world.isRemote && !s.isEmpty() && !ItemStack.areItemsEqual(slots.get(i), s)) since[i] = world.getTotalWorldTime();
            slots.set(i, s);
        }
    }
}
