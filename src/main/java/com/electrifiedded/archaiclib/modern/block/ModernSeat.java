/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.block;

import com.electrifiedded.archaiclib.modern.entity.EntitySeat;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.*;
import net.minecraft.entity.monster.EntityShulker;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import javax.annotation.Nullable;
import java.util.List;

/** A block to sit on, for players and for mobs that fall or are led onto it. */
public class ModernSeat extends ModernBlock {
    /** may monsters sit down? */
    public static boolean hostile = true;
    private static final AxisAlignedBB BOX = box(0, 0, 0, 16, 8, 16), MOBS = box(0, 0, 0, 16, 6, 16);

    public ModernSeat(ModernSpec s) { super(s); shape(BOX); }

    @Override
    public void addCollisionBoxToList(IBlockState s, World w, BlockPos pos, AxisAlignedBB box, List<AxisAlignedBB> l, @Nullable Entity e, boolean actual) {
        addCollisionBoxToList(pos, box, l, e instanceof EntityPlayer ? BOX : MOBS);
    }

    @Override public void onFallenUpon(World w, BlockPos pos, Entity e, float d) { super.onFallenUpon(w, pos, e, d * .5f); }

    @Override
    public void onLanded(World w, Entity e) {
        BlockPos p = new BlockPos(e.posX, e.posY + .01, e.posZ);
        if (!(e instanceof EntityPlayer) && canSit(e) && !e.isRiding() && w.getBlockState(p).getBlock() == this && seatAt(w, p) == null) { e.motionY = 0; sit(w, p, e); return; }
        if (e.isSneaking() || e.motionY >= -.1) { e.motionY = 0; return; }
        e.motionY *= e instanceof EntityLivingBase ? -.66 : -.53;
    }

    public static boolean canSit(Entity e) { return e instanceof EntityLivingBase && !(e instanceof EntityShulker) && !(e instanceof EntityPlayer) && e.isNonBoss() && (hostile || !(e instanceof IMob)); }

    @Nullable
    public static EntitySeat seatAt(World w, BlockPos pos) {
        List<EntitySeat> l = w.getEntitiesWithinAABB(EntitySeat.class, new AxisAlignedBB(pos));
        return l.isEmpty() ? null : l.get(0);
    }

    public static void sit(World w, BlockPos pos, Entity e) {
        if (w.isRemote) return;
        EntitySeat s = new EntitySeat(w);
        s.setPosition(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        w.spawnEntity(s);
        e.startRiding(s, true);
        if (e instanceof EntityTameable) ((EntityTameable) e).setSitting(true);
    }

    @Override
    public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing f, float hx, float hy, float hz) {
        if (p.isSneaking() || p instanceof FakePlayer || p.isRiding()) return false;
        EntitySeat seat = seatAt(w, pos);
        if (seat != null && seat.isBeingRidden() && seat.getPassengers().get(0) instanceof EntityPlayer) return false;
        if (w.isRemote) return true;
        if (seat != null) { seat.removePassengers(); p.startRiding(seat); return true; }
        Entity who = p;
        for (EntityLiving m : w.getEntitiesWithinAABB(EntityLiving.class, p.getEntityBoundingBox().grow(10)))
            if (m.getLeashHolder() == p && canSit(m)) { who = m; break; }
        sit(w, pos, who);
        return true;
    }
}
