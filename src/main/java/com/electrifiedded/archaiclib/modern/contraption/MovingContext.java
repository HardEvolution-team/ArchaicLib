/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/** State of one {@link MovingPart} on one contraption. */
public final class MovingContext {
    public final Contraption contraption;
    public MovedBlock block;
    public World world;
    /** null until the first tick */
    @Nullable public Vec3d position;
    public Vec3d motion = Vec3d.ZERO, relativeMotion = Vec3d.ZERO;
    /** the whole contraption waits for it */
    public boolean stall;
    public boolean disabled, firstMove = true;
    /** saved */
    public NBTTagCompound data = new NBTTagCompound();
    /** not saved */
    @Nullable public Object temp;

    MovingContext(Contraption c, MovedBlock b) { contraption = c; block = b; }

    public IBlockState state() { return block.state; }
    public BlockPos local() { return block.pos; }
    public NBTTagCompound nbt() { if (block.nbt == null) block.nbt = new NBTTagCompound(); return block.nbt; }
    public ItemStack item() { net.minecraft.item.Item i = net.minecraft.item.Item.getItemFromBlock(block.state.getBlock()); return i == net.minecraft.init.Items.AIR ? ItemStack.EMPTY : new ItemStack(i); }
    public Vec3d turned(Vec3d v) { return contraption.entity == null ? v : contraption.entity.rot(1).turn(v); }
    /** looks this way in the world */
    public net.minecraft.util.EnumFacing turned(net.minecraft.util.EnumFacing f) { Vec3d v = turned(new Vec3d(f.getDirectionVec())); return net.minecraft.util.EnumFacing.getFacingFromVector((float) v.x, (float) v.y, (float) v.z); }
    /** moves away from this local direction */
    public boolean movesAgainst(net.minecraft.util.EnumFacing f) { return relativeMotion.dotProduct(new Vec3d(f.getDirectionVec())) < -relativeMotion.length() * .125; }

    /** rpm that a turning part shows */
    public float shownRpm() {
        if (disabled) return 0;
        if (contraption.stalled) return 70;
        double l = motion.length();
        return l < 1 / 512d ? 0 : (float) ((int) ((l * 1000 + 100) / 100) * 10);
    }

    NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        t.setLong("Pos", block.pos.toLong());
        if (position != null) vec(t, "Position", position);
        vec(t, "Motion", motion);
        vec(t, "RelativeMotion", relativeMotion);
        t.setBoolean("Stall", stall);
        t.setBoolean("FirstMovement", firstMove);
        t.setBoolean("Disabled", disabled);
        t.setTag("Data", data.copy());
        return t;
    }
    void read(NBTTagCompound t) {
        position = t.hasKey("Position") ? vec(t, "Position") : null;
        motion = vec(t, "Motion");
        relativeMotion = vec(t, "RelativeMotion");
        stall = t.getBoolean("Stall");
        firstMove = t.getBoolean("FirstMovement");
        disabled = t.getBoolean("Disabled");
        data = t.getCompoundTag("Data");
    }
    public static void vec(NBTTagCompound t, String k, Vec3d v) { NBTTagCompound n = new NBTTagCompound(); n.setDouble("x", v.x); n.setDouble("y", v.y); n.setDouble("z", v.z); t.setTag(k, n); }
    public static Vec3d vec(NBTTagCompound t, String k) { NBTTagCompound n = t.getCompoundTag(k); return new Vec3d(n.getDouble("x"), n.getDouble("y"), n.getDouble("z")); }
}
