/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;

/** An item riding on a block (depot, belt): where it is and where it came from. */
public final class Carried {
    public ItemStack stack;
    /** 0 = edge it came over, .5 = middle; {@code side} = distance from the centre line */
    public float position = .5f, prevPosition = .5f, side, prevSide;
    public int angle;
    /** on a line of blocks: where it was put on */
    public int segment;
    /** vertical: put down in the middle */
    public EnumFacing from = EnumFacing.UP;
    /** a machine above works on it */
    public boolean locked;
    /** the kind of air stream it lies in and the ticks left; not taken over by {@link #with} */
    public String airType = "";
    public int airTime;

    /** server: ticks it still lies in its place because something is about to take it; not saved */
    public int stay;

    public Carried(ItemStack s) { stack = s; }

    /** lying at any angle, as if thrown down */
    public static Carried loose(ItemStack s) {
        Carried c = new Carried(s);
        c.angle = LyingItemRules.isUpright(s) ? 180 : ANGLES.nextInt(360);
        c.side = c.prevSide = c.restSide();
        return c;
    }
    private static final java.util.Random ANGLES = new java.util.Random();

    /** distance from the centre line that it moves to on a belt, so that a row of items looks less even */
    public float restSide() { return (angle - 180) / 1080f; }

    /** the same place, another item */
    public Carried with(ItemStack s) {
        Carried c = new Carried(s);
        c.position = position; c.prevPosition = prevPosition; c.side = side; c.prevSide = prevSide;
        c.angle = angle; c.from = from; c.segment = segment; c.locked = locked;
        return c;
    }

    public Carried copy() { Carried c = with(stack.copy()); c.airType = airType; c.airTime = airTime; return c; }
    public Carried centre() { position = prevPosition = .5f; return this; }

    /** Slides on to the middle of the block. @return true once it is there */
    public boolean slide(boolean turn) {
        prevPosition = position;
        prevSide = side;
        float d = .5f - position;
        if (d > 1 / 512f) {
            if (turn && d > 1 / 32f) angle++;
            position += d / 4;
        }
        return d < 1 / 16f;
    }

    public NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        t.setTag("Item", stack.writeToNBT(new NBTTagCompound()));
        t.setFloat("Pos", position);
        t.setFloat("PrevPos", prevPosition);
        t.setFloat("Offset", side);
        t.setFloat("PrevOffset", prevSide);
        t.setInteger("Angle", angle);
        t.setInteger("InSegment", segment);
        t.setInteger("InDirection", from.getIndex());
        if (locked) t.setBoolean("Locked", true);
        if (!airType.isEmpty()) { t.setString("FanProcessingType", airType); t.setInteger("FanProcessingTime", airTime); }
        return t;
    }

    public static Carried read(NBTTagCompound t) {
        Carried c = new Carried(new ItemStack(t.getCompoundTag("Item")));
        c.position = t.getFloat("Pos");
        c.prevPosition = t.getFloat("PrevPos");
        c.side = t.getFloat("Offset");
        c.prevSide = t.getFloat("PrevOffset");
        c.angle = t.getInteger("Angle");
        c.segment = t.getInteger("InSegment");
        c.from = EnumFacing.byIndex(t.getInteger("InDirection"));
        c.locked = t.getBoolean("Locked");
        c.airType = t.getString("FanProcessingType");
        c.airTime = t.getInteger("FanProcessingTime");
        return c;
    }
}
