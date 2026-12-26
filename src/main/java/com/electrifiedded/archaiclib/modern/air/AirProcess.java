/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.air;

import com.electrifiedded.archaiclib.modern.logistics.Carried;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;

/** What a stream of air does to items and mobs after it has gone through a certain block (water: washing, lava: smelting). */
public abstract class AirProcess {
    /** ticks for up to 16 items */
    public static int time = 150;
    private static final List<AirProcess> ALL = new ArrayList<>();
    private static final String TAG = "ArchaicAir";

    public final String id;
    private final int priority;

    /** @param priority the higher one wins where two fit the same block */
    protected AirProcess(String id, int priority) { this.id = id; this.priority = priority; }

    public static synchronized <P extends AirProcess> P add(P p) {
        ALL.add(p);
        ALL.sort(Comparator.comparingInt(a -> -a.priority));
        return p;
    }

    @Nullable
    public static AirProcess at(World w, BlockPos pos) {
        for (AirProcess p : ALL) if (p.comesFrom(w, pos)) return p;
        return null;
    }

    public abstract boolean comesFrom(World w, BlockPos pos);
    public abstract boolean works(ItemStack s, World w);
    /** for the whole stack; empty = destroyed; null = nothing happens */
    @Nullable public abstract List<ItemStack> make(ItemStack s, World w);
    /** both sides, each tick */
    public void touch(Entity e) {}
    /** client: around an item it works on */
    public void sparkle(World w, double x, double y, double z) {}
    /** client: two colours the air is between */
    public int colour1() { return 0xEEEEEE; }
    public int colour2() { return colour1(); }
    public float opacity() { return 1; }
    /** client: now and then together with the air */
    @Nullable public EnumParticleTypes extra(Random r) { return null; }

    private static int duration(ItemStack s) { return time * ((s.getCount() - 1) / 16 + 1) + 1; }

    /** results of a recipe for every item of the stack, put together */
    public static List<ItemStack> each(ItemStack in, java.util.function.Supplier<List<ItemStack>> one) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < in.getCount(); i++) for (ItemStack s : one.get()) merge(out, s);
        return out;
    }

    public static void merge(List<ItemStack> l, ItemStack s) {
        s = s.copy();
        for (ItemStack o : l) {
            if (s.isEmpty()) return;
            if (!net.minecraftforge.items.ItemHandlerHelper.canItemStacksStack(o, s)) continue;
            int n = Math.min(s.getCount(), o.getMaxStackSize() - o.getCount());
            o.grow(n);
            s.shrink(n);
        }
        while (!s.isEmpty()) l.add(s.splitStack(s.getMaxStackSize()));
    }

    /** @return whether the item in the world is one this process works on */
    boolean worksOn(EntityItem e) {
        NBTTagCompound t = e.getEntityData().getCompoundTag(TAG);
        if (id.equals(t.getString("Type"))) return t.getInteger("Time") >= 0;
        return works(e.getItem(), e.world);
    }

    /** server, each tick in the stream */
    void work(EntityItem e) {
        NBTTagCompound t = e.getEntityData().getCompoundTag(TAG);
        if (!id.equals(t.getString("Type"))) {
            t.setString("Type", id);
            t.setInteger("Time", duration(e.getItem()));
        }
        int left = t.getInteger("Time") - 1;
        t.setInteger("Time", left);
        e.getEntityData().setTag(TAG, t);
        if (left != 0) return;
        List<ItemStack> out = make(e.getItem(), e.world);
        if (out == null) return;
        if (out.isEmpty()) { e.setDead(); return; }
        e.setItem(out.get(0));
        // the result keeps the mark: it is not worked on again before the air changes
        for (int i = 1; i < out.size(); i++) {
            EntityItem n = new EntityItem(e.world, e.posX, e.posY, e.posZ, out.get(i));
            n.motionX = e.motionX;
            n.motionY = e.motionY;
            n.motionZ = e.motionZ;
            n.setDefaultPickupDelay();
            n.getEntityData().setTag(TAG, t.copy());
            e.world.spawnEntity(n);
        }
    }

    /** server. @return the results in the place of {@code c}; null = not yet */
    @Nullable
    List<Carried> work(Carried c, World w) {
        if (!id.equals(c.airType)) {
            c.airType = id;
            c.airTime = works(c.stack, w) ? duration(c.stack) : -1;
            return null;
        }
        if (c.airTime < 0 || c.airTime-- > 0) return null;
        List<ItemStack> out = make(c.stack, w);
        if (out == null) return null;
        List<Carried> l = new ArrayList<>();
        for (ItemStack s : out) {
            Carried n = c.with(s);
            n.airType = id;
            n.airTime = -1;
            l.add(n);
        }
        return l;
    }
}
