/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/** Moved by a tile: a bearing, a piston, a pulley, a gantry. The tile says where on both sides. */
public class EntityDriven extends EntityContraption {
    @Nullable private BlockPos driver;
    @Nullable private Axis axis;
    private float angle, angleBefore, nextAngle;
    private Vec3d next = Vec3d.ZERO;
    private int still;

    public EntityDriven(World w) { super(w); }
    public EntityDriven(World w, IContraptionDriver d, Contraption c) { this(w); driver = d.driverPos(); take(c); }

    @Override public void put(Vec3d anchor) { next = anchor; super.put(anchor); }
    /** what moves it, if that is loaded */
    @Nullable public net.minecraft.tileentity.TileEntity driverTile() { return driver != null && world.isBlockLoaded(driver) ? world.getTileEntity(driver) : null; }
    /** from the next tick on */
    public void moveTo(Vec3d anchor) { next = anchor; }
    public void turnTo(float deg) { nextAngle = deg; }
    public void around(@Nullable Axis a) { axis = a; }
    public float angle() { return nextAngle; }

    @Nullable
    private IContraptionDriver driver() {
        if (driver == null || !world.isBlockLoaded(driver)) return null;
        TileEntity t = world.getTileEntity(driver);
        return t instanceof IContraptionDriver ? (IContraptionDriver) t : null;
    }

    @Override
    protected void advance() {
        angleBefore = angle;
        angle = nextAngle;
        rot = Rot.of(axis, angle);
        at = next;
        if (driver == null || !world.isBlockLoaded(driver)) return;
        IContraptionDriver d = driver();
        // its tile is gone: the blocks must not be lost with it
        if (d == null || !d.driverValid()) { if (!world.isRemote) disassemble(); return; }
        if (!d.drives(this)) d.attachContraption(this);
    }

    @Override
    public Rot rot(float partial) {
        if (partial >= 1 || axis == null) return rot;
        float d = MathHelper.wrapDegrees(angle - angleBefore);
        return Rot.of(axis, angleBefore + d * partial);
    }

    /** a drill in the middle of a bearing turns but never leaves its block */
    @Override
    protected boolean againInPlace(MovingContext c) {
        if (axis == null || angle == angleBefore || c.motion.lengthSquared() > 1e-6) return false;
        return ++still % 20 == 0;
    }

    @Override protected void onStalled() { IContraptionDriver d = driver(); if (d != null) d.contraptionStalled(); }
    @Override public Placing placing() { return new Placing(new BlockPos(next.x + .5, next.y + .5, next.z + .5), axis, nextAngle); }

    @Override
    protected void writeMore(NBTTagCompound t) {
        if (driver != null) t.setLong("Controller", driver.toLong());
        if (axis != null) t.setString("Axis", axis.getName());
        t.setFloat("Angle", nextAngle);
    }
    @Override
    protected void readMore(NBTTagCompound t) {
        driver = t.hasKey("Controller") ? BlockPos.fromLong(t.getLong("Controller")) : null;
        axis = t.hasKey("Axis") ? Axis.byName(t.getString("Axis")) : null;
        angle = angleBefore = nextAngle = t.getFloat("Angle");
        next = at;
        rot = Rot.of(axis, angle);
    }
}
