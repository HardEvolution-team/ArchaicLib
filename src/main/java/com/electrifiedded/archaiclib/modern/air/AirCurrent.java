/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.air;

import com.electrifiedded.archaiclib.modern.logistics.*;
import com.electrifiedded.archaiclib.modern.recipe.IHeater;
import net.minecraft.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.*;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.*;

/**
 * A straight stream of air in front of a tile. It pushes or pulls entities and works on items ({@link AirProcess}), also on
 * those that lie on belts and depots ({@link IItemCarrier}). The tile calls {@link #tick} on both sides and
 * {@link #rebuild} after changes.
 */
public final class AirCurrent {
    public interface Source {
        World airWorld();
        BlockPos airPlace();
        /** side it blows out of or draws in from */
        EnumFacing airSide();
        /** rpm; 0 = none */
        float airSpeed();
        boolean airPushes();
        /** blocks, without anything in the way */
        float airReach();
        boolean airGone();
        /** it has worked on something */
        default void airWorked() {}
    }

    private static final double[][] PROBES = {{.5, .5}, {.25, .25}, {.25, .75}, {.75, .25}, {.75, .75}};
    private static final int REBUILD = 30, SEARCH = 5;
    private static final Field FLOATING = floating();

    /** kicks players who fly for too long; null if it has another name */
    @Nullable
    private static Field floating() {
        for (Field f : NetHandlerPlayServer.class.getDeclaredFields())
            if (f.getName().equals("field_147365_f") || f.getName().equals("floatingTickCount")) { f.setAccessible(true); return f; }
        return null;
    }

    private static final class Part {
        final AirProcess process;
        int end;
        Part(@Nullable AirProcess p) { process = p; }
    }
    private static final class Place {
        final TileEntity tile;
        final AirProcess process;
        Place(TileEntity t, AirProcess p) { tile = t; process = p; }
    }

    private final Source source;
    private final List<Part> parts = new ArrayList<>();
    private final List<Place> places = new ArrayList<>();
    private List<Entity> caught = Collections.emptyList();
    @Nullable private AxisAlignedBB bounds;
    private EnumFacing side = EnumFacing.NORTH;
    private boolean pushes, dirty = true;
    private float reach;
    private int age;

    public AirCurrent(Source s) { source = s; }

    /** at the next tick */
    public void rebuild() { dirty = true; }
    @Nullable public AxisAlignedBB bounds() { return bounds; }
    public float reach() { return reach; }
    public EnumFacing side() { return side; }
    public boolean pushes() { return pushes; }
    public boolean gone() { return source.airGone() || bounds == null; }

    // ---- finding the way ----

    private void build() {
        dirty = false;
        parts.clear();
        places.clear();
        caught = Collections.emptyList();
        bounds = null;
        if (source.airSpeed() == 0) { reach = 0; return; }
        World w = source.airWorld();
        BlockPos at = source.airPlace();
        side = source.airSide();
        pushes = source.airPushes();
        reach = free(w, at, source.airReach(), side);
        if (reach < .25f) return;
        int n = MathHelper.ceil(reach);
        AirProcess now = null;
        Part last = null;
        for (int i = pushes ? 1 : n; pushes ? i <= n : i >= 1; i += pushes ? 1 : -1) {
            AirProcess p = AirProcess.at(w, at.offset(side, i));
            if (p != null) now = p;
            if (last == null || last.process != now) parts.add(last = new Part(now));
            // up to here, seen from the source
            last.end = pushes ? i : i - 1;
        }
        AxisAlignedBB first = new AxisAlignedBB(at.offset(side));
        double more = reach - 1;
        Vec3d d = new Vec3d(side.getDirectionVec()).scale(more);
        bounds = more > 0 ? first.expand(d.x, d.y, d.z) : cut(first, side, reach);
        for (int i = 1; i <= n; i++) {
            AirProcess p = processAt(i - .5f);
            for (int below = 0; below < (side.getAxis() == Axis.Y ? 1 : 2); below++) {
                BlockPos q = at.offset(side, i).down(below);
                TileEntity t = w.isBlockLoaded(q) ? w.getTileEntity(q) : null;
                if (!(t instanceof IItemCarrier)) continue;
                AirProcess own = AirProcess.at(w, q), use = own != null ? own : p;
                if (use != null) places.add(new Place(t, use));
            }
        }
    }

    private static AxisAlignedBB cut(AxisAlignedBB b, EnumFacing f, double depth) {
        double x = f.getXOffset() * (1 - depth), y = f.getYOffset() * (1 - depth), z = f.getZOffset() * (1 - depth);
        return b.contract(x, y, z);
    }

    /** blocks up to the first obstacle that covers all probes */
    private static float free(World w, BlockPos at, float most, EnumFacing side) {
        List<AxisAlignedBB> boxes = new ArrayList<>();
        for (int i = 0; i < most; i++) {
            BlockPos p = at.offset(side, i + 1);
            if (!w.isBlockLoaded(p) || w.isOutsideBuildHeight(p)) return i;
            IBlockState s = w.getBlockState(p);
            if (lets(s)) continue;
            boxes.clear();
            s.addCollisionBoxToList(w, p, new AxisAlignedBB(p), boxes, null, false);
            if (boxes.isEmpty()) continue;
            double depth = depth(boxes, p, side);
            if (depth < 1) return (float) Math.min(i + depth + 1 / 32d, most);
        }
        return most;
    }

    private static boolean lets(IBlockState s) {
        Block b = s.getBlock();
        return b instanceof IHeater || b instanceof BlockPane && s.getMaterial() == net.minecraft.block.material.Material.IRON || b instanceof BlockFence || b instanceof BlockFenceGate || b instanceof BlockLeaves;
    }

    /** how far the air gets into the block; 1 = through */
    private static double depth(List<AxisAlignedBB> boxes, BlockPos p, EnumFacing side) {
        double most = 0;
        Axis a = side.getAxis();
        boolean up = side.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        for (double[] c : PROBES) {
            double x = p.getX() + (a == Axis.X ? .5 : c[0]), y = p.getY() + (a == Axis.Y ? .5 : a == Axis.X ? c[0] : c[1]), z = p.getZ() + (a == Axis.Z ? .5 : c[1]), d = 1;
            for (AxisAlignedBB b : boxes) {
                if (a != Axis.X && (x < b.minX || x > b.maxX) || a != Axis.Y && (y < b.minY || y > b.maxY) || a != Axis.Z && (z < b.minZ || z > b.maxZ)) continue;
                double near = a == Axis.X ? up ? b.minX - p.getX() : p.getX() + 1 - b.maxX : a == Axis.Y ? up ? b.minY - p.getY() : p.getY() + 1 - b.maxY : up ? b.minZ - p.getZ() : p.getZ() + 1 - b.maxZ;
                d = Math.min(d, Math.max(0, near));
            }
            most = Math.max(most, d);
        }
        return most;
    }

    /** null = plain air. @param distance from the front of the source */
    @Nullable
    public AirProcess processAt(double distance) {
        if (distance < 0 || distance > reach + 1) return null;
        for (Part p : parts) if (pushes ? distance <= p.end : distance >= p.end) return p.process;
        return null;
    }

    /** of a point, from the front of the source */
    public double distance(double x, double y, double z) {
        BlockPos p = source.airPlace();
        return (x - p.getX() - .5) * side.getXOffset() + (y - p.getY() - .5) * side.getYOffset() + (z - p.getZ() - .5) * side.getZOffset() - .5;
    }

    // ---- blowing ----

    public void tick() {
        World w = source.airWorld();
        if (dirty || age % REBUILD == 0) build();
        if (bounds != null && age % SEARCH == 0) caught = w.getEntitiesWithinAABB(Entity.class, bounds, e -> e != null && !e.isDead);
        age++;
        if (bounds == null) return;
        if (w.isRemote) com.electrifiedded.archaiclib.modern.air.client.AirParticle.blow(this, w, source.airPlace());
        for (Entity e : caught) if (!e.isDead && e.world == w && e.getEntityBoundingBox().intersects(bounds)) push(e);
        for (Place p : places) if (!p.tile.isInvalid()) treat(w, p, source);
    }

    private void push(Entity e) {
        if (e instanceof EntityPlayer && (((EntityPlayer) e).capabilities.isFlying || ((EntityPlayer) e).isSpectator())) return;
        BlockPos p = source.airPlace();
        double far = Math.max(e.getDistance(p.getX() + .5, p.getY() + .5, p.getZ() + .5), .1);
        double force = Math.abs(source.airSpeed()) / (e.isSneaking() ? 4096 : 512) / (far / reach), s = pushes ? 1 : -1;
        e.motionX += MathHelper.clamp(side.getXOffset() * s * force - e.motionX, -5, 5) / 8;
        e.motionY += MathHelper.clamp(side.getYOffset() * s * force - e.motionY, -5, 5) / 8;
        e.motionZ += MathHelper.clamp(side.getZOffset() * s * force - e.motionZ, -5, 5) / 8;
        e.fallDistance = 0;
        if (FLOATING != null && e instanceof EntityPlayerMP) try { FLOATING.setInt(((EntityPlayerMP) e).connection, 0); } catch (IllegalAccessException | NullPointerException x) { /* a fake player */ }
        AirProcess a = processAt(distance(e.posX, e.posY + e.height / 2, e.posZ));
        if (a == null) return;
        if (!(e instanceof EntityItem)) { a.touch(e); return; }
        EntityItem i = (EntityItem) e;
        if (!a.worksOn(i)) return;
        if (e.world.isRemote) a.sparkle(e.world, e.posX, e.posY, e.posZ); else { source.airWorked(); a.work(i); }
    }

    private static void treat(World w, Place p, Source by) {
        IItemCarrier c = (IItemCarrier) p.tile;
        c.eachCarried(i -> {
            if (i.locked || i.stack.isEmpty()) return;
            if (w.isRemote) {
                if (p.process.works(i.stack, w)) p.process.sparkle(w, p.tile.getPos().getX() + .5, p.tile.getPos().getY() + 15 / 16d, p.tile.getPos().getZ() + .5);
                return;
            }
            List<Carried> out = p.process.work(i, w);
            if (out != null) { by.airWorked(); c.replace(i, out, null); }
        });
    }
}
