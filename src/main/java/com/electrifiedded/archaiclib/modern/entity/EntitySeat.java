/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.entity;

import com.electrifiedded.archaiclib.modern.block.ModernSeat;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** What somebody on a {@link ModernSeat} rides; gone as soon as nobody sits on it. Never drawn. */
public class EntitySeat extends Entity {
    public EntitySeat(World w) { super(w); setSize(.25f, .35f); noClip = true; }

    @Override protected void entityInit() {}
    @Override protected void readEntityFromNBT(NBTTagCompound t) {}
    @Override protected void writeEntityToNBT(NBTTagCompound t) {}
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public double getMountedYOffset() { return .41; }
    @Override public boolean shouldRiderSit() { return true; }

    @Override
    public void updatePassenger(Entity e) {
        if (!isPassenger(e)) return;
        // players sit deeper, 1.12 adds -0.35 of its own
        e.setPosition(posX, posY + (e instanceof EntityPlayer ? -.19 : .41), posZ);
    }

    @Override
    public void onUpdate() {
        prevPosX = posX; prevPosY = posY; prevPosZ = posZ;
        if (world.isRemote) return;
        if (!isBeingRidden() || !(world.getBlockState(new BlockPos(this)).getBlock() instanceof ModernSeat)) setDead();
    }

    @Override protected boolean canFitPassenger(Entity e) { return !(e instanceof net.minecraftforge.common.util.FakePlayer) && super.canFitPassenger(e); }

    @Override
    protected void removePassenger(Entity e) {
        super.removePassenger(e);
        if (world.isRemote) return;
        if (e instanceof EntityTameable) ((EntityTameable) e).setSitting(false);
        e.setPosition(posX, posY + .5, posZ);
    }
}
