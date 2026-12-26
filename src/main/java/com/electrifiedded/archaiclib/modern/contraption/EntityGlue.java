/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.IEntityAdditionalSpawnData;

import java.util.*;

/** Super glue: an area whose blocks move together. */
public class EntityGlue extends Entity implements IEntityAdditionalSpawnData {
    private static final Map<World, Set<EntityGlue>> ALL = new WeakHashMap<>();
    private AxisAlignedBB area = new AxisAlignedBB(0, 0, 0, 1, 1, 1);

    public EntityGlue(World w) { super(w); noClip = true; }
    public EntityGlue(World w, AxisAlignedBB b) { this(w); area = b; settle(); }
    private void settle() { posX = (area.minX + area.maxX) / 2; posY = area.minY; posZ = (area.minZ + area.maxZ) / 2; prevPosX = lastTickPosX = posX; prevPosY = lastTickPosY = posY; prevPosZ = lastTickPosZ = posZ; setEntityBoundingBox(area); }

    public AxisAlignedBB area() { return area; }
    public static Collection<EntityGlue> all(World w) { return ALL.getOrDefault(w, Collections.emptySet()); }
    public boolean has(BlockPos p) { return area.contains(new Vec3d(p.getX() + .5, p.getY() + .5, p.getZ() + .5)); }

    static boolean glued(World w, BlockPos p, EnumFacing f, Set<EntityGlue> used) {
        boolean r = false;
        for (EntityGlue g : all(w)) if (!g.isDead && g.has(p) && g.has(p.offset(f))) { used.add(g); r = true; }
        return r;
    }

    @Override public void onAddedToWorld() { super.onAddedToWorld(); ALL.computeIfAbsent(world, k -> new LinkedHashSet<>()).add(this); }
    @Override public void onRemovedFromWorld() { super.onRemovedFromWorld(); Set<EntityGlue> s = ALL.get(world); if (s != null) s.remove(this); }

    @Override protected void entityInit() {}
    @Override public void setPosition(double x, double y, double z) { if (area != null) settle(); }
    @Override public void setPositionAndRotationDirect(double x, double y, double z, float a, float b, int n, boolean t) {}
    @Override public void onUpdate() { if (!world.isRemote && ticksExisted % 20 == 0 && area.maxX - area.minX + area.maxY - area.minY + area.maxZ - area.minZ < 3.5) setDead(); }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean attackEntityFrom(net.minecraft.util.DamageSource s, float n) { return false; }
    @Override public net.minecraft.block.material.EnumPushReaction getPushReaction() { return net.minecraft.block.material.EnumPushReaction.IGNORE; }
    @Override public void setFire(int n) {}
    @Override public boolean isInRangeToRenderDist(double d) { return false; }

    static NBTTagCompound write(AxisAlignedBB b) { NBTTagCompound t = new NBTTagCompound(); t.setDouble("x", b.minX); t.setDouble("y", b.minY); t.setDouble("z", b.minZ); t.setDouble("X", b.maxX); t.setDouble("Y", b.maxY); t.setDouble("Z", b.maxZ); return t; }
    static AxisAlignedBB read(NBTTagCompound t) { return new AxisAlignedBB(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"), t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z")); }
    @Override protected void readEntityFromNBT(NBTTagCompound t) { if (t.hasKey("Area")) { area = read(t.getCompoundTag("Area")); settle(); } }
    @Override protected void writeEntityToNBT(NBTTagCompound t) { t.setTag("Area", write(area)); }
    @Override public void writeSpawnData(io.netty.buffer.ByteBuf b) { b.writeDouble(area.minX).writeDouble(area.minY).writeDouble(area.minZ).writeDouble(area.maxX).writeDouble(area.maxY).writeDouble(area.maxZ); }
    @Override public void readSpawnData(io.netty.buffer.ByteBuf b) { area = new AxisAlignedBB(b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble()); settle(); }
}
