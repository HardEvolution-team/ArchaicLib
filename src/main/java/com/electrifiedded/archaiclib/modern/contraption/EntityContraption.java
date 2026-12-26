/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import com.electrifiedded.archaiclib.modern.block.ModernSeat;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.registry.IEntityAdditionalSpawnData;

import javax.annotation.Nullable;
import java.util.*;

/** A contraption on its way. Where it is and how it is turned is up to the subclass. */
public abstract class EntityContraption extends Entity implements IEntityAdditionalSpawnData {
    /** null only until its data arrive */
    @Nullable public Contraption contraption;
    /** the corner of the anchor block and the turn, now and one tick ago */
    protected Vec3d at = Vec3d.ZERO, before = Vec3d.ZERO;
    protected Rot rot = Rot.NONE, rotBefore = Rot.NONE;
    private boolean started;

    protected EntityContraption(World w) { super(w); noClip = true; ignoreFrustumCheck = false; }

    protected void take(Contraption c) { contraption = c; c.entity = this; }

    /** goes on with a contraption that was elsewhere */
    protected final void takeOver(Contraption c) { take(c); started = false; }
    /** false = its tile is drawn by somebody else */
    public boolean drawsTile(BlockPos local) { return true; }

    // ---- place ----

    /** new {@link #at} and {@link #rot} for this tick */
    protected abstract void advance();
    public Vec3d anchor(float partial) { return partial >= 1 ? at : before.add(at.subtract(before).scale(partial)); }
    public Rot rot(float partial) { return partial >= .5f ? rot : rotBefore; }
    public Vec3d toWorld(Vec3d l, float partial) { return rot(partial).turn(l.subtract(.5, .5, .5)).add(.5, .5, .5).add(anchor(partial)); }
    public Vec3d toLocal(Vec3d v, float partial) { return rot(partial).back(v.subtract(anchor(partial)).subtract(.5, .5, .5)).add(.5, .5, .5); }
    /** how far a point of it (world, now) went in the last tick */
    public Vec3d motionAt(Vec3d v) {
        Vec3d l = toLocal(v, 1).subtract(.5, .5, .5);
        return v.subtract(rotBefore.turn(l).add(.5, .5, .5).add(before));
    }
    public abstract Placing placing();

    /** puts it somewhere at once, without a way there */
    public void put(Vec3d anchor) { at = before = anchor; settle(); }
    protected void settle() {
        posX = at.x + .5; posY = at.y; posZ = at.z + .5;
        if (contraption != null) setEntityBoundingBox(worldBounds());
    }
    /** box around all of it as it is turned now */
    protected AxisAlignedBB worldBounds() {
        AxisAlignedBB b = contraption.bounds;
        if (rot == Rot.NONE) return b.offset(at);
        AxisAlignedBB r = null;
        for (int i = 0; i < 8; i++) {
            Vec3d v = toWorld(new Vec3d((i & 1) == 0 ? b.minX : b.maxX, (i & 2) == 0 ? b.minY : b.maxY, (i & 4) == 0 ? b.minZ : b.maxZ), 1);
            AxisAlignedBB p = new AxisAlignedBB(v.x, v.y, v.z, v.x, v.y, v.z);
            r = r == null ? p : r.union(p);
        }
        return r;
    }
    @Override public void setPosition(double x, double y, double z) { if (contraption == null) super.setPosition(x, y, z); }
    @Override public void setPositionAndRotationDirect(double x, double y, double z, float a, float b, int n, boolean t) {}

    // ---- ticks ----

    @Override
    public void onUpdate() {
        if (contraption == null) { if (!world.isRemote) setDead(); return; }
        if (!started) { started = true; contraption.startMoving(world); }
        prevPosX = lastTickPosX = posX; prevPosY = lastTickPosY = posY; prevPosZ = lastTickPosZ = posZ;
        before = at;
        rotBefore = rot;
        advance();
        if (isDead) return;
        settle();
        tickParts();
        if (!isDead) ContraptionCollider.collide(this);
        firstUpdate = false;
    }

    /** true = the part works again although it stays in the same block */
    protected boolean againInPlace(MovingContext c) { return false; }

    private void tickParts() {
        boolean stalled = false;
        for (MovingContext c : new ArrayList<>(contraption.parts.values())) {
            MovingPart m = MoveRules.partOf(c.state());
            if (m == null) continue;
            c.world = world;
            Vec3d was = c.position, r = m.reach(c);
            Vec3d now = toWorld(new Vec3d(c.local()).add(.5, .5, .5).add(r), 1);
            // first the way: some parts work only when they move forwards
            Vec3d old = c.motion;
            if (was != null) { c.motion = now.subtract(was); c.relativeMotion = rot.back(c.motion); }
            c.position = now;
            boolean on = m.active(c);
            if (on || m.ticksWhileOff()) {
                if (!old.equals(c.motion)) m.speedChanged(c, old, c.motion);
                // a drill stands before its first block already when it starts
                boolean first = c.firstMove && was != null && c.relativeMotion.lengthSquared() > 1e-10;
                boolean entered = was != null && !new BlockPos(was).equals(new BlockPos(now)) || againInPlace(c);
                if (on && !c.stall && (first || entered)) { c.firstMove = false; m.visit(c, new BlockPos(now)); }
                m.tick(c);
                if (isDead) return;
            }
            stalled |= c.stall && on;
        }
        if (world.isRemote || stalled == contraption.stalled) return;
        contraption.stalled = stalled;
        onStalled();
        ContraptionNet.toTrackers(this, new ContraptionNet.State(this));
    }
    protected void onStalled() {}

    // ---- blocks ----

    /** another state for one of its blocks; server, tells the clients */
    public void change(BlockPos local, IBlockState s) {
        contraption.change(local, s);
        if (!world.isRemote) ContraptionNet.toTrackers(this, new ContraptionNet.Change(this, local, s));
    }

    /** comes to rest: its blocks go back into the world */
    public void disassemble() {
        if (isDead || contraption == null || world.isRemote) return;
        contraption.stop(world);
        Placing to = placing();
        Map<Entity, BlockPos> sat = new LinkedHashMap<>();
        for (Entity e : getPassengers()) { Integer n = contraption.riders.get(e.getUniqueID()); if (n != null && n < contraption.seats.size()) sat.put(e, to.apply(contraption.seats.get(n))); }
        removePassengers();
        setDead();
        contraption.placeInto(world, to);
        sat.forEach((e, p) -> { if (world.getBlockState(p).getBlock() instanceof ModernSeat) ModernSeat.sit(world, p, e); });
    }

    // ---- riders ----

    public void sit(Entity e, int seat) {
        if (world.isRemote) return;
        contraption.riders.values().remove(seat);
        contraption.riders.put(e.getUniqueID(), seat);
        if (e.getRidingEntity() == this || e.startRiding(this, true)) ContraptionNet.toTrackers(this, new ContraptionNet.State(this));
        else contraption.riders.remove(e.getUniqueID());
    }
    /** those who sat on the blocks before they moved */
    public void seatFirstRiders() {
        contraption.firstRiders.forEach((p, e) -> { int n = contraption.seats.indexOf(p); if (n >= 0 && e.isEntityAlive()) { e.dismountRidingEntity(); sit(e, n); } });
        contraption.firstRiders.clear();
    }
    @Nullable
    public Entity riderOf(int seat) { for (Entity e : getPassengers()) { Integer n = contraption.riders.get(e.getUniqueID()); if (n != null && n == seat) return e; } return null; }

    @Override protected boolean canFitPassenger(Entity e) { return contraption != null && getPassengers().size() < contraption.seats.size() + contraption.hanging.size(); }
    @Override public boolean shouldRiderSit() { return true; }
    @Override
    public void updatePassenger(Entity e) {
        if (contraption == null || !isPassenger(e)) return;
        Integer n = contraption.riders.get(e.getUniqueID());
        if (n == null || n >= contraption.seats.size()) return;
        Vec3d v = toWorld(new Vec3d(contraption.seats.get(n)).add(.5, .5, .5), 1);
        e.setPosition(v.x, v.y - .5 + (e instanceof EntityPlayer ? -.19 : .41), v.z);
        e.fallDistance = 0;
    }
    @Override
    protected void removePassenger(Entity e) {
        super.removePassenger(e);
        if (contraption == null || world.isRemote) return;
        Integer n = contraption.riders.remove(e.getUniqueID());
        if (n == null || isDead) return;
        if (n < contraption.seats.size()) { Vec3d v = toWorld(new Vec3d(contraption.seats.get(n)).add(.5, 1, .5), 1); e.setPosition(v.x, v.y, v.z); }
        ContraptionNet.toTrackers(this, new ContraptionNet.State(this));
    }

    /** a player clicked one of its blocks; both sides */
    public boolean use(EntityPlayer p, net.minecraft.util.EnumHand hand, BlockPos local, net.minecraft.util.EnumFacing side) {
        if (contraption == null) return false;
        int seat = contraption.seats.indexOf(local);
        if (seat >= 0) {
            if (p.isSneaking() || p.isRiding()) return false;
            Entity r = riderOf(seat);
            if (r instanceof EntityPlayer) return false;
            if (!world.isRemote) { if (r != null) r.dismountRidingEntity(); sit(p, seat); }
            return true;
        }
        MovedBlock b = contraption.blocks.get(local);
        MovingUse u = b == null ? null : MoveRules.useOf(b.state);
        return u != null && u.used(p, hand, local, side, this);
    }

    // ---- entity ----

    @Override protected void entityInit() {}
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean canBePushed() { return false; }
    @Override public boolean attackEntityFrom(net.minecraft.util.DamageSource s, float n) { return false; }
    @Override public net.minecraft.block.material.EnumPushReaction getPushReaction() { return net.minecraft.block.material.EnumPushReaction.IGNORE; }
    @Override public void setFire(int n) {}
    @Override public boolean isInRangeToRenderDist(double d) { return d < 160 * 160; }
    @Override public boolean shouldRenderInPass(int pass) { return pass < 2; }

    protected void writeMore(NBTTagCompound t) {}
    protected void readMore(NBTTagCompound t) {}
    private NBTTagCompound pack(boolean client) {
        NBTTagCompound t = new NBTTagCompound();
        if (contraption != null) t.setTag("Contraption", contraption.write(client));
        MovingContext.vec(t, "At", at);
        writeMore(t);
        return t;
    }
    private void unpack(NBTTagCompound t) {
        Contraption c = Contraption.read(world, t.getCompoundTag("Contraption"));
        if (c != null) take(c);
        at = before = MovingContext.vec(t, "At");
        readMore(t);
        rotBefore = rot;
        settle();
    }
    @Override protected void writeEntityToNBT(NBTTagCompound t) { t.setTag("Moving", pack(false)); }
    @Override protected void readEntityFromNBT(NBTTagCompound t) { unpack(t.getCompoundTag("Moving")); }
    @Override public void writeSpawnData(io.netty.buffer.ByteBuf b) { ByteBufUtils.writeTag(b, pack(true)); }
    @Override public void readSpawnData(io.netty.buffer.ByteBuf b) { NBTTagCompound t = ByteBufUtils.readTag(b); if (t != null) unpack(t); }
}
